package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * The small pictures of Spotlight rows (Studio posters, server icons): decoded off the client thread and kept, least
 * recently shown first out. Call from the render thread only.
 */
public final class Pictures {
    private static final int MAX = 64;
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Jello-SpotlightPictures");
        thread.setDaemon(true);
        return thread;
    });
    /** A null value means "loading" or "nothing there". */
    private static final Map<String, Ui6Texture> LOADED = new LinkedHashMap<>(32, 0.75F, true);

    private Pictures() {
    }

    /** The picture under {@code key}, or null while it loads and when there is none. */
    public static @Nullable Ui6Texture get(String key, Supplier<BufferedImage> load) {
        if (LOADED.containsKey(key)) {
            return LOADED.get(key);
        }

        LOADED.put(key, null);
        LOADER.execute(() -> {
            BufferedImage image = null;
            try {
                image = load.get();
            } catch (RuntimeException ignored) {
                // Shown as missing.
            }

            BufferedImage read = image;
            Minecraft.getInstance().execute(() -> {
                if (read != null) {
                    LOADED.put(key, Ui6Texture.of("spotlight " + key, read));
                    trim();
                }
            });
        });
        return null;
    }

    private static void trim() {
        var entries = LOADED.entrySet().iterator();
        while (LOADED.size() > MAX && entries.hasNext()) {
            Ui6Texture old = entries.next().getValue();
            entries.remove();
            if (old != null) {
                old.release();
            }
        }
    }
}
