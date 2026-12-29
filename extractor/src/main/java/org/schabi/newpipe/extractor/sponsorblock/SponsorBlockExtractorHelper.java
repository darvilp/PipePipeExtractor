package org.schabi.newpipe.extractor.sponsorblock;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonParserException;

import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.CancellableCall;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.exceptions.AntiBotException;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.services.bilibili.BilibiliService;
import org.schabi.newpipe.extractor.stream.StreamExtractor;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.utils.Utils;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import okhttp3.HttpUrl;

public final class SponsorBlockExtractorHelper {
    private static final String YOUTUBE_API_URL = "https://sponsor.ajay.app/api/";

    private SponsorBlockExtractorHelper() {
    }

    private static final Semaphore REQUESTS = new Semaphore(6);
    private static final ScheduledThreadPoolExecutor DEADLINES =
            new ScheduledThreadPoolExecutor(1, task -> {
                final Thread timer = new Thread(task, "SponsorBlock-deadline");
                timer.setDaemon(true);
                return timer;
            });
    static {
        DEADLINES.setRemoveOnCancelPolicy(true);
    }

    public static CompletableFuture<SponsorBlockSegment[]> getSegmentsAsync(
            final StreamExtractor extractor, final SponsorBlockApiSettings settings) {
        try {
            final String url = segmentsUrl(extractor, settings);
            if (url != null) {
                return requestSegments(NewPipe.getDownloader(), url, videoId(extractor),
                        extractor.getServiceId(), getApiUrl(extractor.getServiceId(), settings), 3000);
            }
        } catch (final Exception ignored) {
            // Optional metadata must never prevent playback.
        }
        return CompletableFuture.completedFuture(new SponsorBlockSegment[0]);
    }

    static CompletableFuture<SponsorBlockSegment[]> requestSegments(
            final Downloader downloader, final String url, final String id,
            final int serviceId, final String apiUrl, final long timeoutMillis) {
        // Skip speculative loads under pressure instead of queuing behind expired requests.
        if (!REQUESTS.tryAcquire()) {
            return CompletableFuture.completedFuture(new SponsorBlockSegment[0]);
        }
        final CompletableFuture<SponsorBlockSegment[]> result = new CompletableFuture<>();
        final ScheduledFuture<?> deadline = DEADLINES.schedule(
                () -> result.cancel(false), timeoutMillis, TimeUnit.MILLISECONDS);
        result.whenComplete((segments, error) -> {
            deadline.cancel(false);
            REQUESTS.release();
        });
        try {
            final CancellableCall call = downloader.executeAsync(
                    httpsRequest(Request.newBuilder().get(url), isBiliBili(serviceId)),
                    new Downloader.AsyncCallback() {
                        @Override
                        public void onSuccess(final Response response) {
                            if (result.isDone()) return;
                            try {
                                result.complete(parseSegments(response.responseBody(), id, serviceId, apiUrl));
                            } catch (final Exception error) {
                                onError(error);
                            }
                        }

                        @Override
                        public void onError(final Exception error) {
                            result.complete(new SponsorBlockSegment[0]);
                        }
                    });
            result.whenComplete((segments, error) -> {
                if (result.isCancelled()) call.cancel();
            });
        } catch (final Exception error) {
            result.complete(new SponsorBlockSegment[0]);
        }
        return result;
    }

    public static SponsorBlockSegment[] getSegments(final StreamExtractor extractor,
                                                    final SponsorBlockApiSettings apiSettings)
            throws UnsupportedEncodingException, ParsingException {
        final String url = segmentsUrl(extractor, apiSettings);
        if (url == null) return new SponsorBlockSegment[0];
        try {
            final int serviceId = extractor.getServiceId();
            final String body = executeHttps(Request.newBuilder().get(url), isBiliBili(serviceId))
                    .responseBody();
            return parseSegments(body, videoId(extractor), serviceId, getApiUrl(serviceId, apiSettings));
        } catch (final AntiBotException | IOException | JsonParserException ignored) {
            return new SponsorBlockSegment[0];
        }
    }

    private static String videoId(final StreamExtractor extractor) throws ParsingException {
        return extractor.getId().split("\\?", 2)[0];
    }

