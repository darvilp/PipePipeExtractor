package org.schabi.newpipe.extractor.services.youtube.extractors;

import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.InfoItemsCollector.FilterConfig;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.channel.ChannelInfo;
import org.schabi.newpipe.extractor.channel.ChannelTabInfo;
import org.schabi.newpipe.extractor.downloader.CancellableCall;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.linkhandler.ChannelTabs;
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem;
import org.schabi.newpipe.extractor.services.youtube.YoutubeChannelHelper;
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Set;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class YoutubeChannelSearchTest {
    private static final String ID = "UCQr37RLNViAkEwli9WiaUug";
    private static final String CHANNEL = "https://www.youtube.com/channel/" + ID;
    private static final String SEARCH_ENDPOINT = """
            "endpoint":{"commandMetadata":{"webCommandMetadata":{"url":"/@example/search?query=full"}}},
            """;
    private static final String MESSAGE = """
            {"itemSectionRenderer":{"contents":[{"messageRenderer":{}}]}}
            """;
    private static final String NEXT = """
            {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"more"}}}}
            """;
    private final Queue<String> responses = new ArrayDeque<>();
    private String expectedEndpoint = "browse";
    private final List<JsonObject> requests = new ArrayList<>();
    private final Downloader previous = NewPipe.getDownloader();
    private Field version;
    private Object previousVersion;

    @BeforeEach
    void setUp() throws Exception {
        version = YoutubeParsingHelper.class.getDeclaredField("clientVersion");
        version.setAccessible(true);
        previousVersion = version.get(null);
        version.set(null, "2.20261001.01.00");
        setDownloader(new Downloader() {
            @Override
            public Response execute(final Request request) {
                assertTrue(request.url().contains("/youtubei/v1/" + expectedEndpoint + "?"),
                        request.url());
                try {
                    requests.add(JsonParser.object().from(new String(request.dataToSend(), UTF_8)));
                } catch (final Exception e) {
                    throw new AssertionError(e);
                }
                assertFalse(responses.isEmpty(), "Unexpected additional request");
                final String body = responses.remove();
                return new Response(200, "OK", null, body, body.getBytes(UTF_8), request.url());
            }

            @Override
            public CancellableCall executeAsync(final Request request, final AsyncCallback callback) {
                throw new AssertionError(request.url());
            }
        });
    }

    private static void setDownloader(final Downloader downloader) {
        NewPipe.init(downloader, NewPipe.getPreferredLocalization(), NewPipe.getPreferredContentCountry());
    }

    @AfterEach
    void tearDown() throws Exception {
        version.set(null, previousVersion);
        setDownloader(previous);
    }

    private static String tabs(final String tabs) {
        return """
                {"metadata":{"channelMetadataRenderer":{"title":"Example","externalId":"%s"}},
                 "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[%s]}}}
                """.formatted(ID, tabs);
    }

    private static String searchTab(final String endpoint, final String sections) {
        return tabs("""
                {"expandableTabRenderer":{%s"expanded":true,
                  "content":{"sectionListRenderer":{"contents":[%s]}}}}
                """.formatted(endpoint, sections));
    }

    private static String video(final String title) {
        return """
                {"itemSectionRenderer":{"contents":[{"videoRenderer":{"videoId":"examPL00001",
                  "title":{"simpleText":"%s"},"lengthText":{"simpleText":"4:15"},
                  "thumbnail":{"thumbnails":[{"url":"https://example.org/thumbnail.jpg"}]}}}]}}
                """.formatted(title);
    }

    private static String upload(final String id, final String title, final String channel) {
        return """
                {"playlistVideoRenderer":{"videoId":"%s", "title":{"simpleText":"%s"},
                  "shortBylineText":{"runs":[{"text":"Example","navigationEndpoint":{
                    "browseEndpoint":{"browseId":"%s"}}}]},
                  "lengthText":{"simpleText":"4:15"},
                  "thumbnail":{"thumbnails":[{"url":"https://example.org/thumbnail.jpg"}]}}}
                """.formatted(id, title, channel);
    }

    private static String uploads() {
        return tabs("""
                {"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                  {"itemSectionRenderer":{"contents":[
                    {"playlistVideoListRenderer":{"contents":[%s,%s,%s,%s]}}
                  ]}}
                ]}}}}
                """.formatted(upload("gbmt7JWQlww", "Food with Friends (ASL) | Full Episode", ID),
                upload("examPL00002", "Leaves FALLing", ID),
                upload("examPL00003", "Another video", ID),
                upload("examPL00004", "Full Fall", "UCabcdefghijklmnopqrstuv")));
    }

    private List<String> search(final String query) throws Exception {
        final var service = ServiceList.YouTube;
        final var handler = service.getChannelTabLHFactory().fromUrl(CHANNEL + "/search?query=" + query);
        final ChannelTabInfo info = ChannelTabInfo.getInfo(service, handler);
        assertEquals(ID, requests.get(0).getString("browseId"));
        assertEquals(query, requests.get(0).getString("query"));
        assertEquals("EgZzZWFyY2jyBgQKAloA", requests.get(0).getString("params"));
        return info.getRelatedItems().stream().map(InfoItem::getName).toList();
    }

    @Test
    void standardSearchNeedsOnlyOneRequest() throws Exception {
        responses.add(searchTab(SEARCH_ENDPOINT, video("Full episode")));
        assertEquals(List.of("Full episode"), search("full"));
    }

    @Test
    void expandedSearchDoesNotRequireAWebUrl() throws Exception {
        responses.add(searchTab("", video("Full episode")));
        assertEquals(List.of("Full episode"), search("full"));
    }

    @Test
    void firstMessageDoesNotHideLaterSections() throws Exception {
        responses.add(searchTab(SEARCH_ENDPOINT, MESSAGE + "," + video("Fall colors")));
        assertEquals(List.of("Fall colors"), search("fall"));
    }

    @Test
    void gridDoesNotHideLaterSectionsOrPagination() throws Exception {
        final String grid = """
                {"itemSectionRenderer":{"contents":[{"gridRenderer":{"items":[%s]}}]}}
                """.formatted(video("First result"));
        responses.add(searchTab(SEARCH_ENDPOINT, grid + "," + video("Second result") + "," + NEXT));
        final var service = ServiceList.YouTube;
        final var handler = service.getChannelTabLHFactory().fromUrl(CHANNEL + "/search?query=full");
        final var info = ChannelTabInfo.getInfo(service, handler);
        assertEquals(List.of("First result", "Second result"),
                info.getRelatedItems().stream().map(InfoItem::getName).toList());
        assertTrue(info.hasNextPage());
        assertEquals(1, requests.size());
    }

    @Test
    void searchCanStartWithJustAContinuation() throws Exception {
        responses.add(searchTab(SEARCH_ENDPOINT, NEXT));
        responses.add("""
                {"onResponseReceivedActions":[{"appendContinuationItemsAction":{
                  "continuationItems":[%s]}}]}
                """.formatted(video("Full episode")));
        assertEquals(List.of("Full episode"), search("full"));
        assertEquals("more", requests.get(1).getString("continuation"));
    }

    @Test
    void emptySearchUsesOnlyTheRequestedChannelsUploads() throws Exception {
        responses.add(searchTab(SEARCH_ENDPOINT, MESSAGE));
        responses.add(uploads());
        assertEquals(List.of("Food with Friends (ASL) | Full Episode"), search("full"));
        assertEquals("VLUUQr37RLNViAkEwli9WiaUug", requests.get(1).getString("browseId"));
        assertFalse(requests.get(1).has("query"));
    }

    @Test
    void missingSearchTabDoesNotReturnTheVideosTabAsResults() throws Exception {
        responses.add(tabs("""
                {"tabRenderer":{"selected":true,"tabIdentifier":"videos",
                  "content":{"sectionListRenderer":{"contents":[%s]}}}}
                """.formatted(video("Unrelated upload"))));
        responses.add(uploads());
        assertEquals(List.of("Leaves FALLing"), search("fall"));
    }

    @Test
    void filteredResultsStayHiddenWithoutTriggeringFallback() throws Exception {
        final var service = ServiceList.YouTube;
        final var types = service.getFilterTypes();
        final var config = service.getFilterConfig();
        try {
            service.setFilterTypes(Set.of("channels"));
            service.setFilterConfig(new FilterConfig(new ArrayList<>(List.of("blocked")),
                    new ArrayList<>(), false, false));
            responses.add(searchTab(SEARCH_ENDPOINT, video("blocked full episode")));
            assertEquals(List.of(), search("full"));
            assertEquals(1, requests.size());
        } finally {
            service.setFilterTypes(types);
            service.setFilterConfig(config);
        }
    }

    @Test
    void noTitleMatchStaysEmpty() throws Exception {
        responses.add(searchTab(SEARCH_ENDPOINT, MESSAGE));
        responses.add(uploads());
        assertTrue(search("unmatched").isEmpty());
        assertEquals(2, requests.size());
    }

    @Test
    void aChannelWithoutAnUploadsPlaylistCanHaveNoSearchMatches() throws Exception {
        responses.add(searchTab(SEARCH_ENDPOINT, MESSAGE));
        responses.add("""
                {"alerts":[{"alertRenderer":{"type":"ERROR",
                  "text":{"simpleText":"The playlist does not exist."}}}]}
                """);
        final var service = ServiceList.YouTube;
        final var handler = service.getChannelTabLHFactory().fromUrl(CHANNEL + "/search?query=absent");
        final var result = ChannelTabInfo.getInfo(service, handler);
        assertTrue(result.getRelatedItems().isEmpty());
        assertTrue(result.getErrors().isEmpty(), result.getErrors().toString());
        assertEquals(2, requests.size());
    }

    @Test
    void missingPlaylistAlertsStayDistinctFromOtherServiceFailures() throws Exception {
        for (final String text : List.of("Esta lista de reproducción no existe.",
                "Diese Playlist existiert nicht.", "Please sign in.")) {
            final var alert = com.grack.nanojson.JsonParser.object().from("""
                    {"alerts":[{"alertRenderer":{"type":"ERROR","text":{"simpleText":"%s"}}}]}
                    """.formatted(text));
            final var failure = org.junit.jupiter.api.Assertions.assertThrows(
                    org.schabi.newpipe.extractor.exceptions.ExtractionException.class,
                    () -> YoutubeParsingHelper.defaultAlertsCheck(alert));
            assertEquals(!text.startsWith("Please"), failure instanceof ContentNotAvailableException);
        }
    }

    @Test
    void topicShelvesKeepTheirOwnUploadersAndOnlyStreamsEnterTheQueue() throws Exception {
        final String cards = """
                {"richItemRenderer":{"content":{"lockupViewModel":{
                  "contentType":"LOCKUP_CONTENT_TYPE_STATION","contentId":"RDCLAK5uy_example",
                  "metadata":{"lockupMetadataViewModel":{"title":{"content":"Radio"}}},
                  "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{
                    "watchPlaylistEndpoint":{"playlistId":"RDCLAK5uy_example"}
                  }}}}
                }}}},
                {"richItemRenderer":{"content":{"videoRenderer":{"videoId":"examPL00001",
                    "title":{"simpleText":"From another creator"},
                    "ownerText":{"runs":[{"text":"Creator","navigationEndpoint":{
                      "browseEndpoint":{"browseId":"UCabcdefghijklmnopqrstuv"}}}]}
                }}}}
                """;
        responses.add(tabs("""
                {"tabRenderer":{"endpoint":{"commandMetadata":{"webCommandMetadata":{
                  "url":"/channel/%s/featured"}}},"selected":true,
                  "content":{"sectionListRenderer":{},"richGridRenderer":{"contents":[
                    {"richSectionRenderer":{"content":{"richShelfRenderer":{"contents":[%s]}}}}
                  ]}}}}
                """.formatted(ID, cards)));
        final ChannelInfo info = ChannelInfo.getInfo(ServiceList.YouTube, CHANNEL);
        assertFalse(info.getErrors().stream().anyMatch(ContentNotAvailableException.class::isInstance));
        assertEquals(List.of("Radio", "From another creator"),
                info.getFeaturedItems().stream().map(InfoItem::getName).toList());
        assertTrue(info.getFeaturedItems().get(0) instanceof PlaylistInfoItem);
        assertEquals("https://www.youtube.com/playlist?list=RDCLAK5uy_example",
                info.getFeaturedItems().get(0).getUrl());
        assertEquals(1, info.getRelatedItems().size());
        assertEquals("UCabcdefghijklmnopqrstuv", info.getRelatedItems().get(0).getUploaderId());
        assertEquals(1, requests.size());
    }

    @Test
    void stationRequestsUseOnlyThePlaylistUnlessYouTubeSuppliesAVideo() throws Exception {
        expectedEndpoint = "next";
        final String station = "RDCLAK5uy_n7qYFGNNJlUMlWstH9dZGGKsyzXcBuUm0";
        final String video = "examPL00001";
        final String response = """
                {"contents":{"twoColumnWatchNextResults":{"playlist":{"playlist":{"playlistId":"%s"}}}},
                 "currentVideoEndpoint":{"watchEndpoint":{"videoId":"%s"}}}
                """.formatted(station, video);
        responses.add(response);
        final var playlist = ServiceList.YouTube.getPlaylistExtractor(
                "https://www.youtube.com/playlist?list=" + station);
        playlist.fetchPage();
        assertEquals(station, requests.get(0).getString("playlistId"));
        assertFalse(requests.get(0).has("videoId"));
        assertEquals("https://i.ytimg.com/vi/" + video + "/hqdefault.jpg", playlist.getThumbnailUrl());

        responses.add(response);
        ServiceList.YouTube.getPlaylistExtractor(
                "https://www.youtube.com/watch?v=" + video + "&list=" + station).fetchPage();
        assertEquals(video, requests.get(1).getString("videoId"));
        assertEquals(video, YoutubeParsingHelper.extractVideoIdFromMixId("RDAMVM" + video));
    }

    private static String featuredPlaylists() {
        return """
                {"tabRenderer":{"tabIdentifier":"featured","content":{"sectionListRenderer":{"contents":[
                    {"itemSectionRenderer":{"contents":[{"shelfRenderer":{"content":{
                        "horizontalListRenderer":{"items":[{"gridPlaylistRenderer":{
                            "playlistId":"PLexample1234", "title":{"simpleText":"A collection"}
                        }}]}
                    }}}]}}
                ]}}}}
                """;
    }

    @Test
    void cartoonsTopicChannelKeepsItsSearchLabelWhenOpened() throws Exception {
        final String id = "UCVUqQBZtiy34_iN0040XUkA";
        responses.add("""
                {"metadata":{"channelMetadataRenderer":{"title":"Cartoons - Isihloko","externalId":"%s"}},
                 "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[%s]}}}
                """.formatted(id, featuredPlaylists()));
        final ChannelInfo info = ChannelInfo.getInfo(ServiceList.YouTube,
                "https://www.youtube.com/channel/" + id);
        assertEquals("Cartoons - Topic", info.getName());
        assertEquals(id, info.getId());
        assertEquals("A collection", info.getFeaturedItems().get(0).getName());
        assertEquals(1, requests.size());
    }

    @Test
    void topicLabelsAreConsistentAcrossChannelHeaderFallbacks() throws Exception {
        for (final String json : List.of(
                """
                {"header":{"pageHeaderRenderer":{"pageTitle":"Cartoons - Isihloko"}}}
                """,
                """
                {"header":{"c4TabbedHeaderRenderer":{"title":"Cartoons - Isihloko"}}}
                """,
                """
                {"microformat":{"microformatDataRenderer":{"title":"Cartoons - Isihloko"}}}
                """)) {
            final var response = JsonParser.object().from(json);
            assertEquals("Cartoons - Topic", YoutubeChannelHelper.getChannelName(
                    YoutubeChannelHelper.getChannelHeader(response), response, null));
        }
    }

    @Test
    void ageGateTitleTakesPrecedenceAndRequiresAChannelName() throws Exception {
        final var response = JsonParser.object().from("""
                {"metadata":{"channelMetadataRenderer":{"title":"Other"}}}
                """);
        final var header = YoutubeChannelHelper.getChannelHeader(response);
        final var gate = JsonParser.object().from("""
                {"channelTitle":"Cartoons - Isihloko"}
                """);
        assertEquals("Cartoons - Topic", YoutubeChannelHelper.getChannelName(header, response, gate));
        assertThrows(ParsingException.class, () ->
                YoutubeChannelHelper.getChannelName(header, response, new JsonObject()));
        assertEquals("Other", YoutubeChannelHelper.getChannelName(header, response, null));
        assertEquals("Unknown", YoutubeChannelHelper.getChannelName(header, new JsonObject(), null));
    }

    @Test
    void legacyPlaylistOnlyPageDoesNotRequireVideosOrAMusicLabel() throws Exception {
        responses.add(tabs(featuredPlaylists()));
        final var info = ChannelInfo.getInfo(ServiceList.YouTube, CHANNEL);
        assertTrue(info.getRelatedItems().isEmpty());
        assertEquals(List.of("A collection"), info.getFeaturedItems().stream().map(InfoItem::getName).toList());
        assertFalse(info.getErrors().stream().anyMatch(ContentNotAvailableException.class::isInstance));
    }

    @Test
    void homeCanFillTheMissingVideosTabAlongsideReleases() throws Exception {
        responses.add(tabs(featuredPlaylists() + """
                ,{"tabRenderer":{"endpoint":{"commandMetadata":{"webCommandMetadata":{
                    "url":"/@example/releases"}}}}}
                """));
        final var info = ChannelInfo.getInfo(ServiceList.YouTube, CHANNEL);
        assertEquals("A collection", info.getFeaturedItems().get(0).getName());
        assertEquals(ChannelTabs.ALBUMS, info.getTabs().get(0).getContentFilters().get(0).getName());
    }

    @Test
    void releasesKeepAlbumAndPlaylistCardsInChannelOrder() throws Exception {
        responses.add(tabs("""
                {"tabRenderer":{"endpoint":{"commandMetadata":{"webCommandMetadata":{
                  "url":"/@example/releases"}}},"content":{"richGridRenderer":{"contents":[
                  {"richItemRenderer":{"content":{"lockupViewModel":{
                    "contentType":"LOCKUP_CONTENT_TYPE_ALBUM","contentId":"OLAK5uy_example1",
                    "metadata":{"lockupMetadataViewModel":{"title":{"content":"Greatest Toons"}}}
                  }}}},
                  {"richItemRenderer":{"content":{"lockupViewModel":{
                    "contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST","contentId":"OLAK5uy_example2",
                    "metadata":{"lockupMetadataViewModel":{"title":{"content":"Toontastic"}}}
                  }}}}
                ]}}}}
                """));
        final var service = ServiceList.YouTube;
        final var tab = service.getChannelTabLHFactory().fromUrl(CHANNEL + "/releases");
        final var releases = ChannelTabInfo.getInfo(service, tab).getRelatedItems();
        assertEquals(List.of("Greatest Toons", "Toontastic"),
                releases.stream().map(InfoItem::getName).toList());
        assertTrue(releases.stream().allMatch(PlaylistInfoItem.class::isInstance));
        assertEquals(1, requests.size());
    }

    @Test
    void standardVideoTabTakesPriorityOverHome() throws Exception {
        responses.add(tabs(featuredPlaylists() + """
                ,{"tabRenderer":{"endpoint":{"commandMetadata":{"webCommandMetadata":{
                    "url":"/@example/videos"}}},"content":{"richGridRenderer":{"contents":[]}}}}
                """));
        final var info = ChannelInfo.getInfo(ServiceList.YouTube, CHANNEL);
        assertTrue(info.getFeaturedItems().isEmpty());
        assertEquals(ChannelTabs.VIDEOS, info.getTabs().get(0).getContentFilters().get(0).getName());
    }

    @Test
    void filteringAllFeaturedCardsDoesNotTurnThePageIntoAnUnsupportedChannel() throws Exception {
        final var service = ServiceList.YouTube;
        final var types = service.getFilterTypes();
        final var config = service.getFilterConfig();
        try {
            service.setFilterTypes(Set.of("channels"));
            service.setFilterConfig(new FilterConfig(new ArrayList<>(List.of("collection")),
                    new ArrayList<>(), false, false));
            responses.add(tabs(featuredPlaylists()));
            final var info = ChannelInfo.getInfo(service, CHANNEL);
            assertEquals(1, info.getFilteredCount());
            assertTrue(info.getFeaturedItems().isEmpty());
            assertFalse(info.getErrors().stream().anyMatch(ContentNotAvailableException.class::isInstance));
        } finally {
            service.setFilterTypes(types);
            service.setFilterConfig(config);
        }
    }

    @Test
    void nonSearchTabDoesNotFallBackToUploads() throws Exception {
        responses.add(searchTab("", video("Search only")));
        final var service = ServiceList.YouTube;
        final var handler = service.getChannelTabLHFactory().fromUrl(CHANNEL + "/videos");
        assertTrue(ChannelTabInfo.getInfo(service, handler).getRelatedItems().isEmpty());
        assertEquals(1, requests.size());
        assertFalse(requests.get(0).has("query"));
    }
}
