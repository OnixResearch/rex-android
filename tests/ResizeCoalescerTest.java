import ch.onixresearch.rexbridge.ResizeCoalescer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Pure-Java unit tests for ResizeCoalescer (burst coalescing, monotonic latest-wins
 * ordering under concurrency, IME/split freeze-unfreeze, deduplication + invalidation,
 * geometry sanity filtering, and cover-screen Fit-80-Cols font scaling math).
 */
public final class ResizeCoalescerTest {

    private int passed = 0;
    private int failed = 0;

    public static void main(String[] args) {
        ResizeCoalescerTest suite = new ResizeCoalescerTest();
        suite.runAll();
        System.out.println("{\"suite\":\"resize-coalescer\",\"passed\":" + suite.passed
                + ",\"failed\":" + suite.failed + "}");
        if (suite.failed > 0) {
            System.exit(1);
        }
    }

    @FunctionalInterface
    private interface TestCase {
        void run() throws Exception;
    }

    private void runTest(String name, TestCase body) {
        try {
            body.run();
            passed++;
            System.out.println("PASS " + name);
        } catch (Throwable t) {
            failed++;
            String msg = t.getMessage();
            if (msg == null || msg.isEmpty()) {
                msg = t.getClass().getName();
            }
            System.out.println("FAIL " + name + ": " + msg.replace('\n', ' '));
        }
    }

    private void runAll() {
        runTest("resize.burst_coalescing_50_in_100ms", this::testBurstCoalescing);
        runTest("resize.concurrent_strict_monotonic_latest_wins", this::testConcurrentOrdering);
        runTest("resize.freeze_suppresses_and_unfreeze_flushes_one", this::testFreezeUnfreeze);
        runTest("resize.dedupe_and_invalidate_last_sent", this::testDedupeAndInvalidate);
        runTest("resize.sanity_filter_bounds", this::testSanityFilter);
        runTest("resize.fit_min_cols_font_scaling_math", this::testFitMinColsFontMath);
    }

    private void testBurstCoalescing() throws Exception {
        final List<String> dispatched = Collections.synchronizedList(new ArrayList<String>());
        ResizeCoalescer coalescer = new ResizeCoalescer(80L, (cols, rows, cellW, cellH) -> {
            dispatched.add(cols + "x" + rows);
            return true;
        });
        try {
            for (int i = 0; i < 50; i++) {
                int cols = 40 + i;
                int rows = 20 + (i % 10);
                coalescer.submit(cols, rows, 18, 38);
                Thread.sleep(2L);
            }
            assertTrue("coalescer must reach idle", coalescer.awaitIdle(2000L));
            int count = dispatched.size();
            assertTrue("50 rapid resizes in 100ms must collapse to <= 2 dispatches (got " + count + ")",
                    count >= 1 && count <= 2);
            assertEquals("final dispatched geometry must match exact final submission",
                    "89x29", dispatched.get(count - 1));
        } finally {
            coalescer.close();
        }
    }

