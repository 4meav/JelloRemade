package com.mentalfrostbyte.jello.atlas.hud.party;

import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudTextures;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Player faces for the party markers: the skin's face and hat layer, or a small made-up face while there is none. */
public final class Heads {
    private static final Map<UUID, Ui6Texture> STAND_INS = new HashMap<>();

    private Heads() {
    }

    /** The face for a player with no skin in the tab list; the party feed gives the one its other screens draw. */
    public static void preset(UUID uuid, BufferedImage face) {
        Ui6Texture old = STAND_INS.put(uuid, Ui6Texture.of("atlashud face", face));
        if (old != null) {
            old.release();
        }
    }

    /**
     * Draws the face in the square (x, y, size), clipped to {@code radius}. Uses the painter's mask: a caller that had
     * one set sets it again afterwards.
     */
    public static void draw(HudPainter painter, UUID uuid, float x, float y, float size, float radius) {
        painter.mask(x, y, size, size, radius);
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(uuid);
        if (info != null) {
            Identifier skin = info.getSkin().body().texturePath();
            AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(skin);
            float[] xy = {x, y, x + size, y, x + size, y + size, x, y + size};
            // face (8,8)-(16,16) and hat (40,8)-(48,16) of the 64 x 64 skin
            painter.image(texture.getTextureView(), HudTextures.nearest(), xy, quad(8, 8), 0xFFFFFFFF);
            painter.image(texture.getTextureView(), HudTextures.nearest(), xy, quad(40, 8), 0xFFFFFFFF);
        } else {
            Ui6Texture face = STAND_INS.computeIfAbsent(uuid, Heads::standIn);
            if (face.view() != null) {
                painter.image(face.view(), HudTextures.nearest(), new float[]{x, y, x + size, y, x + size, y + size, x, y + size},
                        new float[]{0, 0, 1, 0, 1, 1, 0, 1}, 0xFFFFFFFF);
            }
        }
        painter.noMask();
    }

    /** Draws the face in the square (x, y, size), rounded by {@code radius}, on a plain canvas (the 1.16 compass). */
    public static void draw(Ui6Canvas canvas, UUID uuid, float x, float y, float size, float radius, int tint) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(uuid);
        if (info != null) {
            Identifier skin = info.getSkin().body().texturePath();
            AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(skin);
            // face (8,8)-(16,16) and hat (40,8)-(48,16) of the 64 x 64 skin
            canvas.texture(texture.getTextureView(), HudTextures.nearest(), 8 / 64.0F, 8 / 64.0F, 16 / 64.0F, 16 / 64.0F,
                    x, y, size, size, radius, tint);
            canvas.texture(texture.getTextureView(), HudTextures.nearest(), 40 / 64.0F, 8 / 64.0F, 48 / 64.0F, 16 / 64.0F,
                    x, y, size, size, radius, tint);
        } else {
            Ui6Texture face = STAND_INS.computeIfAbsent(uuid, Heads::standIn);
            if (face.view() != null) {
                canvas.texture(face.view(), HudTextures.nearest(), 0.0F, 0.0F, 1.0F, 1.0F, x, y, size, size, radius, tint);
            }
        }
    }

    private static float[] quad(int u, int v) {
        float u0 = u / 64.0F, v0 = v / 64.0F, u1 = (u + 8) / 64.0F, v1 = (v + 8) / 64.0F;
        return new float[]{u0, v0, u1, v0, u1, v1, u0, v1};
    }

    private static Ui6Texture standIn(UUID uuid) {
        Random random = new Random(uuid.getLeastSignificantBits() * 31 + uuid.getMostSignificantBits());
        int[] skins = {0xFFC69474, 0xFFB57B5B, 0xFF8D5B3E, 0xFFDBAB8B};
        int[] hairs = {0xFF3A2414, 0xFF1D1A18, 0xFF7A4B22, 0xFFB98A45};
        int skin = skins[random.nextInt(skins.length)];
        int hair = hairs[random.nextInt(hairs.length)];
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                boolean top = y < 2 || y == 2 && (x < 1 || x > 6);
                image.setRGB(x, y, top ? hair : skin);
            }
        }
        image.setRGB(1, 4, 0xFFFFFFFF);
        image.setRGB(2, 4, 0xFF3B5DA8);
        image.setRGB(5, 4, 0xFF3B5DA8);
        image.setRGB(6, 4, 0xFFFFFFFF);
        image.setRGB(3, 6, 0xFF7C4A3A);
        image.setRGB(4, 6, 0xFF7C4A3A);
        return Ui6Texture.of("atlashud face", image);
    }
}
