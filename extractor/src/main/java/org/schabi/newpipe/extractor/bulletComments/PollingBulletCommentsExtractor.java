package org.schabi.newpipe.extractor.bulletComments;

import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** A cached extractor should own a poll only while a player consumes it. */
public abstract class PollingBulletCommentsExtractor<K> extends BulletCommentsExtractor {
    // Keep enough IDs to cover several overlapping pages, independently of the UI's 300 rows.
    private static final int MAX_RECENT_IDS = 4096;
    private static final int MAX_PENDING = 300;
    private static final ScheduledThreadPoolExecutor POLLS = new ScheduledThreadPoolExecutor(2, task -> {
        final Thread thread = new Thread(task, "LiveChatPoll");
        thread.setDaemon(true);
        return thread;
    });
    static {
        POLLS.setRemoveOnCancelPolicy(true);
    }

    private final Set<K> recent = new LinkedHashSet<>();
    private ArrayDeque<BulletCommentsInfoItemExtractor> pending = new ArrayDeque<>();
    private final int periodSeconds;
    private ScheduledFuture<?> future;
    private boolean stopped;
    private boolean fetching;
    private long generation;

    protected PollingBulletCommentsExtractor(final StreamingService service,
                                            final ListLinkHandler handler,
                                            final int periodSeconds) {
        super(service, handler);
        this.periodSeconds = periodSeconds;
    }

    @Override
    public synchronized void reconnect() {
        if (future != null || isDisabled() || !isLive()) return;
        stopped = false;
        future = POLLS.scheduleWithFixedDelay(this::poll, 1, periodSeconds, TimeUnit.SECONDS);
    }

    @Override
    public synchronized void disconnect() {
        stopped = true;
        generation++;
        if (future != null) {
            future.cancel(true);
            future = null;
        }
    }

    private void poll() {
        final long request;
        synchronized (this) {
            // A cancelled HTTP request may still be unwinding after a quick pause/resume.
            if (stopped || fetching) return;
            fetching = true;
            request = generation;
        }
        try {
            fetchMessages(request);
        } catch (IOException | ExtractionException | RuntimeException ignored) {
            // A failed request or malformed response must not terminate periodic polling.
        } finally {
            synchronized (this) {
                fetching = false;
            }
        }
    }

    protected abstract void fetchMessages(long request) throws IOException, ExtractionException;

    protected final synchronized boolean isCurrent(final long request) {
        return !stopped && generation == request;
    }

    protected final synchronized void offer(final long request, final K id,
                                            final BulletCommentsInfoItemExtractor item) {
        if (!isCurrent(request) || !recent.add(id)) return;
        if (recent.size() > MAX_RECENT_IDS) recent.remove(recent.iterator().next());
        if (pending.size() == MAX_PENDING) pending.removeFirst();
        pending.addLast(item);
    }

    @Override
    public synchronized void clearMappingState() {
        generation++;
        recent.clear();
        pending.clear();
    }

    @Override
    public List<BulletCommentsInfoItem> getLiveMessages() {
        final ArrayDeque<BulletCommentsInfoItemExtractor> batch;
        synchronized (this) {
            if (!stopped && future == null) reconnect();
            if (pending.isEmpty()) return Collections.emptyList();
            batch = pending;
            pending = new ArrayDeque<>();
        }
        final BulletCommentsInfoItemsCollector collector =
                new BulletCommentsInfoItemsCollector(getServiceId());
        for (final BulletCommentsInfoItemExtractor item : batch) collector.commit(item);
        return collector.getItems();
    }
}
