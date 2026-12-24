package com.mentalfrostbyte.jello.screenshots;

import com.mentalfrostbyte.Client;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.util.BufferedImageUtil;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;

/**
 * Lazily decoded, scaled-down copies of screenshots as textures. Decoding runs on one background thread, newest
 * request first (so a fast scroll loads what is on screen, not what scrolled past); textures are made and released
 * on the render thread, in {@link #get}. At most {@value #MAX_TEXTURES} are kept, and one nobody has looked at for
 * {@link #UNSEEN_MS} is let go ({@link #sweep}): it loads again the next time it shows, like the first time.
 */
public final class Thumbnails {
    /** A 16:9 cover crop for the grid. */
    public static final int GRID_W = 384, GRID_H = 216;
    /** The side panel's preview: the whole image, fit inside this box. */
    public static final int PREVIEW_W = 960, PREVIEW_H = 540;
    /** The toast's square icon. */
    public static final int ICON = 128;
    private static final int MAX_TEXTURES = 96;
    static final long UNSEEN_MS = TimeUnit.MINUTES.toMillis(5);
    private static final long SWEEP_EVERY_MS = TimeUnit.SECONDS.toMillis(30);

    public enum Kind {GRID, PREVIEW, ICON}

    private static final class Entry {
        volatile @Nullable BufferedImage pending;
        @Nullable Texture texture;
        volatile boolean failed;
        long seenAt;
    }

    private static final Map<String, Entry> entries = new LinkedHashMap<>(64, 0.75F, true);
    private static final Map<Path, int[]> sizes = new ConcurrentHashMap<>();
    private static final LinkedBlockingDeque<Runnable> queue = new LinkedBlockingDeque<>();
    private static Thread worker;
    private static long sweptAt;

    private Thumbnails() {
    }

    /** The texture for {@code shot}, or null while it loads (or if it can't be read). Render thread. */
    public static @Nullable Texture get(ShotLibrary.Shot shot, Kind kind) {
        String key = kind + ":" + shot.key();
        Entry entry = entries.get(key);
        if (entry == null) {
            Entry fresh = new Entry();
            fresh.seenAt = Util.getMillis();
            entries.put(key, fresh);
            request(() -> {
                try {
                    fresh.pending = decode(shot.file(), kind);
                    if (fresh.pending == null) {
                        fresh.failed = true;
                    }
                } catch (IOException | RuntimeException e) {
                    fresh.failed = true;
                }
            });
            evict();
            return null;
        }
        entry.seenAt = Util.getMillis();
        BufferedImage image = entry.pending;
        if (image != null) {
            entry.pending = null;
            try {
                entry.texture = BufferedImageUtil.getTexture("screenshot-" + kind, image);
            } catch (IOException | RuntimeException e) {
                entry.failed = true;
            }
        }
        return entry.texture;
    }

    public static boolean failed(ShotLibrary.Shot shot, Kind kind) {
        Entry entry = entries.get(kind + ":" + shot.key());
        return entry != null && entry.failed;
    }

    /** Width and height in pixels, or null until known (read from the header in the background). */
    public static int @Nullable [] size(ShotLibrary.Shot shot) {
        int[] size = sizes.get(shot.file());
        if (size == null) {
            sizes.put(shot.file(), new int[0]);
            request(() -> {
                int[] read = readSize(shot.file());
                sizes.put(shot.file(), read == null ? new int[0] : read);
            });
            return null;
        }
        return size.length == 2 ? size : null;
    }

    /** Decodes {@code file} for {@code kind}; any thread. */
    public static @Nullable BufferedImage decode(Path file, Kind kind) throws IOException {
        BufferedImage source = ImageIO.read(file.toFile());
        if (source == null) {
            return null;
        }
        sizes.put(file, new int[]{source.getWidth(), source.getHeight()});
        return switch (kind) {
            case GRID -> cover(source, GRID_W, GRID_H);
            case ICON -> cover(source, ICON, ICON);
            case PREVIEW -> fit(source, PREVIEW_W, PREVIEW_H);
        };
    }

