package org.schabi.newpipe.extractor.services.youtube.extractors;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.localization.DateWrapper;
import org.schabi.newpipe.extractor.services.youtube.YoutubeAiDisclosure;
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;
import org.schabi.newpipe.extractor.stream.StreamInfoItemExtractor;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.extractor.utils.Utils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getTextFromObject;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getMusicThumbnailUrl;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getUrlFromNavigationEndpoint;
import static org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS;
import static org.schabi.newpipe.extractor.utils.Utils.isNullOrEmpty;

public class YoutubeMusicSongOrVideoInfoItemExtractor implements StreamInfoItemExtractor {
    private final JsonObject songOrVideoInfoItem;
    private final JsonArray descriptionElements;
    private final String searchType;

    public YoutubeMusicSongOrVideoInfoItemExtractor(final JsonObject songOrVideoInfoItem,
                                                    final JsonArray descriptionElements,
                                                    final String searchType) {
        this.songOrVideoInfoItem = songOrVideoInfoItem;
        this.descriptionElements = descriptionElements;
        this.searchType = searchType;
    }


    @Override
    public String getUrl() throws ParsingException {
        final String id = songOrVideoInfoItem.getObject("playlistItemData").getString("videoId");
        if (!isNullOrEmpty(id)) {
            return "https://music.youtube.com/watch?v=" + id;
        }
        throw new ParsingException("Could not get URL");
    }

    @Override
    public boolean isAiDisclosed() {
        return YoutubeAiDisclosure.hasBadge(songOrVideoInfoItem);
    }

    @Override
    public String getName() throws ParsingException {
        final String name = getTextFromObject(songOrVideoInfoItem.getArray("flexColumns")
                .getObject(0)
                .getObject("musicResponsiveListItemFlexColumnRenderer")
                .getObject("text"));
        if (!isNullOrEmpty(name)) {
            return name;
        }
        throw new ParsingException("Could not get name");
    }

    @Override
    public StreamType getStreamType() {
        return StreamType.VIDEO_STREAM;
    }

    @Override
    public long getDuration() throws ParsingException {
        final String duration = descriptionElements.getObject(descriptionElements.size() - 1)
                .getString("text");
        if (!isNullOrEmpty(duration)) {
            return YoutubeParsingHelper.parseDurationString(duration);
        }
        throw new ParsingException("Could not get duration");
    }

    @Override
    public String getUploaderName() throws ParsingException {
        final String name = descriptionElements.getObject(0).getString("text");
        if (!isNullOrEmpty(name)) {
            return YoutubeParsingHelper.normalizeYoutubeChannelName(name);
        }
        throw new ParsingException("Could not get uploader name");
    }

    @Nullable
    @Override
    public String getUploaderId() {
        if (searchType.equals(MUSIC_VIDEOS)) {
            final JsonArray items = songOrVideoInfoItem.getObject("menu")
                    .getObject("menuRenderer")
                    .getArray("items");
            for (final Object item : items) {
                final JsonObject menuNavigationItemRenderer =
                        ((JsonObject) item).getObject("menuNavigationItemRenderer");
                if (menuNavigationItemRenderer.getObject("icon")
                        .getString("iconType", "")
                        .equals("ARTIST")) {
                    return YoutubeParsingHelper.getChannelIdFromNavigationEndpoint(
                            menuNavigationItemRenderer.getObject("navigationEndpoint"));
                }
            }
            return null;
        }

        if (descriptionElements.isEmpty()) {
            return null;
        }
        return YoutubeParsingHelper.getChannelIdFromNavigationEndpoint(
                descriptionElements.getObject(0).getObject("navigationEndpoint"));
    }

    @Override
    public String getUploaderUrl() throws ParsingException {
        if (searchType.equals(MUSIC_VIDEOS)) {
            final JsonArray items = songOrVideoInfoItem.getObject("menu")
                    .getObject("menuRenderer")
                    .getArray("items");
            for (final Object item : items) {
                final JsonObject menuNavigationItemRenderer =
                        ((JsonObject) item).getObject("menuNavigationItemRenderer");
                if (menuNavigationItemRenderer.getObject("icon")
                        .getString("iconType", "")
                        .equals("ARTIST")) {
                    return getUrlFromNavigationEndpoint(
                            menuNavigationItemRenderer.getObject("navigationEndpoint"));
                }
            }

            return null;
        } else {
            final JsonObject navigationEndpointHolder = songOrVideoInfoItem.getArray("flexColumns")
                    .getObject(1)
                    .getObject("musicResponsiveListItemFlexColumnRenderer")
                    .getObject("text")
                    .getArray("runs")
                    .getObject(0);

            if (!navigationEndpointHolder.has("navigationEndpoint")) {
                return null;
            }

            final String url = getUrlFromNavigationEndpoint(
                    navigationEndpointHolder.getObject("navigationEndpoint"));

            if (!isNullOrEmpty(url)) {
                return url;
            }

            throw new ParsingException("Could not get uploader URL");
        }
    }

    @Override
    public boolean isUploaderVerified() {
        // We don't have the ability to know this information on YouTube Music
        return false;
    }

    @Override
    public String getTextualUploadDate() {
        return null;
    }

    @Override
    public DateWrapper getUploadDate() {
        return null;
    }

    // Music search requests en-GB. Never interpret an album title, year or duration as a count.
    private static final Pattern PLAY_COUNT = Pattern.compile(
            "(No|\\d{1,3}(?:,\\d{3})+|\\d+(?:\\.\\d+)?[KMB]?)\\s+(?:plays?|views?)",
            Pattern.CASE_INSENSITIVE);

    @Override
    public long getViewCount() throws ParsingException {
        // Songs usually have a dedicated plays column after the title and byline.
        final JsonArray columns = songOrVideoInfoItem.getArray("flexColumns");
        for (int i = 2; i < columns.size(); i++) {
            final JsonObject text = columns.getObject(i)
                    .getObject("musicResponsiveListItemFlexColumnRenderer").getObject("text");
            final long count = parsePlayCount(getTextFromObject(text));
            if (count >= 0) {
                return count;
            }
        }

        // Videos and some song results put the count among the byline runs.
        for (int i = 1; i < descriptionElements.size(); i++) {
            final JsonObject run = descriptionElements.getObject(i);
            if (!run.has("navigationEndpoint")) {
                final long count = parsePlayCount(run.getString("text"));
                if (count >= 0) {
                    return count;
                }
            }
        }
        return -1;
    }

    private static long parsePlayCount(@Nullable final String text) throws ParsingException {
        if (text == null) {
            return -1;
        }
        final Matcher match = PLAY_COUNT.matcher(text.replace('\u00a0', ' ').trim());
        if (!match.matches()) {
            return -1;
        }
        final String number = match.group(1);
        return "No".equalsIgnoreCase(number) ? 0 : Utils.mixedNumberWordToLong(number.replace(",", ""));
    }

    @Nonnull
    @Override
    public String getThumbnailUrl() throws ParsingException {
        return getMusicThumbnailUrl(songOrVideoInfoItem);
    }
}
