package com.mentalfrostbyte.jello.module.impl.render.chestesp;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.ChestESP;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.PendingRender;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.BlockEntityTracker;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import com.mentalfrostbyte.jello.util.game.world.PositionUtil;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * StorageESP "Box" (old BoxChestESP): a filled box at α .14 plus a 2 px wire in the same colour, through walls.
 * Ported verbatim on lane B's world mode (R1, R2).
 */
@InDevelopment
public class BoxChestESP extends Module {
    public BoxChestESP() {
        super(ModuleCategory.RENDER, "Box", "Draws a box where chests are");
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player != null && mc.level != null) {
            this.setupState();
            this.renderBoxes();
            this.restoreState();
        }
    }

    private void renderBoxes() {
        ChestESP parent = (ChestESP) this.access();
        for (BlockEntity blockEntity : BlockEntityTracker.loaded()) {
            if (blockEntity.getLevel() != mc.level || blockEntity.isRemoved()) {
                continue;
            }
            int baseColor = parent.colorFor(blockEntity);
            if (baseColor == 0) {
                continue;
            }
            BoundingBox box = boxOf(blockEntity);
            if (box == null) {
                continue;
            }
            int color = RenderUtil2.applyAlpha(baseColor, 0.14F);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glAlphaFunc(519, 0.0F);
            PendingRender.render3DColoredBox(box, color);
            PendingRender.renderWireframeBox(box, 2.0F, color);
            GL11.glDisable(GL11.GL_BLEND);
        }
    }

    /** The block's outline shape bounds, camera-relative (old: {@code getShape(...).getBoundingBox().offset(rel)}). */
    public static BoundingBox boxOf(BlockEntity blockEntity) {
        VoxelShape shape = blockEntity.getBlockState().getShape(mc.level, blockEntity.getBlockPos());
        if (shape.isEmpty()) {
            return null;
        }
        PositionUtil.Vector3d rel = PositionUtil.getRelativePosition(blockEntity.getBlockPos());
        AABB bounds = shape.bounds().move(rel.x, rel.y, rel.z);
        return new BoundingBox(bounds);
    }

    /** Old prepareRenderSettings (lighting / point / lightmap calls are no-ops in world mode). */
    private void setupState() {
        GL11.glLineWidth(3.0F);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void restoreState() {
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }
}
