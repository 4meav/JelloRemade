package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * VoidESP (new parity module, no upstream code). Marks gaps in the bedrock floor, where a player can fall into the void,
 * and in the Nether's bedrock roof, which lead onto the roof. Vanilla generation always fills the bottom layer
 * (Overworld and Nether) and the Nether's top roof layer (y 127) with bedrock, so any other block there was broken
 * open. The End has no bedrock floor and is not scanned.
 * <p>
 * Drawn through walls (the floor is far below the player) as an α .14 box with a .6 wire. Scanned on the client
 * thread every {@link #SCAN_INTERVAL} ticks, only in loaded chunks.
 */
public class VoidESP extends Module {
    private static final int SCAN_INTERVAL = 20;

    private final NumberSetting<Integer> range;
    private final ColorSetting color;
    private final List<BlockPos> gaps = new ArrayList<>();
    private int ticks = 0;

    public VoidESP() {
        super(ModuleCategory.RENDER, "VoidESP", "Shows holes in the bedrock floor and the Nether roof");
        this.registerSetting(this.range = new NumberSetting<>("Range", "Horizontal scan range in blocks", 32, 8, 64, 1));
        this.registerSetting(this.color = new ColorSetting("Color", "The render color", 0xFFFF3B3B));
    }

    @Override
    public void onEnable() {
        this.gaps.clear();
        this.ticks = 0;
    }

    @Override
    public void onDisable() {
        this.gaps.clear();
    }

    /** The gaps found by the last scan (client thread). */
    public List<BlockPos> gaps() {
        return this.gaps;
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.gaps.clear();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null || this.ticks++ % SCAN_INTERVAL != 0) {
            return;
        }
        this.gaps.clear();
        int[] layers = bedrockLayers(mc.level);
        if (layers.length == 0) {
            return;
        }
        int r = this.range.getCurrentValue().intValue();
        BlockPos center = mc.player.blockPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int y : layers) {
                    pos.set(center.getX() + dx, y, center.getZ() + dz);
                    if (mc.level.hasChunkAt(pos) && !mc.level.getBlockState(pos).is(Blocks.BEDROCK)) {
                        this.gaps.add(pos.immutable());
                    }
                }
            }
        }
    }

    /** The y levels that vanilla always fills with bedrock in this dimension. */
    private static int[] bedrockLayers(ClientLevel level) {
        if (level.dimension() == Level.OVERWORLD) {
            return new int[]{level.getMinY()};
        } else if (level.dimension() == Level.NETHER) {
            return new int[]{level.getMinY(), level.getMinY() + level.dimensionType().logicalHeight() - 1};
        }
        return new int[0];
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (this.gaps.isEmpty()) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        int base = this.color.getCurrentValue();

        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);

        for (BlockPos gap : this.gaps) {
            double x = gap.getX() - cam.x;
            double y = gap.getY() - cam.y;
            double z = gap.getZ() - cam.z;
            BoundingBox box = new BoundingBox(x, y, z, x + 1.0, y + 1.0, z + 1.0);
            RenderUtil.render3DColoredBox(box, RenderUtil.applyAlpha(base, 0.14F));
            RenderUtil.renderWireframeBox(box, 2.0F, RenderUtil.applyAlpha(base, 0.6F));
        }

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
    }
}
