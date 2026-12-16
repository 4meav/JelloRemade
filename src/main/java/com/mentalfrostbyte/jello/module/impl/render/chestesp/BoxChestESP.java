package com.mentalfrostbyte.jello.module.impl.render.chestesp;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.ChestESP;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.BlockEntityTracker;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.world.PositionUtil;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * ChestESP "Box" (old BoxChestESP): a filled box at α .14 plus a 2 px wire in the same colour, through walls.
 * Ported verbatim on lane B's world mode (R1, R2).
 */
public class BoxChestESP extends Module {
    public BoxChestESP() {
        super(ModuleCategory.RENDER, "Box", "Draws a box where chests are");
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player != null && mc.level != null) {
            this.renderBoxes();
        }
    }

    private void renderBoxes() {
        ChestESP parent = (ChestESP) this.access();
        try (Ui6World world = Ui6World.begin()) {
            world.lineWidth(2.0F);
            for (BlockEntity blockEntity : BlockEntityTracker.loaded()) {
                if (blockEntity.getLevel() != mc.level || blockEntity.isRemoved()) {
                    continue;
                }
                int baseColor = parent.colorFor(blockEntity);
                if (baseColor == 0) {
                    continue;
                }
                AABB box = boxOf(blockEntity);
                if (box == null) {
                    continue;
                }
                int color = RenderUtil2.applyAlpha(baseColor, 0.14F);
                world.box(box, color);
                world.wireBox(box, color);
            }
        }
    }

    /** The block's outline shape bounds, camera-relative (old: {@code getShape(...).getBoundingBox().offset(rel)}). */
    public static AABB boxOf(BlockEntity blockEntity) {
        VoxelShape shape = blockEntity.getBlockState().getShape(mc.level, blockEntity.getBlockPos());
        if (shape.isEmpty()) {
            return null;
        }
        PositionUtil.Vector3d rel = PositionUtil.getRelativePosition(blockEntity.getBlockPos());
        return shape.bounds().move(rel.x, rel.y, rel.z);
    }
}
