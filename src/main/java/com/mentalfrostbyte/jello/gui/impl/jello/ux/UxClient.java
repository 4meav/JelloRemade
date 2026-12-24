package com.mentalfrostbyte.jello.gui.impl.jello.ux;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import com.mentalfrostbyte.compat.MouseCompat;
import com.mentalfrostbyte.compat.ScreenCompat;

/**
 * Lane UX's Fabric client entrypoint (one line in fabric.mod.json, see docs/ux-patches). Uses only Fabric API events:
 * the client tick drives {@link UxRuntime}; chat screens forward clicks to the status pill's buttons.
 */
public final class UxClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(UxRuntime::tick);
        com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub.register();
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (screen instanceof ChatScreen) {
                ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> !UxRuntime.jelloReady() || !StatusPill.INSTANCE.click(mouseX(mc), mouseY(mc)));
                ScreenCompat.afterExtract(screen).register((s, graphics, mx, my, delta) -> StatusPill.INSTANCE.setMouse(mouseX(mc), mouseY(mc)));
                ScreenEvents.remove(screen).register(s -> StatusPill.INSTANCE.setMouse(-1, -1));
            }
        });
    }

    /** Cursor in Sigma units (window pixels). */
    static int mouseX(Minecraft mc) {
        int screen = Math.max(1, mc.getWindow().getScreenWidth());
        return (int) (MouseCompat.xpos(mc.mouseHandler) * SigmaFrame.getWindowWidth() / screen);
    }

    static int mouseY(Minecraft mc) {
        int screen = Math.max(1, mc.getWindow().getScreenHeight());
        return (int) (MouseCompat.ypos(mc.mouseHandler) * SigmaFrame.getWindowHeight() / screen);
    }
}
