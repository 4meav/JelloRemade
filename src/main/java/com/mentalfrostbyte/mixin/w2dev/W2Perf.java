package com.mentalfrostbyte.mixin.w2dev;

import com.mojang.logging.LogUtils;
import jdk.jfr.Configuration;
import jdk.jfr.Event;
import jdk.jfr.Label;
import jdk.jfr.Name;
import jdk.jfr.Recording;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;

/**
 * TODO(release-remove): lane W2's frame-time probe for {@code SIGMA_W2_TEST=perf}. Inert otherwise.
 * <p>Times every frame (from one {@code Minecraft#runTick} start to the next) into named segments and logs p50, p90,
 * p99 and the worst frame of each. A watchdog thread samples the render thread's stack while a frame runs past 20 ms
 * and logs, for every frame over 50 ms, where the render thread was (the first Sigma frame and the top frames) and the
 * GC time inside it. A JFR recording ("profile" settings) runs alongside, with each segment marked as a
 * {@code w2.Segment} event, and is dumped at the end.
 */
public final class W2Perf {
    public static final boolean ENABLED = "perf".equals(System.getenv("SIGMA_W2_TEST"));
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SPIKE_NS = 50_000_000L;
    private static final long SAMPLE_FROM_NS = 20_000_000L;
    private static final int MAX_FRAMES = 1 << 18;
    private static final int MAX_SAMPLES = 96;

    private static final long[] frames = new long[MAX_FRAMES];
    private static int count;
    private static long last;
    private static volatile @Nullable String segment;
    private static volatile long frameStart;
    private static volatile int frameSeq;
    private static volatile @Nullable Thread renderThread;
    private static @Nullable Recording recording;
    private static @Nullable SegmentEvent segmentEvent;
    /** Per segment: samples by culprit (first Sigma frame, else top frame), from frames over 50 ms. */
    private static final Map<String, Integer> culprits = new HashMap<>();
    private static int spikes;
    private static final List<String> results = new ArrayList<>();

    @Name("w2.Segment")
    @Label("W2 perf segment")
    static final class SegmentEvent extends Event {
        @Label("Segment")
        String name;
    }

    private W2Perf() {
    }

    /** Render thread, at the start of every frame. */
    public static void frame() {
        if (!ENABLED) {
            return;
        }
        long now = System.nanoTime();
        if (last != 0 && segment != null && count < MAX_FRAMES) {
            frames[count++] = now - last;
        }
        last = now;
        frameStart = now;
        frameSeq++;
        if (renderThread == null) {
            renderThread = Thread.currentThread();
            startWatchdog();
        }
    }

    /** Starts the JFR recording. */
    public static void startRecording() {
        try {
            Recording r = new Recording(Configuration.getConfiguration("profile"));
            r.setName("w2perf");
            r.setToDisk(true);
            r.start();
            recording = r;
            LOGGER.info("[W2 perf] JFR recording started");
        } catch (IOException | ParseException | RuntimeException e) {
            LOGGER.error("[W2 perf] could not start JFR", e);
        }
    }

    /** Stops JFR and writes the recording and a results file into {@code out}. */
    public static void finish(Path out, String tag) {
        try {
            Files.createDirectories(out);
            Recording r = recording;
            if (r != null) {
                Path file = out.resolve("w2perf-" + tag + ".jfr");
                r.stop();
                r.dump(file);
                r.close();
                recording = null;
                LOGGER.info("[W2 perf] JFR written to {}", file);
            }
            Path csv = out.resolve("w2perf-" + tag + ".txt");
            Files.write(csv, results, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            LOGGER.info("[W2 perf] results written to {}", csv);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("[W2 perf] could not write the results", e);
        }
    }

    public static void begin(String name) {
        count = 0;
        spikes = 0;
        synchronized (culprits) {
            culprits.clear();
        }
        SegmentEvent event = new SegmentEvent();
        event.name = name;
        event.begin();
        segmentEvent = event;
        segment = name;
        LOGGER.info("[W2 perf] begin {}", name);
    }

    public static void end() {
        String name = segment;
        segment = null;
        if (name == null) {
            return;
        }
        SegmentEvent event = segmentEvent;
        if (event != null) {
            event.end();
            event.commit();
            segmentEvent = null;
        }
        long[] sorted = Arrays.copyOf(frames, count);
        Arrays.sort(sorted);
        int n = sorted.length;
        if (n == 0) {
            LOGGER.info("[W2 perf] {}: no frames", name);
            return;
        }
        int over50 = 0, over33 = 0;
        long total = 0;
        for (long f : sorted) {
            total += f;
            if (f > SPIKE_NS) {
                over50++;
            }
            if (f > 33_333_333L) {
                over33++;
            }
        }
        String line = String.format("%-14s frames %6d  avg %6.2f ms (%5.0f fps)  p50 %6.2f  p90 %6.2f  p99 %6.2f  p99.9 %7.2f  worst %7.2f ms  >33ms %4d  >50ms %4d",
                name, n, total / 1e6 / n, n * 1e9 / total, ms(sorted[n / 2]), ms(sorted[(int) (n * 0.90)]), ms(sorted[(int) (n * 0.99)]),
                ms(sorted[Math.min(n - 1, (int) (n * 0.999))]), ms(sorted[n - 1]), over33, over50);
        results.add(line);
        LOGGER.info("[W2 perf] RESULT {}", line);
        synchronized (culprits) {
            List<Map.Entry<String, Integer>> top = new ArrayList<>(culprits.entrySet());
            top.sort((a, b) -> b.getValue() - a.getValue());
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(12, top.size()); i++) {
                sb.append("\n    ").append(top.get(i).getValue()).append("  ").append(top.get(i).getKey());
            }
            String summary = name + ": stall samples in frames over 50 ms, by where the render thread was:" + sb;
            results.add("  " + summary.replace("\n", "\n  "));
            LOGGER.info("[W2 perf] CULPRITS {}", summary);
        }
    }

