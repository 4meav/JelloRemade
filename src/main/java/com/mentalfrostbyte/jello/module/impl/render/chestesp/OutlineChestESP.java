package com.mentalfrostbyte.jello.module.impl.render.chestesp;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.ChestESP;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.BlockEntityTracker;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * ChestESP "Outline" (old OutlineChestESP, the default mode): only the outer half of a 3 px wire at α .7, cut by
 * the box's own silhouette. 1.16 used the stencil; the UI 6 world canvas's mask does it here: the filled boxes
 * write the mask, the wires draw outside it.
 */
public class OutlineChestESP extends Module {
    public OutlineChestESP() {
        super(ModuleCategory.RENDER, "Outline", "Draws a line arround chests");
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        try (Ui6World world = Ui6World.begin()) {
            // the filled boxes make the mask; the outlines show outside it (1.16 used the stencil for that)
            world.mask(() -> this.drawBoxes(world, false));
            world.clip(Ui6World.Clip.OUTSIDE_MASK).lineWidth(3.0F);
            this.drawBoxes(world, true);
        }
    }

    /** Old method16964: {@code wire} false = mask pass, true = outline pass. */
    private void drawBoxes(Ui6World world, boolean wire) {
        ChestESP parent = (ChestESP) this.access();
        for (BlockEntity blockEntity : BlockEntityTracker.loaded()) {
            if (blockEntity.getLevel() != mc.level || blockEntity.isRemoved()) {
                continue;
            }
            int baseColor = parent.colorFor(blockEntity);
            if (baseColor == 0) {
                continue;
            }
            AABB box = BoxChestESP.boxOf(blockEntity);
            if (box == null) {
                continue;
            }
            if (wire) {
                world.wireBox(box, RenderUtil2.applyAlpha(baseColor, 0.7F));
            } else {
                world.box(box, -1);
            }
        }
    }
}
