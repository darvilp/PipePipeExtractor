package org.schabi.newpipe.extractor.services.youtube.extractors;

import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.channel.ChannelInfoItem;
import org.schabi.newpipe.extractor.downloader.CancellableCall;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler;
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem;
import org.schabi.newpipe.extractor.services.youtube.search.filter.YoutubeSearchSortFilter;
import org.schabi.newpipe.extractor.services.youtube.search.filter.protobuf.TypeFilter;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItemsCollector;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS;
import static org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS;
import static org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory.MUSIC_SONGS;
import static org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS;

class YoutubeSearchMetadataTest {
    private Downloader previousDownloader;

    @BeforeEach
    void installOfflineDownloader() {
        previousDownloader = NewPipe.getDownloader();
        setDownloader(new Downloader() {
            @Override
            public Response execute(final Request request) {
                throw new AssertionError("Unexpected network request: " + request.url());
            }

            @Override
            public CancellableCall executeAsync(final Request request, final AsyncCallback callback) {
                throw new AssertionError("Unexpected network request: " + request.url());
            }
        });
    }

    @AfterEach
    void restoreDownloader() {
        setDownloader(previousDownloader);
    }

    private static void setDownloader(final Downloader downloader) {
        NewPipe.init(downloader, NewPipe.getPreferredLocalization(),
                NewPipe.getPreferredContentCountry());
    }

    @Test
    void channelSearchFilterSurvivesUrlEncoding() throws Exception {
        final YoutubeSearchSortFilter filter = new YoutubeSearchSortFilter();
        final String encoded = filter.encodeSp(null, null, TypeFilter.channel, null, null, null);
        assertEquals((long) TypeFilter.channel.getValue(), filter.decodeSp(encoded).filter.type);
    }

    @Test
    void musicSearchReadsSongPlaysFromTheExtraColumnAndKeepsTheDuration() throws Exception {
        final var item = JsonParser.object().from("""
                {"playlistItemData":{"videoId":"eXamp1e0001"},"flexColumns":[
                  {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song"}]}}},
                  {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
                    {"text":"Cartoons"},{"text":" • "},{"text":"1998"},{"text":" • "},{"text":"3:12"}]}}},
                  {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"5.6M plays"}]}}}
                ]}
                """);
        final var details = item.getArray("flexColumns").getObject(1)
                .getObject("musicResponsiveListItemFlexColumnRenderer").getObject("text").getArray("runs");
        final var song = new YoutubeMusicSongOrVideoInfoItemExtractor(item, details, MUSIC_SONGS);
        final var stream = new StreamInfoItemsCollector(ServiceList.YouTube.getServiceId()).extract(song);
        assertEquals(5_600_000, stream.getViewCount());
        assertEquals(192, stream.getDuration());
        assertEquals("Cartoons", stream.getUploaderName());
        item.getArray("flexColumns").remove(2);
        assertEquals(-1, song.getViewCount());
    }

    @Test
    void musicSearchOnlyAcceptsLabelledCountsInMetadata() throws Exception {
        for (final String filter : List.of(MUSIC_SONGS, MUSIC_VIDEOS)) {
            for (final var example : Map.of("1.8B views", 1_800_000_000L, "785K plays", 785_000L,
                    "9,876 views", 9876L, "1 play", 1L, "No plays", 0L, "No views", 0L,
                    "1989", -1L, "35 songs", -1L, "3:25", -1L, "Album X", -1L).entrySet()) {
                final var details = JsonParser.array().from("""
                        [{"text":"Artist"},{"text":" • "},{"text":"%s"},{"text":" • "},
                         {"text":"Extra metadata"},{"text":" • "},{"text":"4:02"}]
                        """.formatted(example.getKey()));
                final var row = new YoutubeMusicSongOrVideoInfoItemExtractor(new JsonObject(), details, filter);
                assertEquals(example.getValue().longValue(), row.getViewCount(), example.getKey());
            }
        }
    }