    private static String segmentsUrl(final StreamExtractor extractor,
                                      final SponsorBlockApiSettings apiSettings)
            throws UnsupportedEncodingException, ParsingException {
        if (!extractor.getService().getServiceInfo()
                .getMediaCapabilities()
                .contains(StreamingService.ServiceInfo.MediaCapability.SPONSORBLOCK)) {
            return null;
        }

        final int serviceId = extractor.getServiceId();
        final String apiUrl = getApiUrl(serviceId, apiSettings);
        if (apiUrl.isEmpty()) {
            return null;
        }
        final String videoId = videoId(extractor);

        final ArrayList<String> categoryParamList = new ArrayList<>();

        if (apiSettings.includeSponsorCategory) {
            categoryParamList.add(SponsorBlockCategory.SPONSOR.getApiName());
        }
        if (apiSettings.includeIntroCategory) {
            categoryParamList.add(SponsorBlockCategory.INTRO.getApiName());
        }
        if (apiSettings.includeOutroCategory) {
            categoryParamList.add(SponsorBlockCategory.OUTRO.getApiName());
        }
        if (apiSettings.includeInteractionCategory) {
            categoryParamList.add(SponsorBlockCategory.INTERACTION.getApiName());
        }
        if (apiSettings.includeHighlightCategory) {
            categoryParamList.add(SponsorBlockCategory.HIGHLIGHT.getApiName());
        }
        if (apiSettings.includeSelfPromoCategory) {
            categoryParamList.add(SponsorBlockCategory.SELF_PROMO.getApiName());
        }
        if (apiSettings.includeMusicCategory) {
            categoryParamList.add(SponsorBlockCategory.NON_MUSIC.getApiName());
        }
        if (apiSettings.includePreviewCategory) {
            categoryParamList.add(SponsorBlockCategory.PREVIEW.getApiName());
        }

        if (apiSettings.includeFillerCategory) {
            categoryParamList.add(SponsorBlockCategory.FILLER.getApiName());
        }

        if (apiSettings.includeHookCategory
                && extractor.getServiceId() == ServiceList.YouTube.getServiceId()) {
            categoryParamList.add(SponsorBlockCategory.HOOK.getApiName());
        }

        if (categoryParamList.isEmpty()) {
            return null;
        }

        final String categoryParams = Utils.encodeUrlUtf8(
                "[\"" + String.join("\",\"", categoryParamList) + "\"]");

        final String actionParams = Utils.encodeUrlUtf8("[\"skip\",\"poi\"]");

        final String videoIdHash;
        try {
            videoIdHash = Utils.toSha256(videoId);
        } catch (NoSuchAlgorithmException e) {
            return null;
        }

        final boolean biliBili = isBiliBili(serviceId);
        // bsbsb.top (BiliBili SponsorBlock) rejects unknown query parameters,
        // while sponsor.ajay.app requires the userAgent one.
        return apiUrl + "skipSegments/" + videoIdHash.substring(0, 4)
                + "?categories=" + categoryParams
                + "&actionTypes=" + actionParams
                + (biliBili ? "" : "&userAgent=Mozilla/5.0");
    }

    private static SponsorBlockSegment[] parseSegments(final String body, final String videoId,
                                                        final int serviceId, final String apiUrl)
            throws JsonParserException {
        final JsonArray responseArray = JsonParser.array().from(body);
        final ArrayList<SponsorBlockSegment> result = new ArrayList<>();

        for (final Object obj1 : responseArray) {
            final JsonObject jObj1 = (JsonObject) obj1;

            final String responseVideoId = jObj1.getString("videoID");
            if (!videoId.equals(responseVideoId)) {
                continue;
            }

            final JsonArray segmentArray = (JsonArray) jObj1.get("segments");
            if (segmentArray == null) {
                continue;
            }

            for (final Object obj2 : segmentArray) {
                final JsonObject jObj2 = (JsonObject) obj2;

                final JsonArray segmentInfo = (JsonArray) jObj2.get("segment");
                if (segmentInfo == null) {
                    continue;
                }

                final String uuid = jObj2.getString("UUID");
                final double startTime = segmentInfo.getDouble(0) * 1000;
                final double endTime = segmentInfo.getDouble(1) * 1000;
                final String category = jObj2.getString("category");
                final String action = jObj2.getString("actionType");

                final SponsorBlockSegment sponsorBlockSegment =
                        new SponsorBlockSegment(uuid, startTime, endTime,
                                SponsorBlockCategory.fromApiName(category),
                                SponsorBlockAction.fromApiName(action),
                                serviceId, apiUrl);
                result.add(sponsorBlockSegment);
            }
        }

        return result.toArray(new SponsorBlockSegment[0]);
    }

    public static Response submitSponsorBlockSegment(
            final StreamInfo streamInfo,
            final SponsorBlockSegment segment,
            final String apiUrl,
            final String userId)
            throws IOException, AntiBotException {
        if (segment.category == SponsorBlockCategory.PENDING) {
            return null;
        }
        if (segment.category == SponsorBlockCategory.HOOK
                && streamInfo.getServiceId() != ServiceList.YouTube.getServiceId()) {
            throw new IOException("SponsorBlock Hook/Greetings is supported only on YouTube");
        }

        requireServer(apiUrl);
        String videoId = streamInfo.getId();
        videoId = videoId.split("\\?")[0];

        final String actionType = segment.category == SponsorBlockCategory.HIGHLIGHT
                ? "poi"
                : "skip";

        final double startInSeconds = segment.startTime / 1000.0;
        final double endInSeconds = segment.category == SponsorBlockCategory.HIGHLIGHT
                ? startInSeconds
                : segment.endTime / 1000.0;
        final boolean biliBili = isBiliBili(streamInfo.getServiceId());

        final String url = apiUrl + "skipSegments?"
                + "videoID=" + videoId
                + "&startTime=" + startInSeconds
                + "&endTime=" + endInSeconds
                + "&category=" + segment.category.getApiName()
                + "&userID=" + userId
                // bsbsb.top (BiliBili SponsorBlock) rejects unknown query parameters
                + (biliBili ? "" : "&userAgent=PipePipe/1.1.0")
                + "&actionType=" + actionType;
        return executeHttps(Request.newBuilder().post(url, new byte[0]), biliBili);
    }

