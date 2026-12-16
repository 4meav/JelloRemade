package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.services.ProfileResult;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Player faces: the real skin's face and hat layer, fetched from Mojang's texture server, with a plain pixel face in a
 * colour taken from the uuid while it loads or when there is none. Render thread only.
 */
public final class Avatars {
    private static final int SIZE = 128;
    private static final String TEXTURE_HOST = "textures.minecraft.net";
    private static final int[] SKINS = {0xC99A74, 0xF0CFA8, 0xE0B48A, 0xA56F4B, 0x8D5A3B, 0x6F4430};
    private static final int[] HAIR = {0x4A3222, 0xB5532A, 0x1F1F24, 0x2F6F8F, 0xD9A441, 0xC93D5A, 0x7A4FB3, 0xC9C9D1};
    private static final int[] EYES = {0x3B5BDB, 0x2E7D4F, 0x5A3A22, 0x5D6372};

    private static final Map<UUID, Ui6Texture> FACES = new HashMap<>();
    private static final Map<UUID, BufferedImage> IMAGES = new HashMap<>();
    private static final Map<UUID, CompletableFuture<@Nullable BufferedImage>> PENDING = new HashMap<>();
    private static boolean fetching = true;

    private Avatars() {
    }

    /** Mock mode draws the boards' faces and asks Mojang for nothing. */
    public static void useOnlyPlaceholders() {
        fetching = false;
    }

    /** Gives a uuid a fixed placeholder face: the boards' own colours, and one of three hair shapes. */
    public static void preset(UUID uuid, int skin, int hair, int eye, int style) {
        Ui6Texture old = FACES.put(uuid, texture(uuid, face(skin, hair, eye, style)));
        if (old != null) {
            old.release();
        }
    }

    /** The face for code that draws its own: the same image until the real skin arrives. */
    public static BufferedImage image(UUID uuid) {
        texture(uuid);
        return IMAGES.get(uuid);
    }

    private static Ui6Texture texture(UUID uuid, BufferedImage face) {
        IMAGES.put(uuid, face);
        return Ui6Texture.of("jello-network-face", face);
    }

    public static void draw(Ui6Canvas canvas, UUID uuid, float x, float y, float size, float radius, int tint) {
        canvas.image(texture(uuid), x, y, size, size, radius, Ui6Canvas.Fit.STRETCH, tint);
    }

    public static void draw(Ui6Canvas canvas, UUID uuid, float x, float y, float size) {
        draw(canvas, uuid, x, y, size, size * 0.26F, -1);
    }

    private static Ui6Texture texture(UUID uuid) {
        CompletableFuture<@Nullable BufferedImage> pending = PENDING.get(uuid);
        if (pending != null && pending.isDone()) {
            PENDING.remove(uuid);
            BufferedImage real = pending.getNow(null);
            if (real != null) {
                Ui6Texture old = FACES.put(uuid, texture(uuid, real));
                if (old != null) {
                    old.release();
                }
            }
        }

        Ui6Texture face = FACES.get(uuid);
        if (face == null) {
            int hash = uuid.hashCode();
            face = texture(uuid, face(SKINS[Math.floorMod(hash, SKINS.length)],
                    HAIR[Math.floorMod(hash >> 8, HAIR.length)], EYES[Math.floorMod(hash >> 16, EYES.length)],
                    Math.floorMod(hash >> 24, 3)));
            FACES.put(uuid, face);
            if (fetching && uuid.version() == 4) {
                PENDING.put(uuid, CompletableFuture.supplyAsync(() -> fetch(uuid), Util.nonCriticalIoPool()));
            }
        }

        return face;
    }

    /** An 8 x 8 face like the boards', scaled up without smoothing. */
    private static BufferedImage face(int skin, int hair, int eye, int style) {
        BufferedImage small = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        fill(small, 0, 0, 8, 8, 0xFF000000 | skin);
        int h = 0xFF000000 | hair;
        fill(small, 0, 0, 8, 2, h);
        switch (style) {
            case 0 -> {
                fill(small, 0, 2, 2, 1, h);
                fill(small, 6, 2, 2, 1, h);
                fill(small, 0, 3, 1, 2, h);
                fill(small, 7, 3, 1, 2, h);
            }
            case 1 -> {
                fill(small, 0, 2, 4, 1, h);
                fill(small, 7, 2, 1, 2, h);
                fill(small, 0, 3, 1, 3, h);
            }
            default -> {
                fill(small, 0, 2, 1, 1, h);
                fill(small, 3, 2, 2, 1, h);
                fill(small, 7, 2, 1, 1, h);
            }
        }

        fill(small, 1, 4, 2, 1, 0xFFFFFFFF);
        fill(small, 5, 4, 2, 1, 0xFFFFFFFF);
        fill(small, 2, 4, 1, 1, 0xFF000000 | eye);
        fill(small, 5, 4, 1, 1, 0xFF000000 | eye);
        fill(small, 3, 6, 2, 1, shade(skin, 0.72F));
        for (int i = 0; i < 8; i++) {
            small.setRGB(i, 7, shade(small.getRGB(i, 7), 0.92F));
        }

        return upscale(small);
    }

    private static int shade(int color, float factor) {
        int r = Math.round((color >> 16 & 255) * factor);
        int g = Math.round((color >> 8 & 255) * factor);
        int b = Math.round((color & 255) * factor);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static void fill(BufferedImage image, int x, int y, int w, int h, int argb) {
        for (int i = x; i < x + w; i++) {
            for (int j = y; j < y + h; j++) {
                image.setRGB(i, j, argb);
            }
        }
    }

    private static BufferedImage upscale(BufferedImage face) {
        BufferedImage out = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(face, 0, 0, SIZE, SIZE, null);
        g.dispose();
        return out;
    }

    /** The face of the player's current skin, or null. Runs on an I/O thread. */
    private static @Nullable BufferedImage fetch(UUID uuid) {
        Minecraft mc = Minecraft.getInstance();
        try {
            ProfileResult result = mc.services().sessionService().fetchProfile(uuid, true);
            if (result == null) {
                return null;
            }

            MinecraftProfileTexture skin = mc.services().sessionService().getTextures(result.profile()).skin();
            if (skin == null) {
                return null;
            }

            URI url = URI.create(skin.getUrl().replaceFirst("^http:", "https:"));
            if (!"https".equals(url.getScheme()) || !TEXTURE_HOST.equals(url.getHost())) {
                return null;
            }

            HttpURLConnection connection = (HttpURLConnection) url.toURL().openConnection(Proxy.NO_PROXY);
            connection.setConnectTimeout(5_000);
            connection.setReadTimeout(5_000);
            connection.setInstanceFollowRedirects(false);
            BufferedImage sheet;
            try (InputStream in = connection.getInputStream()) {
                sheet = ImageIO.read(in);
            }

            if (sheet == null || sheet.getWidth() < 64) {
                return null;
            }

            BufferedImage face = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = face.createGraphics();
            g.drawImage(sheet.getSubimage(8, 8, 8, 8), 0, 0, null);
            g.drawImage(sheet.getSubimage(40, 8, 8, 8), 0, 0, null);
            g.dispose();
            return upscale(face);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