    @Test
    void musicSearchChoosesLargestUsableImageForEveryFilter() throws Exception {
        final var item = musicThumbnails("""
                {"url":"//images.example.org/small","width":60,"height":60},
                {"url":"//images.example.org/large","width":544,"height":544},
                {"url":"","width":1080,"height":1080},
                {"url":"//images.example.org/medium","width":120,"height":120}
                """);
        final var empty = JsonParser.array().from("[]");
        final String expected = "https://images.example.org/large";
        assertEquals(expected, new YoutubeMusicArtistInfoItemExtractor(item).getThumbnailUrl());
        for (final String filter : List.of(MUSIC_SONGS, MUSIC_VIDEOS)) {
            assertEquals(expected, new YoutubeMusicSongOrVideoInfoItemExtractor(item, empty, filter)
                    .getThumbnailUrl());
        }
        for (final String filter : List.of(MUSIC_ALBUMS, MUSIC_PLAYLISTS)) {
            assertEquals(expected, new YoutubeMusicAlbumOrPlaylistInfoItemExtractor(item, empty, filter)
                    .getThumbnailUrl());
        }
    }

    @Test
    void musicSearchOnlyResizesRecognizedSmallSquareArtwork() throws Exception {
        for (final String host : List.of("yt3.googleusercontent.com", "lh3.googleusercontent.com")) {
            final String base = "https://" + host + "/cover";
            assertEquals(base + "=w480-h480-p-l90-rj", musicCover(base + "=w120-h120-p-l90-rj"));
            assertEquals(base + "=w544-h544-l90-rj", musicCover(base + "=w544-h544-l90-rj"));
            assertEquals(base + "=w120-h90", musicCover(base + "=w120-h90"));
            assertEquals(base + "=w60-h600", musicCover(base + "=w60-h600"));
        }
        for (final String url : List.of("https://i.ytimg.com/vi/example/sddefault.jpg",
                "https://example.org/art=w60-h60", "https://lh3.googleusercontent.com/art=w60-h60?sig=1")) {
            assertEquals(url, musicCover(url));
        }
    }

    private static String musicCover(final String url) throws Exception {
        return new YoutubeMusicArtistInfoItemExtractor(musicThumbnails(
                "{\"url\":\"" + url + "\"}")).getThumbnailUrl();
    }

    private static JsonObject musicThumbnails(final String rows) throws Exception {
        return JsonParser.object().from("""
                {"thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[%s]}}}}
                """.formatted(rows));
    }

    @Test
    void musicTranslatesTopicLabelsOnlyOnArtistNames() throws Exception {
        final JsonObject item = JsonParser.object().from("""
                {"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{
                    "text":{"simpleText":"Cartoons - Isihloko"}}}]}
                """);
        final var details = JsonParser.array().from("""
                [{"text":"Cartoons - Isihloko"},{"text":" • "},{"text":"Cartoons - Isihloko"}]
                """);
        final var artist = new YoutubeMusicArtistInfoItemExtractor(item);
        final var song = new YoutubeMusicSongOrVideoInfoItemExtractor(item, details, MUSIC_SONGS);
        final var album = new YoutubeMusicAlbumOrPlaylistInfoItemExtractor(item, details, MUSIC_ALBUMS);
        assertEquals("Cartoons - Topic", artist.getName());
        assertEquals("Cartoons - Topic", song.getUploaderName());
        assertEquals("Cartoons - Topic", album.getUploaderName());
        assertEquals("Cartoons - Isihloko", song.getName());
        assertEquals("Cartoons - Isihloko", album.getName());
    }

    @Test
    void channelCardsOpenTheSamePageWithOrWithoutATopicSuffix() throws Exception {
        final List<InfoItem> results = search("""
                {"channelRenderer":{"title":{"simpleText":"Group - Isihloko"},
                  "navigationEndpoint":{"browseEndpoint":{"browseId":"UCabcdefghijklmnopqrstuv"}}}},
                {"lockupViewModel":{"contentType":"LOCKUP_CONTENT_TYPE_CHANNEL",
                  "contentId":"UC0123456789abcdefghijkl",
                  "contentImage":{"avatarViewModel":{"image":{"sources":[{"url":"https://example.org/art.jpg"}]}}},
                  "metadata":{"lockupMetadataViewModel":{"title":{"content":"Soundscapes"}}}}}
                """);
        assertEquals(2, results.size());
        assertEquals("Group - Topic", results.get(0).getName());
        assertEquals("https://www.youtube.com/channel/UCabcdefghijklmnopqrstuv", results.get(0).getUrl());
        assertEquals("Soundscapes", results.get(1).getName());
        assertEquals("UC0123456789abcdefghijkl", ((ChannelInfoItem) results.get(1)).getUploaderId());
        assertEquals("https://www.youtube.com/channel/UC0123456789abcdefghijkl", results.get(1).getUrl());
        assertEquals("https://example.org/art.jpg", results.get(1).getThumbnailUrl());
    }

