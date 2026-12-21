package com.mentalfrostbyte.jello.managers.dev;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.management.ManagementFactory;

/**
 * TODO(release-remove): dev-only startup and join timer. Inert unless the environment has {@code JELLO_STARTUP_PROBE}.
 * <p>
 * Logs {@code [startup] <what> +<ms since the previous mark> @<ms since the JVM started>} for the marks Jello's own
 * startup calls, then, from the client tick, each screen change (the splash ending, the first menu, a world loading,
 * standing in the world) and the heap used after a full GC on the first menu and a few seconds after joining.
 */
public final class StartupProbe {
    public static final boolean ENABLED = System.getenv("JELLO_STARTUP_PROBE") != null;
    private static final Logger LOGGER = LoggerFactory.getLogger("Jello startup");
    private static long last = System.nanoTime();
    private static long lastClasses;
    private static String lastScreen = "";
    private static boolean lastOverlay = true;
    private static boolean menuHeapDone;
    private static int worldTicks = -1;
    private static int menuTicks;
    private static long lastMenuTick;
    private static String menuName = "";

    private StartupProbe() {
    }

    /** Logs a mark: the time since the previous one and since the JVM started. */
    public static void mark(String what) {
        if (!ENABLED) {
            return;
        }
        long now = System.nanoTime();
        long classes = ManagementFactory.getClassLoadingMXBean().getTotalLoadedClassCount();
        LOGGER.info("[startup] {} +{} ms @{} ms, +{} classes", what, (now - last) / 1_000_000, uptime(), classes - lastClasses);
        lastClasses = classes;
        last = now;
    }

    /** Logs a line with the time since the JVM started, leaving the marks' clock alone (any thread). */
    public static void note(String what) {
        if (ENABLED) {
            LOGGER.info("[startup] {} @{} ms", what, uptime());
        }
    }

    /** Starts the screen and heap marks; called once from the client entrypoint. */
    public static void register() {
        if (!ENABLED) {
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(StartupProbe::tick);
    }

    private static void tick(Minecraft mc) {
        boolean overlay = mc.gui.overlay() != null;
        if (overlay != lastOverlay) {
            lastOverlay = overlay;
            mark(overlay ? "overlay shown" : "overlay gone");
        }
        Screen screen = mc.gui.screen();
        String name = screen == null ? (mc.level != null ? "in world" : "no screen") : screen.getClass().getSimpleName();
        if (!name.equals(lastScreen)) {
            lastScreen = name;
            mark("screen " + name);
            if (screen == null && mc.level != null && worldTicks < 0) {
                worldTicks = 0;
                LOGGER.info("[startup] join: {} ms from the last menu tick to standing in the world",
                        (System.nanoTime() - lastMenuTick) / 1_000_000);
            }
        }
        if (!overlay && mc.level == null && worldTicks < 0 && name.equals(menuName)) {
            lastMenuTick = System.nanoTime();
        }
        if (!overlay && screen != null && mc.level == null && !menuHeapDone && ++menuTicks == 40) {
            menuHeapDone = true;
            menuName = name;
            heap("2 s on the first menu (" + name + ")");
        }
        if (worldTicks >= 0 && ++worldTicks == 100) {
            heap("5 s in world");
        }
    }

    private static void heap(String when) {
        Runtime runtime = Runtime.getRuntime();
        long before = runtime.totalMemory() - runtime.freeMemory();
        long directBefore = direct();
        System.gc();
        long after = runtime.totalMemory() - runtime.freeMemory();
        LOGGER.info("[startup] heap at {}: {} MB used before GC, {} MB after GC, {} MB committed", when,
                before >> 20, after >> 20, runtime.totalMemory() >> 20);
        LOGGER.info("[startup] direct buffers at {}: {} MB before GC, {} MB after GC; metaspace {} MB, {} classes loaded",
                when, directBefore >> 20, direct() >> 20, metaspace() >> 20,
                ManagementFactory.getClassLoadingMXBean().getLoadedClassCount());
        if ("histo".equals(System.getenv("JELLO_STARTUP_PROBE"))) {
            try {
                Object text = ManagementFactory.getPlatformMBeanServer().invoke(
                        new javax.management.ObjectName("com.sun.management:type=DiagnosticCommand"), "gcClassHistogram",
                        new Object[]{new String[0]}, new String[]{String[].class.getName()});
                String[] lines = String.valueOf(text).split("\\R");
                StringBuilder top = new StringBuilder();
                for (int i = 0; i < Math.min(lines.length, 45); i++) {
                    top.append('\n').append(lines[i]);
                }
                LOGGER.info("[startup] heap histogram at {}:{}", when, top);
            } catch (Exception exception) {
                LOGGER.warn("[startup] no heap histogram", exception);
            }
        }
        last = System.nanoTime();
    }

    private static long metaspace() {
        for (java.lang.management.MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if ("Metaspace".equals(pool.getName())) {
                return pool.getUsage().getUsed();
            }
        }
        return -1;
    }

    private static long direct() {
        for (java.lang.management.BufferPoolMXBean pool : ManagementFactory.getPlatformMXBeans(
                java.lang.management.BufferPoolMXBean.class)) {
            if ("direct".equals(pool.getName())) {
                return pool.getMemoryUsed();
            }
        }
        return -1;
    }

    private static long uptime() {
        return ManagementFactory.getRuntimeMXBean().getUptime();
    }
}
