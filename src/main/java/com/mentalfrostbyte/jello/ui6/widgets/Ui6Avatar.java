package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.Locale;

/** Square-rounded avatars: player heads or initials, with a status dot and overlapping stacks. */
public final class Ui6Avatar {
    /** Used only if both token files lost {@code color.avatar}. */
    private static final int[] FALLBACK = {0xFF3D99F6, 0xFF8B5CF6, 0xFFEC4899, 0xFFF59E0B};

    private Ui6Avatar() {
    }

    private static float radius(float size) {
        return size * Ui6Tokens.size("avatarRounding");
    }

    /**
     * The face of a player skin (with its hat layer), crisp at any size.
     *
     * @param skin the skin texture's id ({@code playerSkin.body().texturePath()})
     */
    public static void head(Ui6Context ui, Identifier skin, float x, float y, float size) {
        Ui6Canvas c = ui.canvas();
        GpuTextureView view = Minecraft.getInstance().getTextureManager().getTexture(skin).getTextureView();
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        c.texture(view, nearest, 8.0F / 64.0F, 8.0F / 64.0F, 16.0F / 64.0F, 16.0F / 64.0F, x, y, size, size, radius(size),
                0xFFFFFFFF);
        c.texture(view, nearest, 40.0F / 64.0F, 8.0F / 64.0F, 48.0F / 64.0F, 16.0F / 64.0F, x, y, size, size, radius(size),
                0xFFFFFFFF);
    }

    /** A coloured tile with the name's first letter; the colour follows the name. */
    public static void initials(Ui6Context ui, String name, float x, float y, float size) {
        int[] colors = Ui6Tokens.colors("color.avatar", FALLBACK);
        int color = colors[Math.floorMod(name.hashCode(), colors.length)];
        ui.canvas().roundRect(x, y, size, size, radius(size), color);
        String letter = name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
        ui.textMiddle(Ui6Context.medium(), letter, x + size * 0.5F, y + size * 0.5F, size * 0.46F, Ui6Tokens.color("onDark"),
                Ui6Canvas.Align.CENTER);
    }

    /** A status dot on the lower right corner, ringed in the surface colour. Draw it after the avatar. */
    public static void status(Ui6Context ui, float x, float y, float size, int color) {
        float r = Math.max(3.0F, size * 0.14F);
        float cx = x + size - r * 0.6F;
        float cy = y + size - r * 0.6F;
        ui.canvas().circle(cx, cy, r + 1.5F, ui.palette().surface());
        ui.canvas().circle(cx, cy, r, color);
    }

    /** The surface-coloured border that separates overlapping avatars. Draw it before the avatar. */
    public static void border(Ui6Context ui, float x, float y, float size) {
        ui.canvas().roundRect(x - 2.0F, y - 2.0F, size + 4.0F, size + 4.0F, radius(size) + 2.0F, ui.palette().surface());
    }

    /** Where avatar {@code index} of an overlapping stack starts; draw them left to right with {@link #border}. */
    public static float stackX(float x, float size, int index) {
        return x + index * size * 0.72F;
    }
}
