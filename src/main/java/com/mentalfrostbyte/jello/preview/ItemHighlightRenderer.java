package com.mentalfrostbyte.jello.preview;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.module.impl.gui.ItemHighlight;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector2f;

/**
 * Draws {@link ItemHighlight}'s marks under the items: at the start of {@code AbstractContainerScreen.extractSlots}
 * (every container, inventory and creative screen; the pose is already at the screen's {@code leftPos/topPos}) and
 * before each hotbar slot ({@code Hud.extractSlot}). Jello look: a soft {@code shadow.png} glow in the colour behind a
 * rounded fill, or a rounded 1 GUI px outline. One Sigma frame per screen pass, ended before the items are drawn so
 * they stay on top.
 */
public final class ItemHighlightRenderer {
    /** TODO(release-remove): marks drawn so far; lets the dev harness check that highlights showed. */
    public static int marksDrawn;

    private ItemHighlightRenderer() {
    }

    public static void containerSlots(AbstractContainerMenu menu, GuiGraphicsExtractor graphics) {
        ItemHighlight module = ItemHighlight.active();
        if (module == null) {
            return;
        }

        boolean any = false;
        for (Slot slot : menu.slots) {
            if (slot.isActive() && module.matches(slot.getItem())) {
                any = true;
                break;
            }
        }
        if (!any) {
            return;
        }

        float size = 16.0F * GuiItems.sigmaPerGui();
        SigmaFrame.begin(graphics, false);
        try {
            for (Slot slot : menu.slots) {
                if (slot.isActive() && module.matches(slot.getItem())) {
                    Vector2f at = GuiItems.toSigma(graphics, slot.x, slot.y);
                    mark(module, at.x, at.y, size);
                }
            }
        } finally {
            SigmaFrame.end();
        }
    }

    /** A hotbar (or offhand) slot whose item icon is drawn at GUI {@code (x, y)}. */
    public static void hotbarSlot(GuiGraphicsExtractor graphics, int x, int y, ItemStack stack) {
        ItemHighlight module = ItemHighlight.active();
        if (module == null || !module.hotbar() || !module.matches(stack)) {
            return;
        }

        float size = 16.0F * GuiItems.sigmaPerGui();
        Vector2f at = GuiItems.toSigma(graphics, x, y);
        SigmaFrame.begin(graphics, true);
        try {
            mark(module, at.x, at.y, size);
        } finally {
            SigmaFrame.end();
        }
    }

    private static void mark(ItemHighlight module, float x, float y, float size) {
        marksDrawn++;
        int color = module.color() & 0xFFFFFF;
        float unit = GuiItems.sigmaPerGui();
        float radius = Math.max(2.0F, 2.0F * unit);
        GL11.glAlphaFunc(GL11.GL_ALWAYS, 0.0F);
        if (module.outline()) {
            float t = unit;
            int line = RenderUtil2.applyAlpha(color, 0.9F);
            RenderUtil.drawRoundedRect2(x - t + radius, y - t, size + 2 * t - 2 * radius, t, line);
            RenderUtil.drawRoundedRect2(x - t + radius, y + size, size + 2 * t - 2 * radius, t, line);
            RenderUtil.drawRoundedRect2(x - t, y - t + radius, t, size + 2 * t - 2 * radius, line);
            RenderUtil.drawRoundedRect2(x + size, y - t + radius, t, size + 2 * t - 2 * radius, line);
            // Corners: quarter discs filled to the line's outer edge, cut by the inner square so the line looks round.
            RenderUtil.drawFilledArc(x - t + radius, y - t + radius, 180.0F, 270.0F, radius, radius, line);
            RenderUtil.drawFilledArc(x + size + t - radius, y - t + radius, 270.0F, 360.0F, radius, radius, line);
            RenderUtil.drawFilledArc(x + size + t - radius, y + size + t - radius, 0.0F, 90.0F, radius, radius, line);
            RenderUtil.drawFilledArc(x - t + radius, y + size + t - radius, 90.0F, 180.0F, radius, radius, line);
        } else {
            float glow = size * 0.6F;
            RenderUtil.drawImage(x - glow, y - glow, size + glow * 2, size + glow * 2, Resources.shadowPNG,
                    RenderUtil2.applyAlpha(color, 0.55F), true);
            RenderUtil.drawRoundedButton(x - unit, y - unit, size + 2 * unit, size + 2 * unit, radius, RenderUtil2.applyAlpha(color, 0.45F));
        }
    }
}