    private static double ms(long ns) {
        return ns / 1e6;
    }

    private static void startWatchdog() {
        Thread t = new Thread(W2Perf::watch, "W2 perf watchdog");
        t.setDaemon(true);
        t.start();
    }

    private static void watch() {
        List<GarbageCollectorMXBean> gcs = ManagementFactory.getGarbageCollectorMXBeans();
        int seenSeq = -1;
        long seenStart = 0;
        long gcAtStart = 0;
        int gcCountAtStart = 0;
        List<StackTraceElement[]> samples = new ArrayList<>();
        while (true) {
            LockSupport.parkNanos(2_000_000L);
            Thread render = renderThread;
            if (render == null) {
                continue;
            }
            int seq = frameSeq;
            long start = frameStart;
            if (seq != seenSeq) {
                long duration = start - seenStart;
                long gcTime = 0;
                int gcCount = 0;
                for (GarbageCollectorMXBean gc : gcs) {
                    gcTime += gc.getCollectionTime();
                    gcCount += (int) gc.getCollectionCount();
                }
                if (seenSeq >= 0 && seq == seenSeq + 1 && duration > SPIKE_NS && segment != null) {
                    report(duration, samples, gcTime - gcAtStart, gcCount - gcCountAtStart);
                }
                samples.clear();
                seenSeq = seq;
                seenStart = start;
                gcAtStart = gcTime;
                gcCountAtStart = gcCount;
                continue;
            }
            if (System.nanoTime() - start > SAMPLE_FROM_NS && samples.size() < MAX_SAMPLES) {
                samples.add(render.getStackTrace());
            }
        }
    }

    private static void report(long duration, List<StackTraceElement[]> samples, long gcMs, int gcCount) {
        spikes++;
        Map<String, Integer> where = new HashMap<>();
        for (StackTraceElement[] stack : samples) {
            String key = culprit(stack);
            where.merge(key, 1, Integer::sum);
        }
        synchronized (culprits) {
            for (Map.Entry<String, Integer> e : where.entrySet()) {
                culprits.merge(e.getKey(), e.getValue(), Integer::sum);
            }
        }
        List<Map.Entry<String, Integer>> top = new ArrayList<>(where.entrySet());
        top.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(3, top.size()); i++) {
            sb.append(" | ").append(top.get(i).getValue()).append("x ").append(top.get(i).getKey());
        }
        if (spikes <= 60) {
            LOGGER.info("[W2 perf] SPIKE {} {} ms (gc {} ms in {}){}", segment, String.format("%.1f", duration / 1e6), gcMs, gcCount, sb);
        }
    }

    /** The first Sigma frame (with the frames just above it), else the top four frames. */
    private static String culprit(StackTraceElement[] stack) {
        for (int i = 0; i < stack.length; i++) {
            String cls = stack[i].getClassName();
            if (cls.startsWith("com.mentalfrostbyte") && !cls.startsWith("com.mentalfrostbyte.mixin.w2dev")
                    && !cls.contains("EventBus") && !cls.startsWith("team.sdhq")) {
                StringBuilder sb = new StringBuilder(frame(stack[i]));
                for (int j = i - 1; j >= Math.max(0, i - 3); j--) {
                    sb.append(" > ").append(frame(stack[j]));
                }
                return sb.toString();
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(4, stack.length); i++) {
            if (i > 0) {
                sb.append(" < ");
            }
            sb.append(frame(stack[i]));
        }
        return sb.toString();
    }

    private static String frame(StackTraceElement e) {
        String cls = e.getClassName();
        return cls.substring(cls.lastIndexOf('.') + 1) + "." + e.getMethodName();
    }
}
