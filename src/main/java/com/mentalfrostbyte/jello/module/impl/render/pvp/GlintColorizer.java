package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.IOException;
import java.io.InputStream;

/**
 * Glint Colorizer (PvP visuals, cosmetic only): the enchantment glint in another color and at another speed. The
 * glint is a texture the item and armor shaders sample, so the color is applied by writing a tinted copy of the two
 * glint textures into the game's texture objects (and the originals back when the module goes off or the color
 * changes). The speed multiplies the glint's scroll ({@code mixin.pvpvisuals.PvpTextureTransformMixin}).
 */
public class GlintColorizer extends Module {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Identifier[] GLINTS = {ItemFeatureRenderer.ENCHANTED_GLINT_ITEM, ItemFeatureRenderer.ENCHANTED_GLINT_ARMOR};

    /** The module while it is on, for the speed mixin. */
    public static volatile @Nullable GlintColorizer active;

    private final ColorSetting color;
    private final NumberSetting<Float> speed;
    /** The GPU textures the tint was last written to, and its color, to notice resource reloads and setting changes. */
    private final GpuTexture[] applied = new GpuTexture[GLINTS.length];
    private int appliedColor;
    private boolean failed;

    public GlintColorizer() {
        super(ModuleCategory.RENDER, "Glint Colorizer", "Changes the color and speed of the enchantment glint");
        this.registerSetting(this.color = new ColorSetting("Color", "The glint color", 0xFFFF4D8D));
        this.registerSetting(this.speed = new NumberSetting<Float>("Speed", "Glint speed multiplier", 1.0F, 0.0F, 4.0F, 0.1F));
    }

    /** The glint scroll multiplier: the "Speed" setting while the module is on, else 1. */
    public static float speedMultiplier() {
        GlintColorizer module = active;
        return module != null && module.isEnabled() ? module.speed.getCurrentValue() : 1.0F;
    }

    @Override
    public void onEnable() {
        active = this;
        this.failed = false;
    }

    @Override
    public void onDisable() {
        active = null;
        this.restore();
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        active = this;
        if (this.failed) {
            return;
        }

        int rgb = this.color.getCurrentValue() & 0xFFFFFF;
        for (int i = 0; i < GLINTS.length; i++) {
            GpuTexture texture = textureOf(GLINTS[i]);
            if (texture != null && (texture != this.applied[i] || rgb != this.appliedColor)) {
                this.write(i, texture, rgb);
            }
        }

        this.appliedColor = rgb;
    }

    /** Tints glint {@code index} with {@code rgb}, or writes the original back when {@code rgb} is negative. */
    private void write(int index, GpuTexture texture, int rgb) {
        try (NativeImage source = load(GLINTS[index])) {
            if (source.getWidth() != texture.getWidth(0) || source.getHeight() != texture.getHeight(0)) {
                return;
            }

            if (rgb >= 0) {
                int tr = rgb >> 16 & 0xFF;
                int tg = rgb >> 8 & 0xFF;
                int tb = rgb & 0xFF;
                for (int y = 0; y < source.getHeight(); y++) {
                    for (int x = 0; x < source.getWidth(); x++) {
                        int argb = source.getPixel(x, y);
                        int luma = Math.max(argb >> 16 & 0xFF, Math.max(argb >> 8 & 0xFF, argb & 0xFF));
                        int r = tr * luma / 255;
                        int g = tg * luma / 255;
                        int b = tb * luma / 255;
                        source.setPixel(x, y, (argb & 0xFF000000) | r << 16 | g << 8 | b);
                    }
                }
            }

            source.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture);
            this.applied[index] = rgb >= 0 ? texture : null;
        } catch (IOException | RuntimeException e) {
            this.failed = true;
            LOGGER.error("Glint Colorizer could not recolor {}", GLINTS[index], e);
        }
    }

    private void restore() {
        for (int i = 0; i < GLINTS.length; i++) {
            GpuTexture texture = this.applied[i];
            if (texture != null && textureOf(GLINTS[i]) == texture) {
                this.write(i, texture, -1);
            }

            this.applied[i] = null;
        }
    }

    private static @Nullable GpuTexture textureOf(Identifier id) {
        TextureHandle texture = mc.getTextureManager().getTexture(id);
        return texture == null ? null : texture.textureView().texture();
    }

    private static NativeImage load(Identifier id) throws IOException {
        try (InputStream in = mc.getResourceManager().open(id)) {
            return NativeImage.read(in);
        }
    }
}
