package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.data.AtlasIds;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Clear Glass (PvP visuals, cosmetic only): glass, stained glass, tinted glass and panes lose the one-pixel frame
 * of their texture, so neighbouring panes look connected. Models and what is visible do not change: the block atlas
 * region of each glass texture is overwritten with the same texture whose frame pixels copy their inner neighbours
 * (and written back with the originals when the module goes off). It is redone after a resource reload.
 */
public class ClearGlass extends Module {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<String> SPRITES = new ArrayList<>();

    static {
        SPRITES.add("glass");
        SPRITES.add("tinted_glass");
        for (DyeColor color : DyeColor.values()) {
            SPRITES.add(color.getSerializedName() + "_stained_glass");
        }
    }

    /** The module while it is on. */
    public static volatile @Nullable ClearGlass active;

    /** The atlas texture the glass was last written to, to notice resource reloads. */
    private @Nullable GpuTexture appliedTo;
    private boolean failed;

    public ClearGlass() {
        super(ModuleCategory.RENDER, "Clear Glass", "Glass without the inner border");
    }

    @Override
    public void onEnable() {
        active = this;
        this.failed = false;
    }

    @Override
    public void onDisable() {
        active = null;
        if (this.appliedTo != null) {
            GpuTexture atlas = atlasTexture();
            if (atlas == this.appliedTo) {
                this.write(false);
            }

            this.appliedTo = null;
        }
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

        GpuTexture atlas = atlasTexture();
        if (atlas != null && atlas != this.appliedTo) {
            this.write(true);
            this.appliedTo = atlas;
        }
    }

    private static @Nullable GpuTexture atlasTexture() {
        TextureHandle texture = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
        return texture == null ? null : texture.textureView().texture();
    }

    /** Writes every glass texture into the block atlas, with the frame removed or as the original. */
    private void write(boolean clear) {
        // 26.4.1: atlases live in the atlas manager; the texture manager only holds their texture
        TextureAtlas atlas = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        GpuTexture target = atlas.getTexture().texture();
        for (String name : SPRITES) {
            Identifier sprite = Identifier.withDefaultNamespace("block/" + name);
            TextureAtlasSprite found = atlas.getSprite(sprite);
            if (!found.contents().name().equals(sprite)) {
                continue;
            }

            Identifier file = Identifier.withDefaultNamespace("textures/block/" + name + ".png");
            try (NativeImage image = load(file)) {
                if (image.getWidth() != found.contents().width() || image.getHeight() != found.contents().height()) {
                    continue;
                }

                if (clear) {
                    removeFrame(image);
                }

                this.writeMips(target, found, image);
            } catch (IOException | RuntimeException e) {
                this.failed = true;
                LOGGER.error("Clear Glass could not rewrite {}", file, e);
                return;
            }
        }
    }

    /** Copies each frame pixel from the nearest inner pixel. */
    private static void removeFrame(NativeImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        if (w < 3 || h < 3) {
            return;
        }

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
                    image.setPixel(x, y, image.getPixel(Math.min(Math.max(x, 1), w - 2), Math.min(Math.max(y, 1), h - 2)));
                }
            }
        }
    }

    /** Writes {@code level0} at the sprite's place in every mip level of the atlas, box filtering down. */
    private void writeMips(GpuTexture atlas, TextureAtlasSprite sprite, NativeImage level0) {
        int atlasWidth = atlas.getWidth(0);
        int paddedX = Math.round(sprite.getU0() * atlasWidth);
        int atlasHeight = atlas.getHeight(0);
        int paddedY = Math.round(sprite.getV0() * atlasHeight);
        NativeImage current = level0;
        try {
            for (int level = 0; level < atlas.getMipLevels(); level++) {
                int x = paddedX >> level;
                int y = paddedY >> level;
                if (current.getWidth() < 1 || current.getHeight() < 1) {
                    break;
                }

                current.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), atlas, level, 0, x, y);
                if (current.getWidth() < 2 || current.getHeight() < 2) {
                    break;
                }

                NativeImage next = halve(current);
                if (current != level0) {
                    current.close();
                }

                current = next;
            }
        } finally {
            if (current != level0) {
                current.close();
            }
        }
    }

    private static NativeImage halve(NativeImage source) {
        int w = source.getWidth() / 2;
        int h = source.getHeight() / 2;
        NativeImage out = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int a = 0;
                int r = 0;
                int g = 0;
                int b = 0;
                for (int i = 0; i < 4; i++) {
                    int p = source.getPixel(x * 2 + (i & 1), y * 2 + (i >> 1));
                    a += p >>> 24;
                    r += p >> 16 & 0xFF;
                    g += p >> 8 & 0xFF;
                    b += p & 0xFF;
                }

                out.setPixel(x, y, (a / 4) << 24 | (r / 4) << 16 | (g / 4) << 8 | b / 4);
            }
        }

        return out;
    }

    private static NativeImage load(Identifier id) throws IOException {
        try (InputStream in = mc.getResourceManager().open(id)) {
            return NativeImage.read(in);
        }
    }
}
