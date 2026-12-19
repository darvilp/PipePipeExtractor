package org.schabi.newpipe.extractor.sponsorblock;

import okhttp3.HttpUrl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.CancellableCall;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.stream.StreamInfo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SponsorBlockHookTest {
    private static final String VIDEO_ID = "aqz-KE-bpKQ";
    private static final String YOUTUBE_URL = "https://www.youtube.com/watch?v=" + VIDEO_ID;
    private static final String BILIBILI_URL = "https://www.bilibili.com/video/BV1xx411c7mD";

    private Downloader previousDownloader;
    private String responseBody = "[]";
    private HttpUrl requestedUrl;

    @BeforeEach
    void interceptRequests() {
        previousDownloader = NewPipe.getDownloader();
        setDownloader(new Downloader() {
            @Override
            public Response execute(final Request request) {
                requestedUrl = HttpUrl.get(request.url());
                return new Response(200, "OK", null, responseBody, null, request.url());
            }

            @Override
            public CancellableCall executeAsync(final Request request, final AsyncCallback callback) {
                throw new AssertionError("Unexpected asynchronous request");
            }
        });
    }

    @AfterEach
    void restoreDownloader() {
        setDownloader(previousDownloader);
    }

    @Test
    void enabledYouTubeHookIsRequestedAndParsedAlongsidePreview() throws Exception {
        final SponsorBlockApiSettings settings = new SponsorBlockApiSettings();
        settings.includePreviewCategory = true;
        settings.includeHookCategory = true;
        responseBody = """
                [{"videoID":"aqz-KE-bpKQ","segments":[{"segment":[0,2],"UUID":"a-hook",
                  "category":"hook","actionType":"skip"}]}]
                """;

        final SponsorBlockSegment[] segments = SponsorBlockExtractorHelper.getSegments(
                ServiceList.YouTube.getStreamExtractor(YOUTUBE_URL), settings);

        assertEquals("[\"preview\",\"hook\"]", requestedUrl.queryParameter("categories"));
        assertEquals(1, segments.length);
        assertEquals(SponsorBlockCategory.HOOK, segments[0].category);
    }

    @Test
    void disabledHookAndBiliBiliDoNotRequestHook() throws Exception {
        final SponsorBlockApiSettings settings = new SponsorBlockApiSettings();
        SponsorBlockExtractorHelper.getSegments(ServiceList.YouTube.getStreamExtractor(YOUTUBE_URL),
                settings);
        assertNull(requestedUrl);

        settings.includeHookCategory = true;
        settings.includeSponsorCategory = true;
        SponsorBlockExtractorHelper.getSegments(ServiceList.BiliBili.getStreamExtractor(BILIBILI_URL),
                settings);
        assertNull(requestedUrl);
        settings.biliBiliApiUrl = "https://example.org/api/";
        SponsorBlockExtractorHelper.getSegments(ServiceList.BiliBili.getStreamExtractor(BILIBILI_URL),
                settings);
        assertEquals("example.org", requestedUrl.host());
        assertEquals("[\"sponsor\"]", requestedUrl.queryParameter("categories"));
        assertFalse(requestedUrl.queryParameterNames().contains("userAgent"));
    }

    @Test
    void hookSubmissionUsesBothBoundariesAndTheSkipAction() throws Exception {
        final int service = ServiceList.YouTube.getServiceId();
        final StreamInfo info = new StreamInfo(service, VIDEO_ID, YOUTUBE_URL, "Test video");
        final SponsorBlockSegment segment = new SponsorBlockSegment(null, 1_250, 2_500,
                SponsorBlockCategory.HOOK, SponsorBlockAction.SKIP, service, null);
        SponsorBlockExtractorHelper.submitSponsorBlockSegment(info, segment,
                "https://example.com/api/", "test-user");

        assertTrue(requestedUrl.encodedPath().endsWith("/skipSegments"));
        assertEquals("hook", requestedUrl.queryParameter("category"));
        assertEquals("skip", requestedUrl.queryParameter("actionType"));
        assertEquals("1.25", requestedUrl.queryParameter("startTime"));
        assertEquals("2.5", requestedUrl.queryParameter("endTime"));
    }

    private static void setDownloader(final Downloader downloader) {
        NewPipe.init(downloader, NewPipe.getPreferredLocalization(), NewPipe.getPreferredContentCountry());
    }
}