    @Test
    void shortsInSearchShelvesKeepViewsSeparateFromAgeAndChannel() throws Exception {
        final var item = (StreamInfoItem) search("""
                {"gridShelfViewModel": {"contents": [%s]}}
                """.formatted(shortWithReelHeader())).get(0);
        assertEquals(2_400_000, item.getViewCount());
        assertEquals("Mississippi Hippie", item.getUploaderName());
        assertEquals("UCabcdefghijklmnopqrstuv", item.getUploaderId());
        assertTrue(item.isShortFormContent());
    }

    @Test
    void shortsSearchHandlesBothMetadataFormatsAndMissingCounts() throws Exception {
        for (final var example : Map.of("6.8M views", 6_800_000L, "342K views · 2d ago", 342_000L,
                "1,203,331 views", 1_203_331L, "1 view", 1L, "No views", 0L,
                "Akukho ukubukwa", 0L, "7 days ago", -1L, "✪ Members for 2 years", -1L,
                "3:25", -1L, "Channel 42", -1L).entrySet()) {
            for (final String format : List.of(
                    "\"secondRow\":{\"metadataParts\":[{\"text\":{\"content\":\"%s\"}}]}",
                    "\"secondaryText\":{\"content\":\"%s\"}")) {
                assertEquals(example.getValue().longValue(),
                        shortInSearch(format.formatted(example.getKey()), "").getViewCount(),
                        example.getKey());
            }
        }
    }

    @Test
    void shortsSearchFallsBackWithoutTreatingTitleNumbersAsViews() throws Exception {
        assertEquals(1_200_000, shortInSearch("""
                "secondRow":{"metadataParts":[{"text":{"content":"1,2\u00a0M\u00a0views"}}]},
                "secondaryText":{"content":"3 views"}
                """, "Song 1998, 4 views - play Short").getViewCount());
        assertEquals(785_000, shortInSearch("""
                "secondRow":{"metadataParts":[{"text":{"content":"1 day ago"}}]},
                "secondaryText":{"content":"785K views"}
                """, "").getViewCount());
        assertEquals(342_000, shortInSearch("",
                "Song 1998, 342 thousand views, 2 days ago - play Short").getViewCount());
        assertEquals(-1, shortInSearch("",
                "Song 1998, 2 days ago - play Short").getViewCount());
        assertEquals(-1, shortInSearch("",
                "Song 1998 remix with 5 million views - play Short").getViewCount());
    }

    private static StreamInfoItem shortInSearch(final String metadata, final String accessibility)
            throws Exception {
        return (StreamInfoItem) search("""
                {"shortsLockupViewModel": {
                  "overlayMetadata": {"primaryText": {"content": "Song 1998"}%s},
                  "accessibilityText": "%s",
                  "thumbnail": {"sources": [{"url": "https://i.ytimg.com/vi/examPL00002/hqdefault.jpg"}]},
                  "onTap": {"innertubeCommand": {
                    "commandMetadata": {"webCommandMetadata": {"url": "/shorts/examPL00002"}},
                    "reelWatchEndpoint": {"videoId": "examPL00002"}
                  }}
                }}
                """.formatted(metadata.isEmpty() ? "" : ", " + metadata, accessibility)).get(0);
    }

    @Test
    void searchLeavesTheBylineEmptyWhenTheLockupHasNoChannel() throws Exception {
        final StreamInfoItem item = shortInSearch("", "");

        assertEquals("", item.getUploaderName());
        assertEquals(-1, item.getViewCount());
    }