    private void testConcurrentOrdering() throws Exception {
        final AtomicInteger activeWorkers = new AtomicInteger(0);
        final AtomicInteger maxConcurrency = new AtomicInteger(0);
        final List<Integer> dispatchedCols = Collections.synchronizedList(new ArrayList<Integer>());

        ResizeCoalescer coalescer = new ResizeCoalescer(10L, (cols, rows, cellW, cellH) -> {
            int cur = activeWorkers.incrementAndGet();
            maxConcurrency.accumulateAndGet(cur, Math::max);
            try {
                Thread.sleep(8L);
                dispatchedCols.add(cols);
                return true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            } finally {
                activeWorkers.decrementAndGet();
            }
        });

        try {
            // Part A: Strict serialized execution + monotonic ordering on a single-producer ramp
            // while dispatcher is slow (8ms per RPC)
            for (int c = 30; c <= 120; c++) {
                coalescer.submitImmediate(c, 32, 16, 32);
            }
            assertTrue("ramp must reach idle", coalescer.awaitIdle(3000L));
            assertEquals("single serialized worker must never overlap dispatches",
                    1, maxConcurrency.get());
            assertTrue("at least one dispatch must have occurred", !dispatchedCols.isEmpty());
            for (int i = 1; i < dispatchedCols.size(); i++) {
                assertTrue("older cols must never arrive after newer cols: " + dispatchedCols,
                        dispatchedCols.get(i) > dispatchedCols.get(i - 1));
            }
            assertEquals("final cols after monotonic ramp must be 120",
                    Integer.valueOf(120), dispatchedCols.get(dispatchedCols.size() - 1));

            // Part B: Heavy multi-thread contention followed by a deterministic final sentinel
            int threadCount = 8;
            CountDownLatch startGate = new CountDownLatch(1);
            CountDownLatch doneGate = new CountDownLatch(threadCount);
            AtomicReference<Throwable> workerErr = new AtomicReference<>(null);

            for (int t = 0; t < threadCount; t++) {
                final int tid = t;
                Thread worker = new Thread(() -> {
                    try {
                        startGate.await(2L, TimeUnit.SECONDS);
                        for (int k = 0; k < 40; k++) {
                            coalescer.submit(40 + tid * 5 + (k % 10), 24 + (k % 8), 16, 32);
                        }
                    } catch (Throwable err) {
                        workerErr.compareAndSet(null, err);
                    } finally {
                        doneGate.countDown();
                    }
                });
                worker.start();
            }

            startGate.countDown();
            assertTrue("concurrent producers must finish", doneGate.await(5L, TimeUnit.SECONDS));
            assertTrue("no producer exception: " + workerErr.get(), workerErr.get() == null);

            // Final sentinel submitted after all concurrent producers finish MUST win
            coalescer.submitImmediate(142, 48, 16, 32);
            assertTrue("post-contention sentinel must reach idle", coalescer.awaitIdle(3000L));
            assertEquals("max concurrency must remain 1 under multi-thread load",
                    1, maxConcurrency.get());
            assertEquals("final dispatched cols must equal final sentinel",
                    Integer.valueOf(142), dispatchedCols.get(dispatchedCols.size() - 1));
            ResizeCoalescer.PendingResize last = coalescer.getLastSent();
            assertTrue("lastSent must be non-null", last != null);
            assertEquals("lastSent cols", 142, last.cols);
            assertEquals("lastSent rows", 48, last.rows);
        } finally {
            coalescer.close();
        }
    }

    private void testFreezeUnfreeze() throws Exception {
        final List<String> dispatched = Collections.synchronizedList(new ArrayList<String>());
        ResizeCoalescer coalescer = new ResizeCoalescer(20L, (cols, rows, cellW, cellH) -> {
            dispatched.add(cols + "x" + rows);
            return true;
        });
        try {
            coalescer.freeze();
            assertTrue("coalescer must report frozen", coalescer.isFrozen());

            for (int i = 0; i < 20; i++) {
                coalescer.submit(50 + i, 15 + i, 18, 36);
            }
            Thread.sleep(120L);
            assertEquals("0 RPCs must dispatch while frozen", 0, dispatched.size());

            coalescer.unfreezeAndFlush();
            assertTrue("coalescer must report unfrozen", !coalescer.isFrozen());
            assertTrue("unfreezeAndFlush must reach idle", coalescer.awaitIdle(2000L));
            assertEquals("unfreezeAndFlush must dispatch exactly 1 RPC", 1, dispatched.size());
            assertEquals("unfreezeAndFlush must dispatch the exact final geometry",
                    "69x34", dispatched.get(0));
        } finally {
            coalescer.close();
        }
    }

    private void testDedupeAndInvalidate() throws Exception {
        final AtomicInteger dispatchCount = new AtomicInteger(0);
        ResizeCoalescer coalescer = new ResizeCoalescer(15L, (cols, rows, cellW, cellH) -> {
            dispatchCount.incrementAndGet();
            return true;
        });
        try {
            coalescer.submitImmediate(80, 24, 18, 38);
            assertTrue("initial submit must settle", coalescer.awaitIdle(2000L));
            assertEquals("initial submit must dispatch 1 RPC", 1, dispatchCount.get());

            coalescer.submitImmediate(80, 24, 18, 38);
            assertTrue("duplicate submit must settle", coalescer.awaitIdle(2000L));
            assertEquals("duplicate (cols, rows) must dispatch 0 additional RPCs",
                    1, dispatchCount.get());

            coalescer.invalidateLastSent();
            coalescer.submitImmediate(80, 24, 18, 38);
            assertTrue("post-invalidate submit must settle", coalescer.awaitIdle(2000L));
            assertEquals("after invalidateLastSent(), same (cols, rows) must dispatch 1 RPC",
                    2, dispatchCount.get());
        } finally {
            coalescer.close();
        }
    }

