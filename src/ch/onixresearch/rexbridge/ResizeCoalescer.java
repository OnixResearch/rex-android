package ch.onixresearch.rexbridge;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Pure-Java, thread-safe, latest-wins terminal resize coalescer.
 *
 * Eliminates out-of-order resize races and RPC storms during IME slide animations,
 * split-divider drags, fold/unfold transitions, and pinch-to-zoom gestures by:
 * - Assigning every accepted resize a monotonic sequence number and storing only the
 *   latest slot in an {@link AtomicReference} (stale threads can never overwrite newer sizes).
 * - Filtering out transient/insane geometries outside [20..500] x [6..200].
 * - Deduplicating against {@code lastSent} (with {@link #invalidateLastSent()} on
 *   ownership reclaim, reconnect, or remote resize events).
 * - Supporting {@link #freeze()} / {@link #unfreezeAndFlush()} to suppress remote RPCs
 *   during animations/drags and fire one atomic final RPC immediately on completion.
 * - Dispatching strictly sequentially on a single daemon executor thread.
 */
public final class ResizeCoalescer {
    public static final int MIN_COLS = 20;
    public static final int MAX_COLS = 500;
    public static final int MIN_ROWS = 6;
    public static final int MAX_ROWS = 200;
    public static final long DEFAULT_DEBOUNCE_MS = 80L;
    public static final float MIN_FIT_FONT_SP = 7.5f;

    private static final AtomicInteger THREAD_COUNTER = new AtomicInteger(0);

    @FunctionalInterface
    public interface Dispatcher {
        /**
         * Synchronously dispatches a single resize on the coalescer's serialized worker thread.
         *
         * @return {@code true} if the remote resize was sent/accepted (updates {@code lastSent});
         *         {@code false} if skipped or failed (preserves ability to retry the same size).
         */
        boolean dispatch(int cols, int rows, int cellW, int cellH);
    }

    public static final class PendingResize {
        public final long seq;
        public final int cols;
        public final int rows;
        public final int cellW;
        public final int cellH;
        public final boolean immediate;
        public final boolean dispatched;

        PendingResize(long seq, int cols, int rows, int cellW, int cellH,
                      boolean immediate, boolean dispatched) {
            this.seq = seq;
            this.cols = cols;
            this.rows = rows;
            this.cellW = cellW;
            this.cellH = cellH;
            this.immediate = immediate;
            this.dispatched = dispatched;
        }

        PendingResize asDispatched() {
            return new PendingResize(seq, cols, rows, cellW, cellH, immediate, true);
        }

        boolean sameGeometry(PendingResize other) {
            return other != null
                    && cols == other.cols
                    && rows == other.rows
                    && cellW == other.cellW
                    && cellH == other.cellH;
        }
    }

    private final long debounceMs;
    private final Dispatcher dispatcher;
    private final ScheduledExecutorService executor;

    private final AtomicLong seqGen = new AtomicLong(0L);
    private final AtomicLong invalidationEpoch = new AtomicLong(0L);
    private final AtomicReference<PendingResize> pending = new AtomicReference<>(null);
    private final AtomicBoolean frozen = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private final AtomicLong submittedCount = new AtomicLong(0L);
    private final AtomicLong dispatchedCount = new AtomicLong(0L);
    private final AtomicLong rejectedCount = new AtomicLong(0L);
    private final AtomicInteger inFlight = new AtomicInteger(0);

    private final Object scheduleLock = new Object();
    private final Object idleLock = new Object();
    private ScheduledFuture<?> pendingFuture;
    private volatile PendingResize lastSent;

    public ResizeCoalescer(Dispatcher dispatcher) {
        this(DEFAULT_DEBOUNCE_MS, dispatcher);
    }

    public ResizeCoalescer(long debounceMs, Dispatcher dispatcher) {
        if (dispatcher == null) {
            throw new IllegalArgumentException("dispatcher must not be null");
        }
        this.debounceMs = Math.max(0L, debounceMs);
        this.dispatcher = dispatcher;
        final int workerId = THREAD_COUNTER.incrementAndGet();
        this.executor = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "RexResizeCoalescer-" + workerId);
                t.setDaemon(true);
                return t;
            }
        });
    }

    public static boolean isSaneGeometry(int cols, int rows) {
        return cols >= MIN_COLS && cols <= MAX_COLS && rows >= MIN_ROWS && rows <= MAX_ROWS;
    }

    /**
     * Pure helper for cover-screen "Fit N Cols" auto-font scaling.
     *
     * When {@code fitMinCols > 0} and the view width at {@code normalFontSizeSp} fits fewer than
     * {@code fitMinCols} columns, returns the largest readable font size ({@code >= 7.5sp}) that
     * fits {@code >= fitMinCols} columns cleanly. When wide enough (e.g. unfolded inner display)
     * or when {@code fitMinCols <= 0}, restores {@code normalFontSizeSp}.
     */
    public static float computeFitFontSizeSp(
            int usableWidthPx,
            float normalFontSizeSp,
            float measuredCellWidthAtNormalPx,
            int fitMinCols) {
        if (fitMinCols <= 0 || usableWidthPx <= 0
                || normalFontSizeSp <= 0f || measuredCellWidthAtNormalPx <= 0f) {
            return normalFontSizeSp;
        }
        int colsAtNormal = (int) Math.floor((double) usableWidthPx / (double) measuredCellWidthAtNormalPx);
        if (colsAtNormal >= fitMinCols) {
            return normalFontSizeSp;
        }
        float idealSp = normalFontSizeSp
                * ((float) usableWidthPx / ((float) fitMinCols * measuredCellWidthAtNormalPx));
        float stepped = (float) Math.floor(idealSp * 10.0) / 10.0f;
        float floorSp = Math.min(MIN_FIT_FONT_SP, normalFontSizeSp);
        return Math.max(floorSp, Math.min(normalFontSizeSp, stepped));
    }

    public boolean submit(int cols, int rows, int cellW, int cellH) {
        return submit(cols, rows, cellW, cellH, false);
    }

    public boolean submitImmediate(int cols, int rows, int cellW, int cellH) {
        return submit(cols, rows, cellW, cellH, true);
    }

    public boolean submit(int cols, int rows, int cellW, int cellH, boolean immediate) {
        if (closed.get()) {
            return false;
        }
        if (!isSaneGeometry(cols, rows)) {
            rejectedCount.incrementAndGet();
            return false;
        }
        int normCellW = (cellW > 0 && cellH > 0) ? cellW : 0;
        int normCellH = (cellW > 0 && cellH > 0) ? cellH : 0;

        long seq = seqGen.incrementAndGet();
        PendingResize candidate = new PendingResize(
                seq, cols, rows, normCellW, normCellH, immediate, false);

        while (true) {
            PendingResize cur = pending.get();
            if (cur != null && cur.seq >= seq) {
                // Newer submission already won the single pending slot.
                return false;
            }
            if (pending.compareAndSet(cur, candidate)) {
                break;
            }
        }
        submittedCount.incrementAndGet();

        if (!frozen.get()) {
            scheduleDrain(immediate ? 0L : debounceMs);
        }
        return true;
    }

    public void freeze() {
        if (closed.get()) return;
        frozen.set(true);
        synchronized (scheduleLock) {
            if (pendingFuture != null) {
                pendingFuture.cancel(false);
                pendingFuture = null;
            }
        }
    }

    public void unfreezeAndFlush() {
        if (closed.get()) return;
        frozen.set(false);
        PendingResize cur = pending.get();
        if (cur != null && !cur.dispatched) {
            scheduleDrain(0L);
        } else {
            notifyIdle();
        }
    }

    public void setFrozen(boolean freeze) {
        if (freeze) {
            freeze();
        } else {
            unfreezeAndFlush();
        }
    }

    public boolean isFrozen() {
        return frozen.get();
    }

    public void flushNow() {
        if (closed.get() || frozen.get()) return;
        PendingResize cur = pending.get();
        if (cur != null && !cur.dispatched) {
            scheduleDrain(0L);
        }
    }

    public void invalidateLastSent() {
        invalidationEpoch.incrementAndGet();
        lastSent = null;
    }

    public PendingResize getLastSent() {
        return lastSent;
    }

    public PendingResize getLatestSubmitted() {
        return pending.get();
    }

    public long getSubmittedCount() {
        return submittedCount.get();
    }

    public long getDispatchedCount() {
        return dispatchedCount.get();
    }

    public long getRejectedCount() {
        return rejectedCount.get();
    }

    public boolean isClosed() {
        return closed.get();
    }

    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        synchronized (scheduleLock) {
            if (pendingFuture != null) {
                pendingFuture.cancel(false);
                pendingFuture = null;
            }
        }
        executor.shutdownNow();
        notifyIdle();
    }

    /**
     * Waits until no pending resize awaits dispatch and no dispatch is in flight.
     * Returns immediately when frozen if no dispatch is currently executing.
     */
    public boolean awaitIdle(long timeoutMs) throws InterruptedException {
        long deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Math.max(0L, timeoutMs));
        synchronized (idleLock) {
            while (!isIdleNow()) {
                long remainingNs = deadlineNs - System.nanoTime();
                if (remainingNs <= 0L) {
                    return isIdleNow();
                }
                long waitMs = remainingNs / 1_000_000L;
                int waitNs = (int) (remainingNs % 1_000_000L);
                idleLock.wait(waitMs, waitNs);
            }
            return true;
        }
    }

    private boolean isIdleNow() {
        if (inFlight.get() > 0) return false;
        if (closed.get() || frozen.get()) return true;
        PendingResize cur = pending.get();
        return cur == null || cur.dispatched;
    }

    private void notifyIdle() {
        synchronized (idleLock) {
            idleLock.notifyAll();
        }
    }

    private void scheduleDrain(long delayMs) {
        synchronized (scheduleLock) {
            if (closed.get() || frozen.get()) return;
            PendingResize latest = pending.get();
            long effectiveDelay = (latest != null && latest.immediate) ? 0L : Math.max(0L, delayMs);
            if (pendingFuture != null) {
                pendingFuture.cancel(false);
                pendingFuture = null;
            }
            try {
                pendingFuture = executor.schedule(drainTask, effectiveDelay, TimeUnit.MILLISECONDS);
            } catch (Exception ignored) {
                // Executor shut down concurrently during close()
            }
        }
    }

    private final Runnable drainTask = new Runnable() {
        @Override
        public void run() {
            inFlight.incrementAndGet();
            try {
                if (closed.get() || frozen.get()) {
                    return;
                }

                PendingResize claimed;
                while (true) {
                    PendingResize cur = pending.get();
                    if (cur == null || cur.dispatched) {
                        return;
                    }
                    if (pending.compareAndSet(cur, cur.asDispatched())) {
                        claimed = cur;
                        break;
                    }
                }

                PendingResize prev = lastSent;
                if (prev != null && prev.sameGeometry(claimed)) {
                    return;
                }

                long epochBefore = invalidationEpoch.get();
                boolean ok = false;
                try {
                    ok = dispatcher.dispatch(claimed.cols, claimed.rows, claimed.cellW, claimed.cellH);
                } catch (Throwable ignored) {
                    ok = false;
                }
                if (ok) {
                    dispatchedCount.incrementAndGet();
                    if (invalidationEpoch.get() == epochBefore) {
                        lastSent = claimed;
                    }
                }
            } finally {
                inFlight.decrementAndGet();
                notifyIdle();
            }
        }
    };
}