    @Test
    void searchNormalizesTheZuluMixLabelAndKeepsCreatorPlaylistTitles() throws Exception {
        final List<InfoItem> results = search(
                lockup("RDeXamp1e0001", "Imiksi • Eurodance") + ","
                        + lockup("PLexample", "Imiksi • My own playlist"));

        assertEquals("Mix • Eurodance", results.get(0).getName());
        assertEquals("YouTube", ((PlaylistInfoItem) results.get(0)).getUploaderName());
        assertEquals("Imiksi • My own playlist", results.get(1).getName());
    }

    @Test
    void favoritesIsTranslatedOnlyForGeneratedYoutubeLabels() throws Exception {
        final List<InfoItem> results = search(
                lockup("FLfixture123", "Izintandokazi") + ","
                        + lockup("RDeXamp1e0001", "izintandokazi • Cartoons") + ","
                        + lockup("PLfixture123", "Izintandokazi"));
        assertEquals("Favorites", results.get(0).getName());
        assertEquals("Favorites • Cartoons", results.get(1).getName());
        assertEquals("Izintandokazi", results.get(2).getName());
        assertEquals("Favorites", playlistName("FLfixture123", "Izintandokazi", true));
        assertEquals("Izintandokazi", playlistName("PLfixture123", "Izintandokazi", false));
        assertEquals("Izintandokazi Zami", playlistName("FLfixture123", "Izintandokazi Zami", false));
        assertEquals("Izintandokazi", playlistName("OLAK5uy_fixture", "Izintandokazi", false));
    }

    @Test
    void favoritesTitleIsConsistentAcrossPlaylistCards() throws Exception {
        final JsonObject renderer = JsonParser.object().from("""
                {"playlistId": "FLfixture123", "title": {"simpleText": "Izintandokazi"}}
                """);
        assertEquals("Favorites", new YoutubePlaylistInfoItemExtractor(renderer).getName());
        assertEquals("Favorites", new YoutubeMixOrPlaylistInfoItemExtractor(renderer).getName());
        final JsonObject item = JsonParser.object().from("""
                {"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{
                  "text":{"simpleText":"Izintandokazi"}}}],
                 "overlay":{"musicItemThumbnailOverlayRenderer":{"content":{"musicPlayButtonRenderer":{
                  "playNavigationEndpoint":{"watchPlaylistEndpoint":{"playlistId":"FLfixture123"}}
                 }}}}}
                """);
        assertEquals("Favorites", new YoutubeMusicAlbumOrPlaylistInfoItemExtractor(
                item, JsonParser.array().from("[]"), MUSIC_PLAYLISTS).getName());
    }

    @Test
    void legacyMixCardsAlsoNormalizeMiddleDotAndDashSeparators() throws Exception {
        for (final String separator : List.of(" · ", " - ", "\u00a0•\u00a0")) {
            final JsonObject renderer = JsonParser.object().from("""
                    {"playlistId": "RDeXamp1e0001", "title": {"simpleText": "%s"}}
                    """.formatted("Imiksi" + separator + "Eurodance"));
            assertEquals("Mix" + separator + "Eurodance",
                    new YoutubeMixOrPlaylistInfoItemExtractor(renderer).getName());
        }
    }

    @Test
    void openMixUsesTheSameLabelAsItsSearchResult() throws Exception {
        final YoutubeMixPlaylistExtractor mix = (YoutubeMixPlaylistExtractor) ServiceList.YouTube
                .getPlaylistExtractor("https://www.youtube.com/watch?v=eXamp1e0001&list=RDeXamp1e0001");
        final Field playlist = YoutubeMixPlaylistExtractor.class.getDeclaredField("playlistData");
        playlist.setAccessible(true);
        playlist.set(mix, JsonParser.object().from("""
                {"title": {"simpleText": "Imiksi • Eurodance"}}
                """));

        assertEquals("Mix • Eurodance", mix.getName());
    }

    @Test
    void openAlbumNormalizesTheZuluLabelFromEitherTitleField() throws Exception {
        final String name = "I-albhamu - Led Zeppelin IV (Remaster)";
        final String expected = "Album - Led Zeppelin IV (Remaster)";

        assertEquals(expected, playlistName("OLAK5uy_fixture", name, false));
        assertEquals(expected, playlistName("OLAK5uy_fixture", name, true));
    }

