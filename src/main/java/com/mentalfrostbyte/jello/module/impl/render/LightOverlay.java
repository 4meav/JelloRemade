package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.PendingRender;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * LightOverlay (new P1 parity module, no upstream code). Marks every block within range where a hostile mob can
 * spawn: block light 0, a spawn-valid floor (sturdy top, not glass, leaves, ...) and a non-solid, non-fluid space.
 * Red when sky light is also 0 (spawns at any time), yellow when only at night.
 * <p>
 * Look follows the other world modules: 2 px smooth lines through walls in "Cross" (an X on the floor), or the
 * StorageESP Box style (α .14 fill and a wire) in "Box". Scanned on the client thread every {@link #SCAN_INTERVAL}
 * ticks; nothing is read off-thread.
 */
@InDevelopment
public class LightOverlay extends Module {
    private static final int SCAN_INTERVAL = 10;
    private static final double LIFT = 0.02;

    private final NumberSetting<Integer> range;
    private final ModeSetting mode;
    private final ColorSetting alwaysColor;
    private final ColorSetting nightColor;
    private final List<Spot> spots = new ArrayList<>();
    private int ticks = 0;

    private record Spot(BlockPos pos, boolean always) {
    }

    public LightOverlay() {
        super(ModuleCategory.RENDER, "LightOverlay", "Shows the blocks where mobs can spawn");
        this.registerSetting(this.range = new NumberSetting<>("Range", "Horizontal scan range in blocks", 16, 4, 32, 1));
        this.registerSetting(this.mode = new ModeSetting("Mode", "How spawnable blocks are marked", 0, "Cross", "Box"));
        this.registerSetting(this.alwaysColor = new ColorSetting("Always Color", "Mobs can spawn here at any time", 0xFFFF3B3B));
        this.registerSetting(this.nightColor = new ColorSetting("Night Color", "Mobs can spawn here at night", 0xFFFFD23B));
    }

    @Override
    public void onEnable() {
        this.spots.clear();
        this.ticks = 0;
    }

    @Override
    public void onDisable() {
        this.spots.clear();
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.spots.clear();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null || this.ticks++ % SCAN_INTERVAL != 0) {
            return;
        }
        this.spots.clear();
        int r = this.range.getCurrentValue().intValue();
        int vertical = Math.max(4, r / 2);
        BlockPos center = mc.player.blockPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -vertical; dy <= vertical; dy++) {
                    pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (mc.level.isOutsideBuildHeight(pos) || !mc.level.hasChunkAt(pos)) {
                        continue;
                    }
                    BlockState state = mc.level.getBlockState(pos);
                    if (!NaturalSpawner.isValidEmptySpawnBlock(mc.level, pos, state, state.getFluidState(), EntityTypes.ZOMBIE)) {
                        continue;
                    }
                    below.setWithOffset(pos, 0, -1, 0);
                    if (!mc.level.getBlockState(below).isValidSpawn(mc.level, below, EntityTypes.ZOMBIE)) {
                        continue;
                    }
                    if (mc.level.getBrightness(LightLayer.BLOCK, pos) > 0) {
                        continue;
                    }
                    this.spots.add(new Spot(pos.immutable(), mc.level.getBrightness(LightLayer.SKY, pos) == 0));
                }
            }
        }
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (this.spots.isEmpty()) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        boolean cross = this.mode.getCurrentValue().equals("Cross");
        int always = this.alwaysColor.getCurrentValue();
        int night = this.nightColor.getCurrentValue();

        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);

        if (cross) {
            GL11.glLineWidth(2.0F * SigmaFrame.scaleFactor);
            GL11.glBegin(GL11.GL_LINES);
            for (Spot spot : this.spots) {
                int color = spot.always() ? always : night;
                GL11.glColor4f((color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F, 0.8F);
                double x = spot.pos().getX() - cam.x;
                double y = spot.pos().getY() - cam.y + LIFT;
                double z = spot.pos().getZ() - cam.z;
                GL11.glVertex3d(x, y, z);
                GL11.glVertex3d(x + 1.0, y, z + 1.0);
                GL11.glVertex3d(x + 1.0, y, z);
                GL11.glVertex3d(x, y, z + 1.0);
            }
            GL11.glEnd();
        } else {
            for (Spot spot : this.spots) {
                int color = spot.always() ? always : night;
                double x = spot.pos().getX() - cam.x;
                double y = spot.pos().getY() - cam.y;
                double z = spot.pos().getZ() - cam.z;
                BoundingBox box = new BoundingBox(x, y, z, x + 1.0, y + LIFT, z + 1.0);
                PendingRender.render3DColoredBox(box, RenderUtil.applyAlpha(color, 0.14F));
                PendingRender.renderWireframeBox(box, 2.0F, RenderUtil.applyAlpha(color, 0.6F));
            }
        }

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
    }
}
