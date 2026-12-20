package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderBlocks;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * XRay: only the listed blocks render, every face of them, then the chunk meshes are rebuilt.
 * <p>
 * Hooks (lane A, CR-M4-1): {@code EventRenderBlocks} fired at HEAD of {@code Block.shouldRenderFace}, which both
 * vanilla's and Fabric Indigo's block renderers call, and from Sodium's face-culling check (compat mixin). Cancel = hide the face, {@code setShouldRenderSide(true)}
 * = force it.
 * <p>
 * Changes from 1.16: the kept blocks are a "Blocks" list (default: every ore, ancient debris and netherite block;
 * the old {@code instanceof OreBlock} test no longer exists and missed ancient debris). {@code loadRenderers()} is
 * {@code levelExtractor.allChanged()} on 26.3. While it is on, {@code CameraMixin} has the game draw the chunk sections
 * behind solid ones too. Fullbright is still forced on, as before. The listed blocks draw at full light, without the
 * ambient occlusion and face shading that chunk meshes have baked in ({@link #drawsBright}).
 */
public class XRay extends Module {
    public static XRay instance;
    /** The module while it is on, for the render mixins and the chunk-build worker threads. */
    public static volatile @Nullable XRay active;

    private final BlockListSetting blocks;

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
        active = this;
        this.reloadChunks();
        Module fullbright = Client.getInstance().moduleManager.getModuleByName("Fullbright");
        if (fullbright != null && !fullbright.isEnabled()) {
            fullbright.setState(true);
        }
    }

    @Override
    public void onDisable() {
        active = null;
        this.reloadChunks();
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    private void reloadChunks() {
        if (mc.level != null) {
            mc.levelExtractor.allChanged();
        }
    }

    /** Chunk-build worker threads: true for the listed blocks while XRay is on, which draw at full light, unshaded. */
    public static boolean drawsBright(BlockState state) {
        XRay xray = active;
        return xray != null && xray.blocks.contains(state.getBlock());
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
