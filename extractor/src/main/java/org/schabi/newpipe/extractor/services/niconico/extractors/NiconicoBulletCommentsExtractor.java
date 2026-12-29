package org.schabi.newpipe.extractor.services.niconico.extractors;

import com.grack.nanojson.JsonObject;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.bulletComments.PollingBulletCommentsExtractor;
import org.schabi.newpipe.extractor.bulletComments.BulletCommentsInfoItem;
import org.schabi.newpipe.extractor.bulletComments.BulletCommentsInfoItemsCollector;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.exceptions.AntiBotException;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;

import javax.annotation.Nonnull;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class NiconicoBulletCommentsExtractor extends PollingBulletCommentsExtractor<Integer> {

    private JsonObject watch;
    @Nonnull
    private final NiconicoWatchDataCache watchDataCache;
    @Nonnull
    private final NiconicoCommentsCache commentsCache;
    private boolean isLive = true;
    private static final Pattern SEGMENT_URL = Pattern.compile("https://[a-zA-Z0-9./_-]+");
    private String threadServer;
    private long startAt;

    public NiconicoBulletCommentsExtractor(
            final StreamingService service,
            final ListLinkHandler uiHandler,
            @Nonnull final NiconicoWatchDataCache watchDataCache,
            @Nonnull final NiconicoCommentsCache commentsCache) {
        super(service, uiHandler, 10);
        this.watchDataCache = watchDataCache;
        this.commentsCache = commentsCache;
    }

    @Override
    public void onFetchPage(@Nonnull final Downloader downloader)
            throws IOException, ExtractionException {
        threadServer = watchDataCache.getThreadServer();
        isLive = threadServer != null;
        if (!isLive) {
            watch = watchDataCache.refreshAndGetWatchData(downloader, getId());
        }
        startAt = watchDataCache.getStartAt();
    }

    @Override
    protected void fetchMessages(final long request) throws IOException, AntiBotException {
        final byte[] response = getDownloader().get(threadServer + "?at="
                + (System.currentTimeMillis() / 1000)).rawResponseBody();
        final Matcher matcher = SEGMENT_URL.matcher(new String(response, StandardCharsets.UTF_8));
        // An open segment can grow between polls. Deduplicate URLs per response and fetch
        // serially on the poll worker so a URL can never have two requests in flight.
        final Set<String> urls = new HashSet<>();
        while (isCurrent(request) && matcher.find()) {
            final String url = matcher.group();
            if (!url.contains("/segment/") || !urls.add(url)) continue;
            try {
                final byte[] segment = getDownloader().get(url).rawResponseBody();
                for (final byte[] item : decodeString(segment)) {
                    if (!isCurrent(request)) return;
                    final int id = decodeVarInt(item, (byte) 0x40);
                    if (id != -1) {
                        offer(request, id, new NiconicoBulletCommentsNewInfoItemExtractor(item, startAt));
                    }
                }
            } catch (IOException | AntiBotException ignored) {
                // An unavailable segment does not invalidate the remaining URLs.
            }
        }
    }

    @Nonnull
    @Override
    public InfoItemsPage<BulletCommentsInfoItem> getInitialPage()
            throws IOException, ExtractionException {
        final BulletCommentsInfoItemsCollector collector =
                new BulletCommentsInfoItemsCollector(getServiceId());
        if (isLive || getId().contains("live.nicovideo.jp")) {
            return new InfoItemsPage<>(collector, null);
        }
        for (final JsonObject comment : commentsCache
                .getComments(watch, getDownloader(), getId())) {
            collector.commit(new NiconicoBulletCommentsInfoItemExtractor(comment, getUrl(), startAt, false));
        }
        return new InfoItemsPage<>(collector, null);
    }

    @Override
    public boolean isLive() {
        return isLive;
    }

    /*
    Byte helpers
     */

    public static int decodeVarInt(byte[] data, byte startByte) {
        int start = -1;
        for (int i = 0; i < data.length; i++) {
            if (data[i] == startByte) {
                start = i + 1;
                break;
            }
        }
        if(start == -1) {
            return -1;
        }
        int position = start;

        while (position < data.length) {
            int value = data[position] & 0xFF;
            if ((value & 0x80) == 0) {
                break;
            }
            position++;
        }

        if (position == data.length || position - start >= 5) return -1;
        int result = 0;
        for (int i = 0; i < position + 1 - start; i++) {
            result |= (data[start + i] & 0x7f) << (i * 7);
        }

        return result;
    }


    public static List<byte[]> splitByByte(byte[] array, byte delimiter) {
        List<byte[]> byteArrays = new ArrayList<>();
        int start = 0;

        for (int i = 0; i < array.length; i++) {
            if (array[i] == delimiter) {
                byte[] part = Arrays.copyOfRange(array, start, i);
                byteArrays.add(part);
                start = i + 1;
            }
        }

        if (start < array.length) {
            byte[] part = Arrays.copyOfRange(array, start, array.length);
            byteArrays.add(part);
        }

        return byteArrays;
    }

    public static boolean contains(byte[] array, byte[] sequence) {
        if (sequence.length == 0) {
            return true;
        }
        if (sequence.length > array.length) {
            return false;
        }
        for (int i = 0; i <= array.length - sequence.length; i++) {
            boolean found = true;
            for (int j = 0; j < sequence.length; j++) {
                if (array[i + j] != sequence[j]) {
                    found = false;
                    break;
                }
            }
            if (found) {
                return true;
            }
        }
        return false;
    }


    public static ArrayList<byte[]> decodeString(byte[] decodedBytes) { //type 0: meta, 1: segment
        ArrayList<byte[]> result = new ArrayList<>();

        try {

            // Split the decoded string into lines
            List<byte[]> lines = splitByByte(decodedBytes, (byte) 0x0A);

            for (byte[] line : lines) {
                if (contains(line, new byte[]{(byte) 0x61, (byte) 0x3A})) {
                    result.add(line);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return result;
    }
}
