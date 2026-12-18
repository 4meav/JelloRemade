package com.mentalfrostbyte.jello.music.spotify.client;

import com.mentalfrostbyte.jello.music.spotify.SpotifyEndpoints;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.util.BufferedImageUtil;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Album art for Spotify surfaces, in memory only: Spotify's terms allow art to be kept only while it is needed
 * (Developer Terms IV.3.2.a), so nothing goes to disk and at most {@value #MAX} images are held (least recently used
 * go first). Images load on their own daemon thread from Spotify's image hosts; textures are made on the render
 * thread. Each image also gives three colours for backdrops and bars (Spotify's design guide: a colour from the art).
 *
 * <p>{@code demo:#RRGGBB:#RRGGBB} makes a gradient locally (captures and the dev harness).
 */
public final class SpotifyArt {
    static final int MAX = 40;

    private static final class Entry {
        volatile @Nullable BufferedImage image;
        volatile int @Nullable [] palette;
        volatile boolean done;
        @Nullable Texture texture;
        final List<Runnable> waiting = new ArrayList<>();
    }

    private static final Map<String, Entry> CACHE = new LinkedHashMap<>(64, 0.75F, true);
    private static final List<Texture> RELEASE = new ArrayList<>();
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Jello Spotify art");
        t.setDaemon(true);
        return t;
    });
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    private SpotifyArt() {
    }

    /** The art as a texture, or null while it loads (or when it can't). Render thread only. */
    public static @Nullable Texture texture(@Nullable String url) {
        releaseEvicted();
        Entry e = entry(url, null);
        if (e == null || e.image == null) {
            return null;
        }
        if (e.texture == null) {
            try {
                e.texture = BufferedImageUtil.getTexture("spotify-art", e.image);
            } catch (IOException | RuntimeException ex) {
                e.image = null;
                return null;
            }
        }
        return e.texture;
    }

    /** Three colours from the art (main, second, third), or null while it loads. Any thread. */
    public static int @Nullable [] palette(@Nullable String url) {
        Entry e = entry(url, null);
        return e == null ? null : e.palette;
    }

    /** Runs {@code then} on the render thread once the art has loaded or failed (at once if it already has). */
    public static void whenLoaded(@Nullable String url, Runnable then) {
        Entry e = entry(url, then);
        if (e == null) {
            Minecraft.getInstance().execute(then);
        }
    }

    /** Drops everything (Disconnect). */
    public static void clear() {
        synchronized (CACHE) {
            for (Entry e : CACHE.values()) {
                if (e.texture != null) {
                    RELEASE.add(e.texture);
                }
            }
            CACHE.clear();
        }
    }

    private static @Nullable Entry entry(@Nullable String url, @Nullable Runnable then) {
        if (url == null || url.isEmpty() || !allowed(url)) {
            return null;
        }
        Entry e;
        boolean start = false;
        synchronized (CACHE) {
            e = CACHE.get(url);
            if (e == null) {
                e = new Entry();
                CACHE.put(url, e);
                start = true;
                trim();
            }
            if (then != null) {
                if (e.done) {
                    Minecraft.getInstance().execute(then);
                } else {
                    e.waiting.add(then);
                }
            }
        }
        if (start) {
            Entry loading = e;
            LOADER.execute(() -> load(url, loading));
        }
        return e;
    }

    private static void trim() {
        Iterator<Map.Entry<String, Entry>> it = CACHE.entrySet().iterator();
        while (CACHE.size() > MAX && it.hasNext()) {
            Entry old = it.next().getValue();
            if (old.texture != null) {
                RELEASE.add(old.texture);
            }
            it.remove();
        }
    }

    private static void releaseEvicted() {
        List<Texture> release;
        synchronized (CACHE) {
            if (RELEASE.isEmpty()) {
                return;
            }
            release = new ArrayList<>(RELEASE);
            RELEASE.clear();
        }
        for (Texture t : release) {
            t.release();
        }
    }

    /** Spotify's image hosts over HTTPS (or the stand-in's, when one is set). */
    static boolean allowed(String url) {
        if (url.startsWith("demo:")) {
            return true;
        }
        try {
            URI u = URI.create(url);
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            if ("https".equals(u.getScheme()) && (host.endsWith(".scdn.co") || host.endsWith(".spotifycdn.com"))) {
                return true;
            }
            SpotifyEndpoints ends = SpotifyEndpoints.standard();
            return ends.standIn() && url.startsWith(URI.create(ends.api()).resolve("/").toString());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static void load(String url, Entry e) {
        try {
            BufferedImage image = url.startsWith("demo:") ? demo(url) : fetch(url);
            if (image != null) {
                e.palette = colours(image);
                e.image = image;
            }
        } catch (IOException | RuntimeException ignored) {
            // no art: surfaces draw a plain tile
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } finally {
            List<Runnable> then;
            synchronized (CACHE) {
                e.done = true;
                then = new ArrayList<>(e.waiting);
                e.waiting.clear();
            }
            for (Runnable r : then) {
                Minecraft.getInstance().execute(r);
            }
        }
    }

    private static @Nullable BufferedImage fetch(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET().build();
        HttpResponse<byte[]> response = HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200 || response.body().length > 4_000_000) {
            return null;
        }
        return ImageIO.read(new ByteArrayInputStream(response.body()));
    }

    /** {@code demo:#3d5a80:#5c4d8a}: a diagonal gradient, 300 px. */
    static BufferedImage demo(String url) {
        String[] parts = url.substring(5).split(":");
        Color a = Color.decode(parts.length > 0 ? parts[0] : "#3d5a80");
        Color b = Color.decode(parts.length > 1 ? parts[1] : parts[0]);
        BufferedImage image = new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new GradientPaint(0, 0, a, 300, 300, b));
        g.fillRect(0, 0, 300, 300);
        g.dispose();
        return image;
    }

    /** Three colours from the art: the average of the whole image, of its upper-left and of its lower-right half. */
    static int[] colours(BufferedImage image) {
        int w = image.getWidth(), h = image.getHeight();
        long[][] sums = new long[3][4];
        int step = Math.max(1, Math.min(w, h) / 24);
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                int argb = image.getRGB(x, y);
                int r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
                int part = x * h + y * w < w * h ? 1 : 2;
                for (int i : new int[]{0, part}) {
                    sums[i][0] += r;
                    sums[i][1] += g;
                    sums[i][2] += b;
                    sums[i][3]++;
                }
            }
        }
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) {
            long n = Math.max(1, sums[i][3]);
            out[i] = 0xFF000000 | (int) (sums[i][0] / n) << 16 | (int) (sums[i][1] / n) << 8 | (int) (sums[i][2] / n);
        }
        if (sums[1][3] == 0) {
            out[1] = out[0];
        }
        if (sums[2][3] == 0) {
            out[2] = out[0];
        }
        return out;
    }
}