    public static Response submitSponsorBlockSegmentVote(final SponsorBlockSegment segment,
                                                        final int vote,
                                                        final String userId)
            throws IOException, AntiBotException {
        return submitSponsorBlockSegmentVote(segment.uuid, getVoteApiUrl(segment), vote,
                userId, isBiliBili(segment.serviceId));
    }

    public static Response submitSponsorBlockSegmentVote(final String uuid,
                                                          final String apiUrl,
                                                          final int vote,
                                                          final String userId)
            throws IOException, AntiBotException {
        return submitSponsorBlockSegmentVote(uuid, apiUrl, vote, userId,
                apiUrl.contains("bsbsb.top"));
    }

    private static Response submitSponsorBlockSegmentVote(final String uuid,
                                                         final String apiUrl,
                                                         final int vote,
                                                         final String userId,
                                                         final boolean biliBili)
            throws IOException, AntiBotException {
        requireServer(apiUrl);
        final String url = apiUrl + "voteOnSponsorTime?"
                + "UUID=" + uuid
                + "&userID=" + userId
                + "&type=" + vote;

        return executeHttps(Request.newBuilder().post(url, new byte[0]), biliBili);
    }

    private static void requireServer(final String apiUrl) throws IOException {
        if (apiUrl == null || apiUrl.isEmpty() || apiUrl.startsWith("https://bsbsb.top/")) {
            throw new IOException("No active SponsorBlock server");
        }
    }

    private static Response executeHttps(final Request.Builder request, final boolean biliBili)
            throws IOException, AntiBotException {
        return NewPipe.getDownloader().execute(httpsRequest(request, biliBili));
    }

    private static Request httpsRequest(final Request.Builder request, final boolean biliBili)
            throws IOException {
        final Request built = request
                .headers(biliBili ? BilibiliService.getSponsorBlockHeaders() : null)
                .localization(Localization.DEFAULT)
                .followSslRedirects(false)
                .build();
        final HttpUrl url = HttpUrl.parse(built.url());
        if (url == null || !url.isHttps()) {
            throw new IOException("SponsorBlock requires an HTTPS URL");
        }
        return built;
    }

    public static String getApiUrl(StreamInfo streamInfo) {
        return getApiUrl(streamInfo.getServiceId());
    }

    public static String getApiUrl(int serviceId) {
        final StreamingService service = ServiceList.getById(serviceId);
        return getApiUrl(serviceId, service == null ? null : service.getSponsorBlockApiSettings());
    }

    public static String getDefaultApiUrl(final int serviceId) {
        return isBiliBili(serviceId) ? "" : YOUTUBE_API_URL;
    }

    public static String getVoteApiUrl(final SponsorBlockSegment segment) {
        // A cached segment still belongs to the server that supplied its UUID.
        return segment.sourceApiUrl == null ? getDefaultApiUrl(segment.serviceId)
                : segment.sourceApiUrl;
    }

    private static boolean isBiliBili(final int serviceId) {
        return serviceId == ServiceList.BiliBili.getServiceId();
    }

    private static String getApiUrl(final int serviceId, final SponsorBlockApiSettings settings) {
        if (settings != null) {
            final String override = isBiliBili(serviceId) ? settings.biliBiliApiUrl
                    : serviceId == ServiceList.YouTube.getServiceId() ? settings.youTubeApiUrl : null;
            final String normalized = normalizeApiUrl(override);
            if (normalized != null && !normalized.startsWith("https://bsbsb.top/")) {
                return normalized;
            }
        }
        return getDefaultApiUrl(serviceId);
    }

    /** Accept a server root or an explicit API base path. A blank value uses the default. */
    public static String normalizeApiUrl(final String value) {
        final HttpUrl url = value == null ? null : HttpUrl.parse(value.trim());
        if (url == null || !url.isHttps() || !url.username().isEmpty()
                || !url.password().isEmpty() || url.query() != null || url.fragment() != null) {
            return null;
        }
        if ("/".equals(url.encodedPath())) {
            return url.newBuilder().encodedPath("/api/").build().toString();
        }
        return url.encodedPath().endsWith("/") ? url.toString() : url + "/";
    }
}
