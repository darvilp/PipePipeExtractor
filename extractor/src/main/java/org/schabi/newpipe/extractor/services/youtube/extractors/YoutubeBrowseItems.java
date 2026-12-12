package org.schabi.newpipe.extractor.services.youtube.extractors;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import org.schabi.newpipe.extractor.MultiInfoItemsCollector;
import org.schabi.newpipe.extractor.localization.TimeAgoParser;

/** Shared YouTube cards. Follow only content containers, never menus or autoplay previews. */
final class YoutubeBrowseItems {
    private final MultiInfoItemsCollector collector;
    private final TimeAgoParser timeAgo;

    YoutubeBrowseItems(final MultiInfoItemsCollector collector, final TimeAgoParser timeAgo) {
        this.collector = collector;
        this.timeAgo = timeAgo;
    }

    private void collectAll(final JsonArray items) {
        for (int i = 0; i < items.size(); i++) {
            collect(items.getObject(i));
        }
    }

    void collect(final JsonObject item) {
        if (item.has("lockupViewModel")) {
            collectLockup(item.getObject("lockupViewModel"));
        } else if (item.has("videoRenderer") || item.has("gridVideoRenderer")) {
            collector.commit(new YoutubeStreamInfoItemExtractor(item.getObject(
                    item.has("videoRenderer") ? "videoRenderer" : "gridVideoRenderer"), timeAgo));
        } else if (item.has("channelRenderer") || item.has("gridChannelRenderer")) {
            collector.commit(new YoutubeChannelInfoItemExtractor(item.getObject(
                    item.has("channelRenderer") ? "channelRenderer" : "gridChannelRenderer")));
        } else if (item.has("playlistRenderer") || item.has("gridPlaylistRenderer")) {
            collector.commit(new YoutubePlaylistInfoItemExtractor(item.getObject(
                    item.has("playlistRenderer") ? "playlistRenderer" : "gridPlaylistRenderer")));
        } else if (item.has("shortsLockupViewModel")) {
            collector.commit(new YoutubeShortsInfoItemExtractor(item.getObject("shortsLockupViewModel")));
        } else if (item.has("richGridRenderer")
                && !item.getObject("richGridRenderer").getArray("contents").isEmpty()) {
            collectAll(item.getObject("richGridRenderer").getArray("contents"));
        } else if (item.has("richSectionRenderer")) {
            collect(item.getObject("richSectionRenderer").getObject("content"));
        } else if (item.has("richShelfRenderer")) {
            collectAll(item.getObject("richShelfRenderer").getArray("contents"));
        } else if (item.has("richItemRenderer")) {
            collect(item.getObject("richItemRenderer").getObject("content"));
        } else if (item.has("gridShelfViewModel")) {
            collectAll(item.getObject("gridShelfViewModel").getArray("contents"));
        } else if (item.has("sectionListRenderer")) {
            collectAll(item.getObject("sectionListRenderer").getArray("contents"));
        } else if (item.has("itemSectionRenderer")) {
            collectAll(item.getObject("itemSectionRenderer").getArray("contents"));
        } else if (item.has("shelfRenderer")) {
            collect(item.getObject("shelfRenderer").getObject("content"));
        } else if (item.has("horizontalListRenderer")) {
            collectAll(item.getObject("horizontalListRenderer").getArray("items"));
        } else if (item.has("expandedShelfContentsRenderer")) {
            collectAll(item.getObject("expandedShelfContentsRenderer").getArray("items"));
        } else if (item.has("gridRenderer")) {
            collectAll(item.getObject("gridRenderer").getArray("items"));
        }
    }

    private void collectLockup(final JsonObject card) {
        switch (card.getString("contentType", "")) {
            case "LOCKUP_CONTENT_TYPE_CHANNEL":
                collector.commit(new YoutubeChannelInfoItemExtractor(card));
                break;
            case "LOCKUP_CONTENT_TYPE_VIDEO":
            case "LOCKUP_CONTENT_TYPE_EPISODE":
                collector.commit(new YoutubeLockupStreamInfoItemExtractor(card, timeAgo));
                break;
            case "LOCKUP_CONTENT_TYPE_PLAYLIST":
            case "LOCKUP_CONTENT_TYPE_ALBUM":
            case "LOCKUP_CONTENT_TYPE_PODCAST":
            case "LOCKUP_CONTENT_TYPE_STATION":
                collector.commit(new YoutubeMixOrPlaylistLockupInfoItemExtractor(card));
                break;
        }
    }
}
