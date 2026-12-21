package com.mentalfrostbyte.jello.ai.dev;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * TODO(release-remove): b5-perf-ai-atlas's CPU-time probe. Inert unless the environment has {@code JELLO_PERF_PROBE}
 * set; then {@link #start}/{@link #stop} time named sections (any thread) and {@code ai perf <label>} logs each
 * section's calls, total, mean, p50, p95, p99 and max, and starts the next segment.
 */
public final class PerfProbe {
    public static final boolean ON = System.getenv("JELLO_PERF_PROBE") != null;
    private static final Logger LOGGER = LogManager.getLogger("Jello");
    private static final Map<String, Stat> STATS = new TreeMap<>();
    private static long segmentStart = System.nanoTime();
    /** Threads whose allocation and CPU time each segment also logs, with their totals at the last dump. */
    private static final String[] THREADS = {"Jello AI world", "atlas-write", "atlas-read"};
    private static final Map<Long, long[]> LAST = new HashMap<>();

    private PerfProbe() {
    }

    public static long start() {
        return ON ? System.nanoTime() : 0L;
    }

    public static void stop(String name, long t0) {
        if (ON) {
            long ns = System.nanoTime() - t0;
            synchronized (STATS) {
                STATS.computeIfAbsent(name, n -> new Stat()).add(ns);
            }
        }
    }

    /** The calling thread's allocated bytes so far, for {@link #stopBytes}; 0 when off. */
    public static long startBytes() {
        return ON ? ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean()).getCurrentThreadAllocatedBytes() : 0L;
    }

    /** Records what the calling thread allocated since {@link #startBytes}, as section {@code name + " B"}. */
    public static void stopBytes(String name, long b0) {
        if (ON) {
            long bytes = ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean()).getCurrentThreadAllocatedBytes() - b0;
            synchronized (STATS) {
                STATS.computeIfAbsent(name + " B", n -> new Stat()).add(bytes * 1000); // logged in "us" = bytes
            }
        }
    }

    /** Logs every section of the segment that ends now, then clears them. */
    public static void dump(String label) {
        synchronized (STATS) {
            double seconds = (System.nanoTime() - segmentStart) / 1e9;
            LOGGER.info("[perf-probe] segment {} ({} s)", label, String.format(Locale.ROOT, "%.1f", seconds));
            STATS.forEach((name, s) -> {
                long[] v = Arrays.copyOf(s.values, s.size);
                Arrays.sort(v);
                long total = 0;
                for (long x : v) {
                    total += x;
                }
                LOGGER.info(String.format(Locale.ROOT,
                        "[perf-probe] %s | %-18s calls %6d  total %8.1f ms  mean %7.1f us  p50 %7.1f  p95 %7.1f  p99 %7.1f  max %8.1f us",
                        label, name, v.length, total / 1e6, v.length == 0 ? 0 : total / 1e3 / v.length,
                        q(v, 0.5), q(v, 0.95), q(v, 0.99), q(v, 1)));
            });
            threads(label, seconds);
            STATS.clear();
            segmentStart = System.nanoTime();
        }
    }

    private static void threads(String label, double seconds) {
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            String name = t.getName();
            if (!Arrays.asList(THREADS).contains(name)) {
                continue;
            }
            long bytes = mx.getThreadAllocatedBytes(t.threadId());
            long cpu = mx.getThreadCpuTime(t.threadId());
            long[] last = LAST.put(t.threadId(), new long[]{bytes, cpu});
            if (last != null) {
                LOGGER.info(String.format(Locale.ROOT, "[perf-probe] %s | thread %-15s alloc %8.1f MB/min  cpu %6.1f ms/min",
                        label, name, (bytes - last[0]) / 1e6 * 60 / seconds, (cpu - last[1]) / 1e6 * 60 / seconds));
            }
        }
    }

    private static double q(long[] sorted, double q) {
        return sorted.length == 0 ? 0 : sorted[Math.min(sorted.length - 1, (int) Math.floor(q * (sorted.length - 1)))] / 1e3;
    }

    private static final class Stat {
        long[] values = new long[1024];
        int size;

        void add(long ns) {
            if (this.size == this.values.length) {
                this.values = Arrays.copyOf(this.values, this.size * 2);
            }
            this.values[this.size++] = ns;
        }
    }
}
