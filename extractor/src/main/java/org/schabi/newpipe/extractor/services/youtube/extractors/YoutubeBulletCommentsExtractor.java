package org.schabi.newpipe.extractor.services.youtube.extractors;

import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getJsonPostResponse;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.prepareDesktopJsonBuilder;
import static org.schabi.newpipe.extractor.utils.Utils.UTF_8;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonWriter;

import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.bulletComments.PollingBulletCommentsExtractor;
import org.schabi.newpipe.extractor.bulletComments.BulletCommentsInfoItem;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.services.youtube.WatchDataCache;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.io.IOException;
import java.util.regex.Pattern;

import javax.annotation.Nonnull;

public class YoutubeBulletCommentsExtractor extends PollingBulletCommentsExtractor<String> {
    private final boolean shouldBeLive;
    private String lastContinuation;
    private boolean disabled = false;
    private long currentPlayPosition = 0;
    private long lastPlayPosition = 0;
    private final boolean isLiveStream;
    private final long startTime;
    private static final String[] CONTINUATIONS = {"timedContinuationData", "invalidationContinuationData"};

    public YoutubeBulletCommentsExtractor(StreamingService service, ListLinkHandler uiHandler, WatchDataCache watchDataCache) throws ExtractionException {
        super(service, uiHandler, 1);
        if(watchDataCache.currentUrl.equals(uiHandler.getUrl())){
            isLiveStream = watchDataCache.streamType.equals(StreamType.LIVE_STREAM);
            startTime = watchDataCache.startAt;
            shouldBeLive = watchDataCache.shouldBeLive;
        } else if (watchDataCache.lastCurrentUrl.equals(uiHandler.getUrl())){
            isLiveStream = watchDataCache.lastStreamType.equals(StreamType.LIVE_STREAM);
            startTime = watchDataCache.lastStartAt;
            shouldBeLive = watchDataCache.lastShouldBeLive;
        } else {
            throw new ExtractionException("WatchDataCache of current url is not initialized");
        }
    }

    @Override
    public void onFetchPage(@Nonnull Downloader downloader) throws IOException, ExtractionException {
        if (!shouldBeLive && !isLiveStream) {
            // never live, no chat
            disabled = true;
            return;
        }
        String response = downloader.get(getUrl()).responseBody();
        if(response.contains("Live chat replay is not available") || response.contains("is disabled")) {
            disabled = true;
            return ;
        }
        try {
            lastContinuation = JsonParser.object().from(response.split(Pattern.quote("var ytInitialData = "))[1]
                            .split(Pattern.quote(";</script>"))[0]).getObject("contents")
                    .getObject("twoColumnWatchNextResults").getObject("conversationBar")
                    .getObject("liveChatRenderer").getArray("continuations").getObject(0)
                    .getObject("reloadContinuationData").getString("continuation");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    protected void fetchMessages(final long request) throws IOException, ExtractionException {
        final String continuation;
        final long position;
        synchronized (this) {
            if (lastPlayPosition == currentPlayPosition || lastContinuation == null) return;
            continuation = lastContinuation;
            position = currentPlayPosition;
        }

        final byte[] json = JsonWriter.string(prepareDesktopJsonBuilder(Localization.DEFAULT,
                        ContentCountry.DEFAULT)
                        .value("continuation", continuation)
                        .object("currentPlayerState")
                        .value("playerOffsetMs", String.valueOf(position))
                        .end()
                        .done())
                .getBytes(UTF_8);
        final JsonObject result = getJsonPostResponse("live_chat/" +
                (isLiveStream ? "get_live_chat" : "get_live_chat_replay"), json, Localization.DEFAULT);
        final JsonObject chat = result.getObject("continuationContents").getObject("liveChatContinuation");
        final JsonArray continuations = chat.getArray("continuations");
        final JsonObject parent = continuations.getObject(!isLiveStream && continuations.size() == 2 ? 1 : 0);
        final String next = nextContinuation(parent);
        synchronized (this) {
            if (!isCurrent(request)) return;
            lastContinuation = next;
            lastPlayPosition = position;
        }
        final JsonArray actions = chat.getArray("actions");
        for (int i = 0; i < actions.size() && isCurrent(request); i++) {
            final JsonObject action = actions.getObject(i);
            final JsonObject replay = action.getObject("replayChatItemAction");
            final JsonObject item = (isLiveStream ? action : replay.getArray("actions").getObject(0))
                    .getObject("addChatItemAction").getObject("item");
            final boolean paid = item.has("liveChatPaidMessageRenderer");
            if (!paid && !item.has("liveChatTextMessageRenderer")) continue;
            final JsonObject renderer = item.getObject(paid
                    ? "liveChatPaidMessageRenderer" : "liveChatTextMessageRenderer");
            final long offset = isLiveStream ? -1 : Long.parseLong(replay.getString("videoOffsetTimeMsec"));
            offer(request, renderer.getString("id"), paid
                    ? new YoutubeSuperChatInfoItemExtractor(renderer, startTime, offset)
                    : new YoutubeBulletCommentsInfoItemExtractor(renderer, startTime, offset));
        }
    }

    private String nextContinuation(final JsonObject parent) throws ParsingException {
        if (isLiveStream) {
            for (final String key : CONTINUATIONS) {
                final String next = parent.getObject(key).getString("continuation");
                if (next != null) return next;
            }
        } else {
            final String next = parent.getObject("playerSeekContinuationData").getString("continuation");
            if (next != null) return next;
        }
        throw new ParsingException("Failed to get continuation data");
    }

    @Nonnull
    @Override
    public InfoItemsPage<BulletCommentsInfoItem> getInitialPage() {
        return InfoItemsPage.emptyPage();
    }

    @Override
    public boolean isLive() {
        return true;
    }

    @Override
    public boolean isDisabled() {
        return disabled;
    }

    @Override
    public synchronized void setCurrentPlayPosition(long currentPlayPosition) {
        if(!this.isLiveStream && currentPlayPosition == 49) {  // 49 is -1 + 50, invalid and shouldn't set position or it will causing duplicate messages
            return;
        }
        if(this.currentPlayPosition > currentPlayPosition){
            clearMappingState();
        }
        this.currentPlayPosition = currentPlayPosition;
    }

    @Override
    public synchronized void clearMappingState() {
        super.clearMappingState();
        lastPlayPosition = Long.MIN_VALUE;
    }
}