    private void testSanityFilter() throws Exception {
        final AtomicInteger dispatchCount = new AtomicInteger(0);
        ResizeCoalescer coalescer = new ResizeCoalescer(10L, (cols, rows, cellW, cellH) -> {
            dispatchCount.incrementAndGet();
            return true;
        });
        try {
            assertTrue("0x0 rejected", !coalescer.submitImmediate(0, 0, 18, 38));
            assertTrue("cols=19 rejected", !coalescer.submitImmediate(19, 24, 18, 38));
            assertTrue("rows=5 rejected", !coalescer.submitImmediate(80, 5, 18, 38));
            assertTrue("cols=501 rejected", !coalescer.submitImmediate(501, 24, 18, 38));
            assertTrue("rows=201 rejected", !coalescer.submitImmediate(80, 201, 18, 38));
            assertTrue("negative rejected", !coalescer.submitImmediate(-10, -4, 18, 38));
            assertEquals("rejected count", 6L, coalescer.getRejectedCount());
            assertTrue("idle after rejections", coalescer.awaitIdle(1000L));
            assertEquals("insane sizes must dispatch 0 RPCs", 0, dispatchCount.get());

            assertTrue("min boundary 20x6 accepted", coalescer.submitImmediate(20, 6, 18, 38));
            assertTrue("min boundary idle", coalescer.awaitIdle(2000L));
            assertEquals("min boundary dispatched", 1, dispatchCount.get());

            assertTrue("max boundary 500x200 accepted", coalescer.submitImmediate(500, 200, 18, 38));
            assertTrue("max boundary idle", coalescer.awaitIdle(2000L));
            assertEquals("max boundary dispatched", 2, dispatchCount.get());
        } finally {
            coalescer.close();
        }
    }

    private void testFitMinColsFontMath() {
        // 1. Disabled (fitMinCols == 0) preserves normalFontSizeSp on narrow cover screen
        float manualSp = ResizeCoalescer.computeFitFontSizeSp(1080, 12.0f, 22.0f, 0);
        assertFloatEquals("fitMinCols=0 keeps normalFontSizeSp", 12.0f, manualSp, 0.001f);

        // 2. Very narrow cover screen clamps safely at >= 7.5sp floor
        float clampedSp = ResizeCoalescer.computeFitFontSizeSp(1080, 12.0f, 22.0f, 80);
        assertTrue("narrow cover font must be >= 7.5sp (was " + clampedSp + ")",
                clampedSp >= ResizeCoalescer.MIN_FIT_FONT_SP);
        assertFloatEquals("very narrow cover clamps to 7.5sp floor", 7.5f, clampedSp, 0.001f);

        // 3. Intermediate narrow screen computes exact readable scaled sp fitting >= 80 cols
        float scaledSp = ResizeCoalescer.computeFitFontSizeSp(1200, 14.0f, 21.0f, 80);
        assertTrue("scaled font must be >= 7.5sp and < 14.0sp (was " + scaledSp + ")",
                scaledSp >= ResizeCoalescer.MIN_FIT_FONT_SP && scaledSp < 14.0f);
        float scaledCellW = 21.0f * (scaledSp / 14.0f);
        int fittedCols = (int) Math.floor(1200.0 / scaledCellW);
        assertTrue("scaled font must fit >= 80 cols (got " + fittedCols + ")", fittedCols >= 80);

        // 4. Unfolded wide inner display (>= 80 cols at normalFontSizeSp) restores normalFontSizeSp
        float unfoldedSp = ResizeCoalescer.computeFitFontSizeSp(2076, 12.0f, 22.0f, 80);
        assertFloatEquals("unfolded width restores exact normalFontSizeSp",
                12.0f, unfoldedSp, 0.001f);
    }

    private static void assertTrue(String message, boolean condition) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertEquals(String message, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    private static void assertFloatEquals(String message, float expected, float actual, float eps) {
        if (Math.abs(expected - actual) > eps) {
            throw new AssertionError(message + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }
}
