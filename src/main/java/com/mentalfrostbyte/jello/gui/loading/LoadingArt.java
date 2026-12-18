package com.mentalfrostbyte.jello.gui.loading;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * The loading screens' pictures, each made once and kept: the blurred menu art, the server's and the world's icons, and
 * the portal emblems. The emblems come from the game's own block textures (so a resource pack's portal shows), drawn
 * large with their pixels kept square.
 */
final class LoadingArt {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MENU = "assets/sigma/gui/loading/menu-blur.jpg";
    private static final int EMBLEM = 64;

    enum Emblem { NETHER, END, OVERWORLD }

    private static byte @Nullable [] serverBytes;
    private static @Nullable Ui6Texture serverIcon;
    private static @Nullable Ui6Texture serverGrey;
    private static @Nullable Path worldPath;
    private static @Nullable Ui6Texture worldIcon;
    private static @Nullable Ui6Texture unknown;
    private static @Nullable Ui6Texture unknownGrey;
    private static boolean unknownTried;
    private static final Map<Emblem, Optional<Ui6Texture>> EMBLEMS = new EnumMap<>(Emblem.class);
    private static final Map<LoadingLook.Place, Optional<Ui6Texture>> SHADES = new EnumMap<>(LoadingLook.Place.class);

    private LoadingArt() {
    }

    static @Nullable Ui6Texture menu() {
        return Ui6Texture.resource(MENU);
    }

    /** A server's icon from its status ping (a PNG), or the game's "unknown server" picture; {@code grey}: desaturated. */
    static @Nullable Ui6Texture server(byte @Nullable [] bytes, boolean grey) {
        if (bytes == null) {
            return grey ? unknownGrey() : unknown();
        }
        if (serverIcon == null || !Arrays.equals(bytes, serverBytes)) {
            release(serverIcon);
            release(serverGrey);
            serverIcon = null;
            serverGrey = null;
            serverBytes = bytes;
            try {
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
                if (image != null) {
                    serverIcon = Ui6Texture.of("loading/server", image);
                    serverGrey = Ui6Texture.of("loading/server-grey", desaturate(image));
                }
            } catch (IOException e) {
                LOGGER.debug("Unreadable server icon", e);
            }
        }
        Ui6Texture icon = grey ? serverGrey : serverIcon;
        return icon != null ? icon : grey ? unknownGrey() : unknown();
    }

    /** A world's {@code icon.png}, or the "unknown" picture when it has none yet (a new world). */
    static @Nullable Ui6Texture world(@Nullable Path path) {
        if (path == null) {
            return unknown();
        }
        if (!path.equals(worldPath)) {
            release(worldIcon);
            worldIcon = null;
            worldPath = path;
            if (Files.isRegularFile(path)) {
                try (InputStream in = Files.newInputStream(path)) {
                    BufferedImage image = ImageIO.read(in);
                    if (image != null) {
                        worldIcon = Ui6Texture.of("loading/world", image);
                    }
                } catch (IOException e) {
                    LOGGER.debug("Unreadable world icon {}", path, e);
                }
            }
        }
        return worldIcon != null ? worldIcon : unknown();
    }

    private static @Nullable Ui6Texture unknown() {
        if (!unknownTried) {
            unknownTried = true;
            BufferedImage image = read("textures/misc/unknown_server.png");
            unknown = image != null ? Ui6Texture.of("loading/unknown", image) : null;
            unknownGrey = image != null ? Ui6Texture.of("loading/unknown-grey", desaturate(image)) : null;
        }
        return unknown;
    }

    private static @Nullable Ui6Texture unknownGrey() {
        unknown();
        return unknownGrey;
    }

