package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.jello.plugin.PluginManager;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.util.BufferedImageUtil;

/**
 * Plugins' own icons, read once from their jars ({@code fabric.mod.json} "icon", as Fabric's mod list shows it). Loaded
 * on the render thread the first time a page draws one; a plugin without an icon, or with one that does not load, gets
 * the generic puzzle piece.
 */
final class PluginIcons {
    private static final Map<String, Optional<Texture>> ICONS = new HashMap<>();

    private PluginIcons() {
    }

    static @Nullable Texture get(String id) {
        return ICONS.computeIfAbsent(id, PluginIcons::load).orElse(null);
    }

    private static Optional<Texture> load(String id) {
        try {
            Optional<ModContainer> mod = FabricLoader.getInstance().getModContainer(id);
            if (mod.isEmpty()) {
                return Optional.empty();
            }
            Optional<String> icon = mod.get().getMetadata().getIconPath(64);
            if (icon.isEmpty()) {
                return Optional.empty();
            }
            Optional<Path> path = mod.get().findPath(icon.get());
            if (path.isEmpty()) {
                return Optional.empty();
            }
            BufferedImage image;
            try (InputStream in = Files.newInputStream(path.get())) {
                image = ImageIO.read(in);
            }
            return image == null ? Optional.empty() : Optional.of(BufferedImageUtil.getTexture("plugin-icon-" + id, image));
        } catch (Exception | LinkageError exception) {
            PluginManager.LOGGER.warn("Plugin {}: could not load its icon", id, exception);
            return Optional.empty();
        }
    }
}
