package com.mentalfrostbyte.jello.gui.loading;

import org.jspecify.annotations.Nullable;
import org.newdawn.slick.FontAtlas;

import java.io.InputStream;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Builds the atlases of the Slick fonts Jello creates at startup ({@code Resources} and {@code ResourceRegistry})
 * ahead, on a few background threads, while Minecraft goes on starting. Building an atlas is AWT work only
 * ({@link FontAtlas}); the textures are still created on the render thread, in the same order, when
 * {@code ResourceRegistry.getFont} asks for each font. A font that wasn't built ahead (or failed) is built there as
 * before, so the fonts are the same either way.
 */
public final class StartupFonts {
    private static final String FONTS = "com/mentalfrostbyte/gui/resources/font/";
    private static final String REGULAR = FONTS + "regular.ttf";
    private static final String LIGHT = FONTS + "helvetica-neue-light.ttf";
    private static final String MEDIUM = FONTS + "helvetica-neue medium.ttf";

    /**
     * Every font of {@code Resources} then {@code ResourceRegistry}, in the order their static fields ask for them:
     * path, size, and whether it is a {@code getFont2} (blurred glyphs) font. All have style 0.
     */
    private static final Object[][] SPECS = {
            // Resources
            {REGULAR, 28f, false}, {REGULAR, 25f, false}, {REGULAR, 20f, false}, {REGULAR, 17f, false},
            {REGULAR, 15f, false}, {REGULAR, 12f, false}, {MEDIUM, 22f, false}, {MEDIUM, 18f, false},
            {MEDIUM, 16f, false}, {MEDIUM, 14f, false}, {MEDIUM, 17f, false},
            // ResourceRegistry
            {LIGHT, 12f, false}, {LIGHT, 14f, false}, {LIGHT, 18f, false}, {LIGHT, 20f, false}, {LIGHT, 25f, false},
            {LIGHT, 40f, false}, {LIGHT, 50f, false}, {LIGHT, 28f, false}, {LIGHT, 22f, false}, {LIGHT, 24f, false},
            {LIGHT, 36f, false}, {REGULAR, 20f, false}, {REGULAR, 40f, false}, {MEDIUM, 20f, false},
            {MEDIUM, 25f, false}, {MEDIUM, 40f, false}, {MEDIUM, 50f, false},
            {LIGHT, 18f, true}, {MEDIUM, 20f, true},
    };

    /** Per font, its atlases in the order they are asked for (regular 20 is asked for twice). */
    private static final Map<String, Queue<Future<@Nullable FontAtlas>>> AHEAD = new ConcurrentHashMap<>();
    private static boolean started;

    private StartupFonts() {
    }

    /** Starts building every startup font's atlas. Called once, early, from the client entrypoint. */
    public static synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        int threads = Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() - 1));
        AtomicInteger count = new AtomicInteger();
        ThreadPoolExecutor pool = new ThreadPoolExecutor(threads, threads, 2, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                task -> {
                    Thread thread = new Thread(task, "Jello font atlas " + count.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                });
        pool.allowCoreThreadTimeOut(true);
        for (Object[] spec : SPECS) {
            String path = (String) spec[0];
            float size = (Float) spec[1];
            boolean blurred = (Boolean) spec[2];
            AHEAD.computeIfAbsent(key(path, 0, size, blurred), k -> new ConcurrentLinkedQueue<>())
                    .add(pool.submit(() -> build(path, 0, size, blurred)));
        }
        pool.shutdown();
    }

    /**
     * The atlas built ahead for {@code ResourceRegistry.getFont(path, style, size)} ({@code getFont2} when
     * {@code blurred}), waiting for it if it is still being built; null when there is none (then build it inline).
     * Each atlas is handed out once.
     */
    public static @Nullable FontAtlas take(String path, int style, float size, boolean blurred) {
        Queue<Future<@Nullable FontAtlas>> queue = AHEAD.get(key(path, style, size, blurred));
        Future<@Nullable FontAtlas> ahead = queue != null ? queue.poll() : null;
        if (ahead == null) {
            return null;
        }
        try {
            return ahead.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException exception) {
            return null;
        }
    }

    /** Drops atlases nobody asked for (their pixels are megabytes). Called once the startup fonts exist. */
    public static void finish() {
        AHEAD.clear();
    }

    /** As {@code ResourceRegistry.getFont}/{@code getFont2} build a font, minus the upload; null if that fails. */
    private static @Nullable FontAtlas build(String path, int style, float size, boolean blurred) {
        try (InputStream in = StartupFonts.class.getClassLoader().getResourceAsStream(assetPath(path))) {
            if (in == null) {
                return null;
            }
            java.awt.Font font = java.awt.Font.createFont(0, in).deriveFont(style, size);
            return FontAtlas.build(font, true, null, blurred ? (int) size : 0);
        } catch (Exception exception) {
            return null; // getFont builds it inline and falls back the way it always did
        }
    }

    private static String key(String path, int style, float size, boolean blurred) {
        return path + '|' + style + '|' + size + '|' + blurred;
    }

    /**
     * {@code Resources.toAssetPath}: the jar path of a 1.16 resource path. Here so building fonts ahead doesn't load
     * {@code Resources}, whose static fields create textures (render thread only).
     */
    public static String assetPath(String fileName) {
        String oldPrefix = "com/mentalfrostbyte/gui/resources/";
        String path = fileName.startsWith(oldPrefix) ? fileName.substring(oldPrefix.length()) : fileName;
        return "assets/sigma/gui/" + path.toLowerCase(Locale.ROOT).replace(' ', '-').replace('@', '_');
    }
}