    /** The whole image, scaled down to fit a box; never up. */
    public static BufferedImage fit(BufferedImage source, int maxW, int maxH) {
        int sw = source.getWidth(), sh = source.getHeight();
        float s = Math.min(1.0F, Math.min(maxW / (float) sw, maxH / (float) sh));
        return scale(source, 0, 0, sw, sh, Math.max(1, Math.round(sw * s)), Math.max(1, Math.round(sh * s)));
    }

    private static BufferedImage cover(BufferedImage source, int w, int h) {
        int sw = source.getWidth(), sh = source.getHeight();
        float target = w / (float) h;
        int cw = sw, ch = sh;
        if (sw / (float) sh > target) {
            cw = Math.round(sh * target);
        } else {
            ch = Math.round(sw / target);
        }
        return scale(source, (sw - cw) / 2, (sh - ch) / 2, cw, ch, w, h);
    }

    private static BufferedImage scale(BufferedImage source, int sx, int sy, int sw, int sh, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            // Two steps for big downscales: plain bilinear from 4K to 384 px aliases badly.
            if (sw > w * 3) {
                BufferedImage mid = scale(source, sx, sy, sw, sh, w * 2, h * 2);
                g.drawImage(mid, 0, 0, w, h, null);
            } else {
                g.drawImage(source, 0, 0, w, h, sx, sy, sx + sw, sy + sh, null);
            }
        } finally {
            g.dispose();
        }
        return out;
    }

    private static int @Nullable [] readSize(Path file) {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            if (in == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Forgets {@code shot} (it was deleted or changed). Render thread. */
    public static void forget(ShotLibrary.Shot shot) {
        for (Kind kind : Kind.values()) {
            Entry entry = entries.remove(kind + ":" + shot.key());
            if (entry != null && entry.texture != null) {
                entry.texture.release();
            }
        }
        sizes.remove(shot.file());
    }

    /** Lets go of thumbnails not looked at for {@link #UNSEEN_MS}. Every client tick, render thread; works every 30 s. */
    public static void sweep() {
        sweep(Util.getMillis());
    }

    static void sweep(long now) {
        if (now - sweptAt < SWEEP_EVERY_MS) {
            return;
        }
        sweptAt = now;
        Iterator<Entry> it = entries.values().iterator();
        while (it.hasNext()) {
            Entry entry = it.next();
            if (now - entry.seenAt < UNSEEN_MS || entry.failed) {
                continue; // a failed one holds nothing; kept so it isn't read again
            }
            it.remove();
            if (entry.texture != null) {
                entry.texture.release();
            }
        }
    }

    /** Tests only. */
    static void put(String key, Texture texture, long seenAt) {
        Entry entry = new Entry();
        entry.texture = texture;
        entry.seenAt = seenAt;
        entries.put(key, entry);
    }

    static int kept() {
        return entries.size();
    }

    private static void evict() {
        while (entries.size() > MAX_TEXTURES) {
            Iterator<Map.Entry<String, Entry>> it = entries.entrySet().iterator();
            Entry oldest = it.next().getValue();
            it.remove();
            if (oldest.texture != null) {
                oldest.texture.release();
            }
        }
    }

    private static synchronized void request(Runnable job) {
        queue.offerFirst(job);
        if (worker == null) {
            worker = new Thread(() -> {
                while (true) {
                    try {
                        queue.takeFirst().run();
                    } catch (InterruptedException e) {
                        return;
                    } catch (RuntimeException e) {
                        Client.logger.warn("Screenshot thumbnail failed", e);
                    }
                }
            }, "Jello screenshot thumbnails");
            worker.setDaemon(true);
            worker.setPriority(Thread.MIN_PRIORITY + 1);
            worker.start();
        }
    }
}
