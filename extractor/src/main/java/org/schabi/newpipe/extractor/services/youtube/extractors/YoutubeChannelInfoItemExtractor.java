package org.schabi.newpipe.extractor.services.youtube.extractors;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;

import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.channel.ChannelInfoItemExtractor;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeChannelLinkHandlerFactory;
import org.schabi.newpipe.extractor.utils.Utils;

import javax.annotation.Nullable;

import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.fixThumbnailUrl;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getTextFromObject;

/*
 * Created by Christian Schabesberger on 12.02.17.
 *
 * Copyright (C) Christian Schabesberger 2017 <chris.schabesberger@mailbox.org>
 * YoutubeChannelInfoItemExtractor.java is part of NewPipe.
 *
 * NewPipe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * NewPipe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with NewPipe.  If not, see <http://www.gnu.org/licenses/>.
 */

public class YoutubeChannelInfoItemExtractor implements ChannelInfoItemExtractor {
    private static final String TOPIC_SUFFIX = " - Topic";
    private static final String ZULU_TOPIC_SUFFIX = " - Isihloko";

    private final JsonObject channelInfoItem;
    /**
     * New layout:
     * "subscriberCountText": Channel handle
     * "videoCountText": Subscriber count
     */
    private final boolean withHandle;

    public YoutubeChannelInfoItemExtractor(final JsonObject channelInfoItem) {
        this.channelInfoItem = channelInfoItem;

        boolean wHandle = false;
        try {
            final String subscriberCountText = getTextFromObject(
                    channelInfoItem.getObject("subscriberCountText"));
            if (subscriberCountText != null) {
                wHandle = subscriberCountText.startsWith("@");
            }
        } catch (final ParsingException ignored) {
        }
        this.withHandle = wHandle;
    }

    @Override
    public String getThumbnailUrl() throws ParsingException {
        try {
            JsonArray thumbnails = channelInfoItem.getObject("thumbnail").getArray("thumbnails");
            if (thumbnails.isEmpty()) {
                final JsonObject image = channelInfoItem.getObject("contentImage");
                thumbnails = image.getObject("avatarViewModel").getObject("image").getArray("sources");
                if (thumbnails.isEmpty()) {
                    thumbnails = image.getObject("thumbnailViewModel").getObject("image").getArray("sources");
                }
            }
            final String url = thumbnails
                    .getObject(Math.max(0, thumbnails.size() - 2)).getString("url");

            return fixThumbnailUrl(url);
        } catch (final Exception e) {
            throw new ParsingException("Could not get thumbnail url", e);
        }
    }

    @Override
    public String getName() throws ParsingException {
        try {
            final String name = channelInfoItem.has("title")
                    ? getTextFromObject(channelInfoItem.getObject("title"))
                    : channelInfoItem.getObject("metadata").getObject("lockupMetadataViewModel")
                            .getObject("title").getString("content");
            if (Utils.isNullOrEmpty(name)) {
                throw new ParsingException("Missing channel name");
            }
            if (name.endsWith(ZULU_TOPIC_SUFFIX)) {
                return name.substring(0, name.length() - ZULU_TOPIC_SUFFIX.length())
                        + TOPIC_SUFFIX;
            }
            return name;
        } catch (final Exception e) {
            throw new ParsingException("Could not get name", e);
        }
    }

    @Override
    public String getUrl() throws ParsingException {
        final String id = getUploaderId();
        if (Utils.isNullOrEmpty(id)) {
            throw new ParsingException("Missing channel ID");
        }
        return YoutubeChannelLinkHandlerFactory.getInstance().getUrl("channel/" + id);
    }

    @Override
    public long getSubscriberCount() throws ParsingException {
        try {
            if (!channelInfoItem.has("subscriberCountText")) {
                // Subscription count is not available for this channel item.
                return -1;
            }

            if (withHandle) {
                if (channelInfoItem.has("videoCountText")) {
                    return Utils.mixedNumberWordToLong(getTextFromObject(
                            channelInfoItem.getObject("videoCountText")));
                } else {
                    return -1;
                }
            }

            return Utils.mixedNumberWordToLong(getTextFromObject(
                    channelInfoItem.getObject("subscriberCountText")));
        } catch (final Exception e) {
            throw new ParsingException("Could not get subscriber count", e);
        }
    }

    @Override
    public long getStreamCount() throws ParsingException {
        try {
            if (withHandle || !channelInfoItem.has("videoCountText")) {
                // Video count is not available, either the channel has no public uploads
                // or YouTube displays the channel handle instead.
                return ListExtractor.ITEM_COUNT_UNKNOWN;
            }

            return Long.parseLong(Utils.removeNonDigitCharacters(getTextFromObject(
                    channelInfoItem.getObject("videoCountText"))));
        } catch (final Exception e) {
            throw new ParsingException("Could not get stream count", e);
        }
    }

    @Override
    public boolean isVerified() throws ParsingException {
        return YoutubeParsingHelper.isVerified(channelInfoItem.getArray("ownerBadges"));
    }

    @Nullable
    @Override
    public String getUploaderId() {
        final String channelId = channelInfoItem.getString("channelId");
        if (!Utils.isNullOrEmpty(channelId)) {
            return channelId;
        }
        final String id = channelInfoItem.getString("contentId");
        if (!Utils.isNullOrEmpty(id) && id.startsWith("UC")) {
            return id;
        }
        final JsonObject endpoint = channelInfoItem.has("navigationEndpoint")
                ? channelInfoItem.getObject("navigationEndpoint")
                : channelInfoItem.getObject("rendererContext").getObject("commandContext")
                        .getObject("onTap").getObject("innertubeCommand");
        return YoutubeParsingHelper.getChannelIdFromNavigationEndpoint(endpoint);
    }

    @Override
    public String getDescription() throws ParsingException {
        try {
            if (!channelInfoItem.has("descriptionSnippet")) {
                // Channel have no description.
                return null;
            }

            return getTextFromObject(channelInfoItem.getObject("descriptionSnippet"));
        } catch (final Exception e) {
            throw new ParsingException("Could not get description", e);
        }
    }
}
