package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.resources.Identifier;

/**
 * The name tags and toasts over the game. With a screen open the toasts are drawn over the screen instead, and their
 * buttons work there (the chat screen, or the friends list).
 */
public final class NetworkOverlay {
    private static final Ui6Anim ANIM = new Ui6Anim();
    private static final Ui6Input INPUT = new Ui6Input();
    private static boolean pressed;

    private NetworkOverlay() {
    }

    public static void register() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sigma", "network_overlay"), NetworkOverlay::hud);
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            ScreenEvents.afterExtract(screen).register(NetworkOverlay::overScreen);
            ScreenMouseEvents.allowMouseClick(screen).register((open, event) -> !press(event));
            ScreenMouseEvents.allowMouseRelease(screen).register((open, event) -> !release(event));
        });
    }

    private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.gui.screen();
        if (!NetworkEntry.active() || mc.level == null || HudState.isHudHidden()) {
            PlayerTags.clear();
            return;
        }

        try (Ui6Canvas c = new Ui6Canvas(graphics)) {
            if (!c.isEnabled()) {
                return;
            }

            NetStyle.Ui ui = new NetStyle.Ui(c, null, ANIM);
            if (screen == null || screen instanceof ChatScreen) {
                PlayerTags.draw(ui, mc, delta);
            } else {
                PlayerTags.clear();
            }

            if (screen == null) {
                Toasts.draw(ui, c.rootWidth() - 16.0F, 16.0F);
            }
        }
    }

    private static void overScreen(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tick) {
        if (!NetworkEntry.active() || Toasts.isEmpty()) {
            return;
        }

        INPUT.beginFrame(Ui6Scale.mouseX(), Ui6Scale.mouseY());
        try (Ui6Canvas c = new Ui6Canvas(graphics)) {
            if (c.isEnabled()) {
                // Left of the friends list, which fills the right edge.
                float right = screen instanceof FriendsScreen ? c.rootWidth() - 456.0F : c.rootWidth() - 16.0F;
                Toasts.draw(new NetStyle.Ui(c, INPUT, ANIM), right, 16.0F);
            }
        }
    }

    private static boolean press(MouseButtonEvent event) {
        if (event.button() != 0 || !NetworkEntry.active() || !Toasts.covers(Ui6Scale.mouseX(), Ui6Scale.mouseY())) {
            return false;
        }

        INPUT.mouseDown();
        pressed = true;
        return true;
    }

    private static boolean release(MouseButtonEvent event) {
        if (event.button() != 0 || !pressed) {
            return false;
        }

        INPUT.mouseUp();
        pressed = false;
        return true;
    }
}
