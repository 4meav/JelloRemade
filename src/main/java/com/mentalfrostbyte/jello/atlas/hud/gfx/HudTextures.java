package com.mentalfrostbyte.jello.atlas.hud.gfx;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;

import java.awt.image.BufferedImage;

/** Small textures the Atlas HUD needs. */
public final class HudTextures {
    private static Ui6Texture white;

    private HudTextures() {
    }

    static GpuTextureView white() {
        if (white == null) {
            BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, 0xFFFFFFFF);
            white = Ui6Texture.of("atlashud white", image);
        }
        return white.view();
    }

    /** Nearest filtering, clamped: pixel art (skin faces) and the white texel. */
    public static GpuSampler nearest() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
    }

    /** Bilinear, clamped: the map. */
    public static GpuSampler linear() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }
}
