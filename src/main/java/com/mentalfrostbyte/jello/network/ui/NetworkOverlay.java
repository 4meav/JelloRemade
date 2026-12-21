package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import com.mentalfrostbyte.compat.HudCompat;

/** The name tags over the game. The toasts are the kit's ({@link Toasts}). */
public final class NetworkOverlay {
    private static final Ui6Anim ANIM = new Ui6Anim();

    private NetworkOverlay() {
    }

    public static void register() {
        // Tags belong to the world: the crosshair, the HUD and the toasts draw over them.
        HudCompat.attachElementBefore(VanillaHudElements.CROSSHAIR,
                Identifier.fromNamespaceAndPath("sigma", "network_overlay"), NetworkOverlay::hud);
    }

    private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.gui.screen();
        if (!NetworkEntry.active() || mc.level == null || HudState.isHudHidden()
                || screen != null && !(screen instanceof ChatScreen)) {
            PlayerTags.clear();
            return;
        }

        if (mc.level.players().size() <= 1) {
            // Only you in the level: no tag or party marker to draw, so no canvas for this frame.
            PlayerTags.clear();
            return;
        }

        try (Ui6Canvas c = new Ui6Canvas(graphics, NetStyle.hudDensity())) {
            if (c.isEnabled()) {
                PlayerTags.draw(new NetStyle.Ui(c, null, ANIM), mc, delta);
            }
        }
    }
}