    /** The board's {@code saturate(0.15)}. */
    private static BufferedImage desaturate(BufferedImage image) {
        BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                float luma = 0.2126F * r + 0.7152F * g + 0.0722F * b;
                r = Math.round(luma + (r - luma) * 0.15F);
                g = Math.round(luma + (g - luma) * 0.15F);
                b = Math.round(luma + (b - luma) * 0.15F);
                out.setRGB(x, y, (argb & 0xFF000000) | r << 16 | g << 8 | b);
            }
        }
        return out;
    }

    /**
     * The shade over the backdrop, the boards' CSS gradients drawn once with Java2D at a quarter of 1920 x 1080 and
     * stretched: smooth, and one image to draw.
     */
    static @Nullable Ui6Texture shade(LoadingLook.Place place) {
        return SHADES.computeIfAbsent(place, p -> Optional.of(Ui6Texture.of("loading/shade-" + p.name().toLowerCase(),
                paintShade(p)))).orElse(null);
    }

    private static BufferedImage paintShade(LoadingLook.Place place) {
        int w = 480;
        int h = 270;
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
        g.setComposite(AlphaComposite.Src);
        g.setPaint(switch (place) {
            // linear-gradient(160deg, rgba(8,30,52,.58), rgba(4,16,30,.66))
            case MENU -> linear(w, h, 160.0, new float[]{0.0F, 1.0F}, new Color(8, 30, 52, 148), new Color(4, 16, 30, 168));
            // linear-gradient(160deg, rgba(8,22,34,.62), rgba(3,10,18,.74))
            case WORLD -> linear(w, h, 160.0, new float[]{0.0F, 1.0F}, new Color(8, 22, 34, 158), new Color(3, 10, 18, 189));
            // radial-gradient(ellipse 70% 60% at 50% 40%, rgba(96,16,6,.78), rgba(20,3,1,.95))
            case NETHER -> radial(w, h, new Color(96, 16, 6, 199), new Color(20, 3, 1, 242));
            // radial-gradient(ellipse 70% 60% at 50% 40%, rgba(44,20,84,.78), rgba(4,2,10,.96))
            case END -> radial(w, h, new Color(44, 20, 84, 199), new Color(4, 2, 10, 245));
            // linear-gradient(180deg, rgba(16,52,78,.6) 0%, rgba(10,34,44,.7) 55%, rgba(26,52,36,.78) 100%)
            case OVERWORLD -> linear(w, h, 180.0, new float[]{0.0F, 0.55F, 1.0F}, new Color(16, 52, 78, 153),
                    new Color(10, 34, 44, 179), new Color(26, 52, 36, 199));
        });
        g.fillRect(0, 0, w, h);
        g.dispose();
        return out;
    }

    /** A CSS linear gradient: {@code degrees} clockwise from "to top", the line long enough to reach the corners. */
    private static LinearGradientPaint linear(int w, int h, double degrees, float[] stops, Color... colors) {
        double a = Math.toRadians(degrees);
        double dx = Math.sin(a);
        double dy = -Math.cos(a);
        double half = (Math.abs(w * dx) + Math.abs(h * dy)) / 2.0;
        Point2D from = new Point2D.Double(w / 2.0 - dx * half, h / 2.0 - dy * half);
        Point2D to = new Point2D.Double(w / 2.0 + dx * half, h / 2.0 + dy * half);
        return new LinearGradientPaint(from, to, stops, colors);
    }

    /** {@code radial-gradient(ellipse 70% 60% at 50% 40%, inner, outer)}. */
    private static RadialGradientPaint radial(int w, int h, Color inner, Color outer) {
        double rx = w * 0.7;
        double ry = h * 0.6;
        Point2D centre = new Point2D.Double(w * 0.5, h * 0.4);
        AffineTransform squash = new AffineTransform();
        squash.translate(centre.getX(), centre.getY());
        squash.scale(1.0, ry / rx);
        squash.translate(-centre.getX(), -centre.getY());
        return new RadialGradientPaint(centre, (float) rx, centre, new float[]{0.0F, 1.0F}, new Color[]{inner, outer},
                MultipleGradientPaint.CycleMethod.NO_CYCLE, MultipleGradientPaint.ColorSpaceType.SRGB, squash);
    }

    /** The portal block (or grass, back home) as an emblem, or null when the texture cannot be read. */
    static @Nullable Ui6Texture emblem(Emblem kind) {
        return EMBLEMS.computeIfAbsent(kind, k -> Optional.ofNullable(makeEmblem(k))).orElse(null);
    }

    private static @Nullable Ui6Texture makeEmblem(Emblem kind) {
        BufferedImage tile = switch (kind) {
            // the portal's first animation frame
            case NETHER -> frame(read("textures/block/nether_portal.png"));
            case END -> over(frame(read("textures/block/end_portal_frame_top.png")),
                    frame(read("textures/block/end_portal_frame_eye.png")));
            // grass_block_top is grey in the file; the game tints it by biome, plains here
            case OVERWORLD -> tint(frame(read("textures/block/grass_block_top.png")), 0x79C05A);
        };
        return tile == null ? null : Ui6Texture.of("loading/emblem-" + kind.name().toLowerCase(), square(tile));
    }

    private static @Nullable BufferedImage read(String path) {
        try {
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager()
                    .getResource(Identifier.withDefaultNamespace(path));
            if (resource.isEmpty()) {
                return null;
            }
            try (InputStream in = resource.get().open()) {
                return ImageIO.read(in);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("Unreadable texture {}", path, e);
            return null;
        }
    }

    /** The top square of an animation strip. */
    private static @Nullable BufferedImage frame(@Nullable BufferedImage strip) {
        if (strip == null) {
            return null;
        }
        int size = strip.getWidth();
        return strip.getHeight() > size ? strip.getSubimage(0, 0, size, size) : strip;
    }

    private static @Nullable BufferedImage over(@Nullable BufferedImage base, @Nullable BufferedImage top) {
        if (base == null || top == null) {
            return base;
        }
        BufferedImage out = new BufferedImage(base.getWidth(), base.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        g.drawImage(base, 0, 0, null);
        g.drawImage(top, 0, 0, base.getWidth(), base.getHeight(), null);
        g.dispose();
        return out;
    }

    private static @Nullable BufferedImage tint(@Nullable BufferedImage image, int rgb) {
        if (image == null) {
            return null;
        }
        BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                int r = ((argb >> 16) & 0xFF) * ((rgb >> 16) & 0xFF) / 255;
                int g = ((argb >> 8) & 0xFF) * ((rgb >> 8) & 0xFF) / 255;
                int b = (argb & 0xFF) * (rgb & 0xFF) / 255;
                out.setRGB(x, y, (argb & 0xFF000000) | r << 16 | g << 8 | b);
            }
        }
        return out;
    }

    /** Scaled to the emblem size with square pixels (nearest neighbour), so the canvas' smooth sampling keeps them crisp. */
    private static BufferedImage square(BufferedImage tile) {
        BufferedImage out = new BufferedImage(EMBLEM, EMBLEM, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < EMBLEM; y++) {
            for (int x = 0; x < EMBLEM; x++) {
                out.setRGB(x, y, tile.getRGB(x * tile.getWidth() / EMBLEM, y * tile.getHeight() / EMBLEM));
            }
        }
        return out;
    }

    private static void release(@Nullable Ui6Texture texture) {
        if (texture != null) {
            texture.release();
        }
    }
}
