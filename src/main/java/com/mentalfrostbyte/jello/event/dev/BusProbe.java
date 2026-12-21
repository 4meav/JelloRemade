package com.mentalfrostbyte.jello.event.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.management.ManagementFactory;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * TODO(release-remove) Dev-only event bus probe for the b5 perf lane. Inert unless {@code SIGMA_BUSPROBE} is set
 * ({@link #ENABLED} is a constant, so the check in {@code EventBus.call} folds away). Per event class it sums
 * dispatches, time inside the listeners and bytes the posting thread allocated while they ran, and logs a table
 * every {@link #WINDOW_NS}. With {@code SIGMA_BUSPROBE=busy} it also turns on {@link #BUSY} once a player exists.
 */
public final class BusProbe {
    public static final boolean ENABLED = System.getenv("SIGMA_BUSPROBE") != null;
    private static final boolean BUSY_SET = "busy".equals(System.getenv("SIGMA_BUSPROBE"));
    private static final long WINDOW_NS = 30_000_000_000L;
    /** Modules that listen every tick, packet or frame and leave the flight and the world as they are. */
    private static final String[] BUSY = {"KillAura", "AntiBot", "Criticals", "AutoWeapon", "TriggerBot", "WTap", "AntiKnockback",
            "AutoSprint", "NoFall", "NoSlow", "Step", "InvMove", "AutoRespawn", "FastEat", "AutoTotem", "AutoArmor", "AutoEat",
            "AutoTool", "FastPlace", "AutoReplenish", "ItemHighlight", "HitColor", "Hitbox", "TntCountdown"};
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/BusProbe");
    private static final com.sun.management.ThreadMXBean MX = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    private static final Map<Class<?>, Stat> STATS = new ConcurrentHashMap<>();
    private static final Map<java.lang.reflect.Method, Stat> LISTENER_STATS = new ConcurrentHashMap<>();
    private static volatile long windowStart;
    private static boolean busyDone;

    private BusProbe() {
    }

    private static final class Stat {
        final LongAdder calls = new LongAdder();
        final LongAdder nanos = new LongAdder();
        final LongAdder bytes = new LongAdder();
        final LongAdder listeners = new LongAdder();
    }

    /** Before the listeners run: the allocation counter of this thread. */
    public static long allocated() {
        return MX.getCurrentThreadAllocatedBytes();
    }

    public static void recordListener(java.lang.reflect.Method method, long t0, long a0) {
        long t1 = System.nanoTime();
        long a1 = MX.getCurrentThreadAllocatedBytes();
        Stat stat = LISTENER_STATS.computeIfAbsent(method, k -> new Stat());
        stat.calls.increment();
        stat.nanos.add(t1 - t0);
        stat.bytes.add(a1 - a0);
    }

    public static void record(Class<?> type, int listeners, long t0, long a0) {
        long t1 = System.nanoTime();
        long a1 = MX.getCurrentThreadAllocatedBytes();
        Stat stat = STATS.computeIfAbsent(type, k -> new Stat());
        stat.calls.increment();
        stat.nanos.add(t1 - t0);
        stat.bytes.add(a1 - a0);
        stat.listeners.add(listeners);
        long start = windowStart;
        if (start == 0) {
            windowStart = t1;
        } else if (t1 - start > WINDOW_NS && Minecraft.getInstance().isSameThread()) {
            windowStart = t1;
            report(t1 - start);
            busy();
        }
    }

    private static void busy() {
        if (!BUSY_SET || busyDone || Minecraft.getInstance().player == null) {
            return;
        }
        busyDone = true;
        StringBuilder on = new StringBuilder();
        for (String name : BUSY) {
            Module module = Client.getInstance().moduleManager.getModuleByName(name);
            if (module != null && !module.isEnabled()) {
                module.setEnabled(true);
                on.append(' ').append(name);
            }
        }
        LOGGER.info("[busprobe] busy set on:{}", on);
    }

    private static void report(long windowNs) {
        double seconds = windowNs / 1e9;
        Map<String, Stat> sorted = new TreeMap<>();
        STATS.forEach((type, stat) -> sorted.put(type.getSimpleName(), stat));
        StringBuilder out = new StringBuilder("[busprobe] window ").append(String.format("%.1f s", seconds))
                .append(" in world=").append(Minecraft.getInstance().level != null).append('\n');
        out.append(String.format("  %-28s %10s %9s %10s %10s %9s%n", "event", "calls/s", "lst/call", "ns/call", "us/s", "B/call"));
        long totalNs = 0;
        for (Map.Entry<String, Stat> entry : sorted.entrySet()) {
            Stat stat = entry.getValue();
            long calls = stat.calls.sumThenReset();
            long nanos = stat.nanos.sumThenReset();
            long bytes = stat.bytes.sumThenReset();
            long listeners = stat.listeners.sumThenReset();
            if (calls == 0) {
                continue;
            }
            totalNs += nanos;
            out.append(String.format("  %-28s %10.1f %9.2f %10.0f %10.1f %9.0f%n", entry.getKey(), calls / seconds,
                    listeners / (double) calls, nanos / (double) calls, nanos / 1e3 / seconds, bytes / (double) calls));
        }
        out.append(String.format("  total listener time %.1f us/s%n", totalNs / 1e3 / seconds));
        out.append(String.format("  top listeners: %-60s %10s %10s %10s %10s%n", "listener", "calls/s", "ns/call", "us/s", "B/call"));
        java.util.List<Object[]> rows = new java.util.ArrayList<>();
        LISTENER_STATS.forEach((method, stat) -> {
            long calls = stat.calls.sumThenReset();
            long nanos = stat.nanos.sumThenReset();
            long bytes = stat.bytes.sumThenReset();
            if (calls > 0) {
                rows.add(new Object[]{method.getDeclaringClass().getSimpleName() + "#" + method.getName() + "(" + method.getParameterTypes()[0].getSimpleName() + ")",
                        calls, nanos, bytes});
            }
        });
        rows.sort((a, b) -> Long.compare((Long) b[2], (Long) a[2]));
        for (int i = 0; i < Math.min(30, rows.size()); i++) {
            Object[] row = rows.get(i);
            long calls = (Long) row[1];
            out.append(String.format("  %-75s %10.1f %10.0f %10.1f %10.0f%n", row[0], calls / seconds, (Long) row[2] / (double) calls,
                    (Long) row[2] / 1e3 / seconds, (Long) row[3] / (double) calls));
        }
        LOGGER.info(out.toString());
    }
}