    @Test
    void openPlaylistPreservesUserTitlesAndAlbumNamesWithoutALabel() throws Exception {
        assertEquals("I-albhamu - My compilation",
                playlistName("PLfixture123", "I-albhamu - My compilation", false));
        assertEquals("I-albhamu Yami",
                playlistName("OLAK5uy_fixture", "I-albhamu Yami", false));
    }

    private static String playlistName(final String id, final String title,
                                       final boolean useFallback) throws Exception {
        final YoutubePlaylistExtractor playlist = (YoutubePlaylistExtractor) ServiceList.YouTube
                .getPlaylistExtractor("https://www.youtube.com/playlist?list=" + id);
        final Field sidebar = YoutubePlaylistExtractor.class.getDeclaredField("playlistInfo");
        sidebar.setAccessible(true);
        sidebar.set(playlist, JsonParser.object().from(useFallback ? "{}"
                : """
                    {"title": {"simpleText": "%s"}}
                    """.formatted(title)));

        if (useFallback) {
            final Field response = YoutubePlaylistExtractor.class.getDeclaredField(
                    "browseResponse");
            response.setAccessible(true);
            response.set(playlist, JsonParser.object().from("""
                    {"microformat": {"microformatDataRenderer": {"title": "%s"}}}
                    """.formatted(title)));
        }
        return playlist.getName();
    }

    private static List<InfoItem> search(final String rows) throws Exception {
        final String url = "https://www.youtube.com/results?search_query=fixture";
        final YoutubeSearchExtractor search = new YoutubeSearchExtractor(ServiceList.YouTube,
                new SearchQueryHandler(url, url, "fixture", List.of(), List.of()));
        final Field data = YoutubeSearchExtractor.class.getDeclaredField("initialData");
        data.setAccessible(true);
        data.set(search, JsonParser.object().from("""
                {"contents": {"twoColumnSearchResultsRenderer": {"primaryContents": {
                  "sectionListRenderer": {"contents": [
                    {"itemSectionRenderer": {"contents": [%s]}}
                  ]}
                }}}}
                """.formatted(rows)));
        return search.getInitialPageInternal().getItems();
    }

    private static String lockup(final String playlistId, final String title) {
        return """
                {"lockupViewModel": {
                  "contentId": "%s", "contentType": "LOCKUP_CONTENT_TYPE_PLAYLIST",
                  "metadata": {"lockupMetadataViewModel": {"title": {"content": "%s"}}},
                  "contentImage": {"collectionThumbnailViewModel": {"primaryThumbnail": {"thumbnailViewModel": {
                    "image": {"sources": [{"url": "https://i.ytimg.com/vi/eXamp1e0001/hqdefault.jpg"}]}
                  }}}},
                  "rendererContext": {"commandContext": {"onTap": {"innertubeCommand": {
                    "watchEndpoint": {"videoId": "eXamp1e0001", "playlistId": "%s"}
                  }}}}
                }}
                """.formatted(playlistId, title, playlistId);
    }

    private static String shortWithReelHeader() {
        return """
                {"shortsLockupViewModel": {
                  "overlayMetadata": {
                    "primaryText": {"content": "Just Be Confident and Stand Tall!"},
                    "secondRow": {"metadataParts": [
                      {"text": {"content": "Channel 42"}},
                      {"text": {"content": "2.4M ukubukwa · 6 days ago"}}
                    ]}
                  },
                  "thumbnail": {"sources": [{"url": "https://i.ytimg.com/vi/eXamp1e0001/hqdefault.jpg"}]},
                  "onTap": {"innertubeCommand": {
                    "commandMetadata": {"webCommandMetadata": {"url": "/shorts/eXamp1e0001"}},
                    "reelWatchEndpoint": {"videoId": "eXamp1e0001", "overlay": {"reelPlayerOverlayRenderer": {
                      "reelPlayerHeaderSupportedRenderers": {"reelPlayerHeaderRenderer": {
                        "channelTitleText": {"simpleText": "Mississippi Hippie"},
                        "channelNavigationEndpoint": {"browseEndpoint": {"browseId": "UCabcdefghijklmnopqrstuv"}}
                      }}
                    }}}
                  }}
                }}
                """;
    }
}
