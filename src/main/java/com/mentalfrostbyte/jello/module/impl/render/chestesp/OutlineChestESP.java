package com.mentalfrostbyte.jello.module.impl.render.chestesp;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.ChestESP;
import com.mentalfrostbyte.jello.module.impl.render.jello.esp.util.Class2329;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.PendingRender;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.BlockEntityTracker;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import net.minecraft.world.level.block.entity.BlockEntity;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * StorageESP "Outline" (old OutlineChestESP, the default mode): only the outer half of a 3 px wire at α .7, cut by
 * the box's own silhouette. 1.16 used the stencil; lane B's world-mode mask emulation (R3) replaces it: the filled
 * boxes write the mask, the wires draw where mask != 1.
 */
@InDevelopment
public class OutlineChestESP extends Module {
    public OutlineChestESP() {
        super(ModuleCategory.RENDER, "Outline", "Draws a line arround chests");
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player != null && mc.level != null) {
            this.setupState();
            RenderUtil.method11476();
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            this.drawBoxes(false);
            PendingRender.method11477(Class2329.field15941);
            GL11.glLineWidth(3.0F);
            RenderSystem116.alphaFunc(518, 0.0F);
            RenderSystem116.enableAlphaTest();
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 0.1F);
            GL11.glEnable(GL11.GL_BLEND);
            this.drawBoxes(true);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            RenderUtil.method11478();
            this.restoreState();
        }
    }

    /** Old method16964: {@code wire} false = mask pass, true = outline pass. */
    private void drawBoxes(boolean wire) {
        ChestESP parent = (ChestESP) this.access();
        for (BlockEntity blockEntity : BlockEntityTracker.loaded()) {
            if (blockEntity.getLevel() != mc.level || blockEntity.isRemoved()) {
                continue;
            }
            int baseColor = parent.colorFor(blockEntity);
            if (baseColor == 0) {
                continue;
            }
            BoundingBox box = BoxChestESP.boxOf(blockEntity);
            if (box == null) {
                continue;
            }
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            if (wire) {
                PendingRender.renderWireframeBox(box, 3.0F, RenderUtil2.applyAlpha(baseColor, 0.7F));
            } else {
                PendingRender.render3DColoredBox(box, ClientColors.LIGHT_GREYISH_BLUE.getColor());
            }
            GL11.glDisable(GL11.GL_BLEND);
        }
    }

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
