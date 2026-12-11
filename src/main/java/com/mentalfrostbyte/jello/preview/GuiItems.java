package com.mentalfrostbyte.jello.preview;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.joml.Matrix3x2fStack;
import org.joml.Vector2f;

/**
 * Item and map drawing at Sigma coordinates, through the 26.x {@link GuiGraphicsExtractor} (the compat layer's
 * {@code RenderUtil.drawItem} is still a no-op, lane B). Sigma units are window pixels, as in every compat frame;
 * one 26.x GUI unit is {@link #sigmaPerGui()} of them.
 * <p>
 * Items go straight into the graphics' {@code GuiRenderState}, which stacks every element above whatever it
 * intersects that was submitted earlier. So a Sigma pass that must sit under an item has to be flushed (its frame
 * ended) before the item is drawn, and one that must sit over it starts after.
 */
public final class GuiItems {
    private GuiItems() {
    }

    /** Sigma units (window px) per 26.x GUI unit: {@code guiScale / scaleFactor}. */
    public static float sigmaPerGui() {
        SigmaFrame.updateScaleFactor();
        return (float) Math.max(1, Minecraft.getInstance().getWindow().getGuiScale()) / SigmaFrame.scaleFactor;
    }

    /** The absolute GUI position of a point given in the graphics' current pose, in Sigma units. */
    public static Vector2f toSigma(GuiGraphicsExtractor graphics, float guiX, float guiY) {
        Vector2f position = graphics.pose().transformPosition(guiX, guiY, new Vector2f());
        return position.mul(sigmaPerGui());
    }

    /** Vanilla item icon, durability bar and cooldown (no count: callers draw it in a Jello font) at Sigma coords. */
    public static void item(GuiGraphicsExtractor graphics, ItemStack stack, float x, float y, float size) {
        if (stack.isEmpty()) {
            return;
        }

        float guiPerSigma = 1.0F / sigmaPerGui();
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.identity();
            pose.translate(x * guiPerSigma, y * guiPerSigma);
            float scale = size * guiPerSigma / 16.0F;
            pose.scale(scale, scale);
            graphics.item(stack, 0, 0);
            graphics.itemDecorations(Minecraft.getInstance().font, stack, 0, 0, "");
        } finally {
            pose.popMatrix();
        }
    }

    /** A map image (and its decorations) filling a {@code size} square at Sigma coords. */
    public static void map(GuiGraphicsExtractor graphics, MapId id, MapItemSavedData data, float x, float y, float size) {
        Minecraft minecraft = Minecraft.getInstance();
        MapRenderState state = new MapRenderState();
        minecraft.getMapRenderer().extractRenderState(id, data, state);
        float guiPerSigma = 1.0F / sigmaPerGui();
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.identity();
            pose.translate(x * guiPerSigma, y * guiPerSigma);
            float scale = size * guiPerSigma / 128.0F;
            pose.scale(scale, scale);
            graphics.map(state);
        } finally {
            pose.popMatrix();
        }
    }
}
