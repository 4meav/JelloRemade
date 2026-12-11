package com.mentalfrostbyte.jello.preview;

import com.mentalfrostbyte.jello.module.impl.gui.InventoryPreview;
import com.mentalfrostbyte.mixin.preview.HudPreviewAccessor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/**
 * The "hotbar tooltip": while vanilla shows the name of a newly selected shulker box above the hotbar
 * ({@code Hud.toolHighlightTimer}), its panel sits above that name and fades out with it. A Fabric HUD element after
 * {@code HELD_ITEM_TOOLTIP}.
 */
public final class HeldPreviewHud {
    /** Vanilla draws the held item name this many GUI units above the bottom (more in creative, no status bars). */
    private static final int NAME_Y = 59;

    private HeldPreviewHud() {
    }

    public static void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        InventoryPreview module = InventoryPreview.active();
        Minecraft minecraft = Minecraft.getInstance();
        if (module == null || !module.on(InventoryPreview.HELD_ITEM) || !module.on(InventoryPreview.SHULKERS)
                || minecraft.player == null) {
            return;
        }

        HudPreviewAccessor hud = (HudPreviewAccessor) minecraft.gui.hud;
        int timer = hud.sigmaPreview$getToolHighlightTimer();
        ItemStack stack = hud.sigmaPreview$getLastToolHighlight();
        if (timer <= 0 || stack == null || !Previews.isShulker(stack)) {
            return;
        }

        PreviewContent content = Previews.shulker(stack);
        if (content == null) {
            return;
        }

        // Vanilla's fade: alpha = timer * 256 / 10, capped at 255.
        float alpha = Math.min(1.0F, timer * 25.6F / 255.0F);
        float sigmaPerGui = GuiItems.sigmaPerGui();
        PreviewPanel.Size size = PreviewPanel.size(content);
        int nameY = graphics.guiHeight() - NAME_Y - (minecraft.gameMode != null && !minecraft.gameMode.canHurtPlayer() ? -14 : 0);
        float x = graphics.guiWidth() * sigmaPerGui / 2.0F - size.width() / 2.0F;
        float y = (nameY - 4) * sigmaPerGui - size.height() - 4.0F;
        PreviewPanel.drawPanel(graphics, content, x, y, alpha);
    }
}
