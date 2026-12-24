package org.schabi.newpipe.extractor.services.youtube.extractors;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.localization.DateWrapper;
import org.schabi.newpipe.extractor.services.youtube.YoutubeAiDisclosure;
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;
import org.schabi.newpipe.extractor.stream.StreamInfoItemExtractor;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

public class YoutubeShortsInfoItemExtractor implements StreamInfoItemExtractor {
    // Search metadata can combine the count, channel and age in one line.
    private static final Pattern VIEW_COUNT = Pattern.compile(
            "(?:^|[·•,]\\h+)(?:no views|akukho u?kubukwa|"
                    + "(\\d{1,3}(?:,\\d{3})+|\\d+(?:[.,]\\d+)?)"
                    + "(?:\\h*([KMB]|thousand|million|billion))?\\h+(?:views?|ukubukwa))\\b",
            Pattern.CASE_INSENSITIVE);

    public JsonObject item;
    public YoutubeShortsInfoItemExtractor(JsonObject item) {
        this.item = item;
    }
    @Override
    public boolean isAiDisclosed() {
        return YoutubeAiDisclosure.hasBadge(item);
    }

    @Override
    public String getName() throws ParsingException {
        return item.getObject("overlayMetadata").getObject("primaryText").getString("content");
    }

    @Override
    public String getUrl() throws ParsingException {
        return "https://youtube.com" + item.getObject("onTap").getObject("innertubeCommand")
                .getObject("commandMetadata").getObject("webCommandMetadata").getString("url");
    }

    @Override
    public String getThumbnailUrl() throws ParsingException {
        if (item.has("thumbnail")) {
            return item.getObject("thumbnail").getArray("sources").getObject(0).getString("url");
        }
        return item.getObject("thumbnailViewModel")
                .getObject("thumbnailViewModel")
                .getObject("image")
                .getArray("sources")
                .getObject(0)
                .getString("url");
    }

    @Override
    public StreamType getStreamType() throws ParsingException {
        return StreamType.VIDEO_STREAM;
    }

    @Override
    public boolean isShortFormContent() throws ParsingException {
        return true;
    }

    @Override
    public long getDuration() throws ParsingException {
        return 0;
    }

    @Override
    public long getViewCount() throws ParsingException {
        final JsonObject metadata = item.getObject("overlayMetadata");
        final JsonArray parts = metadata.getObject("secondRow").getArray("metadataParts");
        for (int i = 0; i < parts.size(); i++) {
            final JsonObject part = parts.getObject(i);
            final long count = parseViewCount(part.getObject("text").getString("content", ""));
            if (count >= 0) {
                return count;
            }
        }

        final long legacy = parseViewCount(metadata.getObject("secondaryText").getString("content", ""));
        if (legacy >= 0) {
            return legacy;
        }

        // The spoken label starts with the title, which may itself mention a view count.
        final String label = item.getString("accessibilityText", "");
        final String prefix = getName() + ", ";
        return label.startsWith(prefix) ? parseViewCount(label.substring(prefix.length())) : -1;
    }

    private static long parseViewCount(final String text) {
        final Matcher match = VIEW_COUNT.matcher(text.trim());
        if (!match.find()) {
            return -1;
        }
        if (match.group(1) == null) {
            return 0;
        }
        final String number = match.group(1);
        final String unit = match.group(2);
        try {
            if (unit == null) {
                return Long.parseLong(number.replace(",", ""));
            }
            final int places = switch (unit.toLowerCase(Locale.ROOT)) {
                case "k", "thousand" -> 3;
                case "m", "million" -> 6;
                case "b", "billion" -> 9;
                default -> throw new IllegalArgumentException(unit);
            };
            return new BigDecimal(number.replace(',', '.')).movePointRight(places).longValueExact();
        } catch (final NumberFormatException | ArithmeticException ignored) {
            return -1;
        }
    }

    @Override
    public String getUploaderName() throws ParsingException {
        final String name = YoutubeParsingHelper.getTextFromObject(
                getReelHeader().getObject("channelTitleText"));
        // Many search lockups omit the reel header entirely.
        return name == null ? "" : name;
    }

    @Nullable
    @Override
    public String getUploaderId() throws ParsingException {
        return YoutubeParsingHelper.getChannelIdFromNavigationEndpoint(
                getReelHeader().getObject("channelNavigationEndpoint"));
    }

    @Override
    public String getUploaderUrl() throws ParsingException {
        final String id = getUploaderId();
        return id == null ? "" : "https://www.youtube.com/channel/" + id;
    }

    private JsonObject getReelHeader() {
        return item.getObject("onTap").getObject("innertubeCommand")
                .getObject("reelWatchEndpoint").getObject("overlay")
                .getObject("reelPlayerOverlayRenderer")
                .getObject("reelPlayerHeaderSupportedRenderers")
                .getObject("reelPlayerHeaderRenderer");
    }

    @Nullable
    @Override
    public String getTextualUploadDate() throws ParsingException {
        return null;
    }

    @Nullable
    @Override
    public DateWrapper getUploadDate() throws ParsingException {
        return null;
    }
}
