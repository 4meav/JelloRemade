package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderBlocks;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * XRay: only the listed blocks render, every face of them, then the chunk meshes are rebuilt.
 * <p>
 * Hooks (lane A, NEEDS.md): {@code EventRenderBlocks} fired from 26.3's {@code ModelBlockRenderer.shouldRenderFace}
 * (vanilla) and from Sodium's face-culling check (compat mixin). Cancel = hide the face, {@code setShouldRenderSide(true)}
 * = force it.
 * <p>
 * Changes from 1.16: the kept blocks are a "Blocks" list (default: every ore, ancient debris and netherite block;
 * the old {@code instanceof OreBlock} test no longer exists and missed ancient debris). {@code loadRenderers()} is
 * {@code levelExtractor.allChanged()} on 26.3. Occlusion culling ({@code Minecraft.smartCull}) is switched off while
 * enabled, otherwise underground sections behind solid ones are never drawn. Fullbright is still forced on, as before.
 * <p>
 * In development: with Fabric API, Indigo builds chunk sections and never reaches lane A's
 * {@code ModelBlockRenderer.shouldRenderFace} hook, so EventRenderBlocks does not fire. Verified working with the hook at
 * {@code Block.shouldRenderFace}; see the shared note M4-xray-hook.md.
 */
@InDevelopment
public class XRay extends Module {
    public static XRay instance;

    private final BlockListSetting blocks;
    private boolean smartCullBefore = true;

    public XRay() {
        super(ModuleCategory.RENDER, "XRay", "Shows ores");
        this.registerSetting(this.blocks = new BlockListSetting("Blocks", "Blocks that stay visible",
                Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE,
                Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE,
                Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE,
                Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE,
                Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE,
                Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE,
                Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE,
                Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE,
                Blocks.NETHER_QUARTZ_ORE, Blocks.ANCIENT_DEBRIS, Blocks.NETHERITE_BLOCK));
        this.blocks.addObserver(setting -> {
            if (this.isEnabled()) {
                this.reloadChunks();
            }
        });
        instance = this;
    }

    @Override
    public void onEnable() {
        this.smartCullBefore = mc.smartCull;
        mc.smartCull = false;
        this.reloadChunks();
        Module fullbright = Client.getInstance().moduleManager.getModuleByName("Fullbright");
        if (fullbright != null && !fullbright.isEnabled()) {
            fullbright.setState(true);
        }
    }

    @Override
    public void onDisable() {
        mc.smartCull = this.smartCullBefore;
        this.reloadChunks();
    }

    private void reloadChunks() {
        if (mc.level != null) {
            mc.levelExtractor.allChanged();
        }
    }

    /** Fired per block face while chunk meshes are built (render or worker threads): read-only, no allocation. */
    @EventTarget
    public void onRenderBlocks(EventRenderBlocks event) {
        BlockState state = event.getBlockState();
        if (this.blocks.contains(state.getBlock())) {
            event.setShouldRenderSide(true);
        } else {
            event.cancelled = true;
        }
    }
}
