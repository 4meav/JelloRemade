package com.mentalfrostbyte.jello.ai.dev;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Arrays;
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
            STATS.clear();
            segmentStart = System.nanoTime();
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
