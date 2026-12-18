package com.mentalfrostbyte.jello.gui.impl.jello.ai.settings;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Settings › Look and path's still pictures of each Path look and of flying, shipped with the game under
 * {@code assets/sigma/gui/jello/ai/}; each is read once, the first time the page shows it.
 */
final class LookPictures {
    private static final Map<String, Optional<Ui6Texture>> LOADED = new HashMap<>();

    private LookPictures() {
    }

    static @Nullable Ui6Texture get(String name) {
        return LOADED.computeIfAbsent(name, LookPictures::load).orElse(null);
    }

    private static Optional<Ui6Texture> load(String name) {
        try (InputStream in = LookPictures.class.getResourceAsStream("/assets/sigma/gui/jello/ai/" + name + ".jpg")) {
            BufferedImage image = in == null ? null : ImageIO.read(in);
            return image == null ? Optional.empty() : Optional.of(Ui6Texture.of("ai " + name, image));
        } catch (Exception exception) {
            return Optional.empty();
        }
    }
}
