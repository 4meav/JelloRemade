package com.mentalfrostbyte.jello.hud.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.lang.management.ManagementFactory;
import java.util.Arrays;

/**
 * TODO(release-remove): the b5-perf-ui lane's HUD and screen cost probe, on with {@code SIGMA_UI_PERF=1}, inert
 * otherwise (every hook is one static-final check).
 * <p>Per segment (the open screen and the UI style), it logs the frame time, the render thread's CPU time and the bytes
 * it allocated in each part of the frame: the whole frame, Gui extract (HUD + screen), the Sigma HUD pass and its parts,
 * the screen's extract and the GUI draw. The first {@link #WARMUP} frames of a segment are left out.
 */
public final class UiPerf {
    public static final boolean ENABLED = "1".equals(System.getenv("SIGMA_UI_PERF"));
    private static final int WARMUP = 30;
    private static final int MAX = 1 << 14;

    public static final int FRAME = 0;
    public static final int GUI = 1;
    public static final int HUD = 2;
    public static final int HUD_WATERMARK = 3;
    public static final int HUD_MODULES = 4;
    public static final int HUD_ELEMENTS = 5;
    public static final int HUD_NOTIFS = 6;
    public static final int SCREEN = 7;
    public static final int GUI_DRAW = 8;
    public static final int HUD_ACTIVEMODS = 9;
    private static final String[] NAMES = {"frame", "gui", "hud", "hud.watermark", "hud.modules", "hud.elements",
            "hud.notifs", "screen", "guiDraw", "hud.activemods"};
    private static final int PARTS = NAMES.length;

    private static final com.sun.management.ThreadMXBean THREADS =
            ENABLED ? (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean() : null;
    private static final long[][] ns = new long[PARTS][MAX];
    private static final long[] bytes = new long[PARTS];
    private static final long[] nsStart = new long[PARTS];
    private static final long[] bytesStart = new long[PARTS];
    private static final long[] frameNs = new long[PARTS];
    private static int frames;
    private static int seen;
    private static String segment = "";
    private static long lastFrame;
    private static long lastBytes;
    private static boolean optionsSet;

    private UiPerf() {
    }

    private static long allocated() {
        return THREADS.getCurrentThreadAllocatedBytes();
    }

    public static void begin(int part) {
        if (!ENABLED) {
            return;
        }
        bytesStart[part] = allocated();
        nsStart[part] = System.nanoTime();
    }

    public static void end(int part) {
        if (!ENABLED) {
            return;
        }
        long now = System.nanoTime();
        frameNs[part] += now - nsStart[part];
        bytes[part] += counting() ? allocated() - bytesStart[part] : 0;
    }

    private static boolean counting() {
        return seen > WARMUP && frames < MAX;
    }

    /** At the start of {@code Gui.extractRenderState}: closes the last frame and opens the next. */
    public static void frame() {
        if (!ENABLED) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!optionsSet) {
            optionsSet = true;
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
        }
        long now = System.nanoTime();
        long alloc = allocated();
        String label = label(mc.gui.screen());
        if (lastFrame != 0 && counting()) {
            ns[FRAME][frames] = now - lastFrame;
            bytes[FRAME] += alloc - lastBytes;
            for (int p = 1; p < PARTS; p++) {
                ns[p][frames] = frameNs[p];
            }
            frames++;
        }
        Arrays.fill(frameNs, 0L);
        if (!label.equals(segment)) {
            report();
            segment = label;
            frames = 0;
            seen = 0;
            Arrays.fill(bytes, 0L);
        }
        seen++;
        lastFrame = now;
        lastBytes = alloc;
    }

    private static String label(Screen screen) {
        String name;
        if (screen == null) {
            name = Minecraft.getInstance().level == null ? "menu" : "world";
        } else if (screen instanceof SigmaScreenHost host && host.getRoot() != null) {
            name = host.getRoot().getClass().getSimpleName();
        } else {
            name = screen.getClass().getSimpleName();
        }
        return name + "/j" + (JelloUi.isUi6() ? "6" : "5");
    }

    /** Logs the segment that just ended (also from the scenario's {@code log} and on quit). */
    public static void report() {
        if (!ENABLED || frames < 30 || segment.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("[ui perf] ").append(segment).append(" frames=").append(frames);
        for (int p = 0; p < PARTS; p++) {
            long[] sorted = Arrays.copyOf(ns[p], frames);
            long sum = 0;
            for (long v : sorted) {
                sum += v;
            }
            if (sum == 0) {
                continue;
            }
            Arrays.sort(sorted);
            sb.append(String.format(" | %s mean=%.1fus p50=%.1fus p90=%.1fus alloc=%.1fKB/f", NAMES[p],
                    sum / 1000.0 / frames, sorted[frames / 2] / 1000.0, sorted[frames * 9 / 10] / 1000.0,
                    bytes[p] / 1024.0 / frames));
        }
        Client.logger.info(sb.toString());
    }
}
