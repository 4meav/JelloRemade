package com.mentalfrostbyte.jello.gui.impl.jello.ux;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.dev.UxDevHarness;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.RouteOverlay;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.PillEvents;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.Chains;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.CommandPalette;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.tour.WelcomeTour;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

/**
 * Lane UX wiring, run from the client tick: once the client is up in Jello mode it registers the status pill (C8),
 * the Command Palette screen (the KeyManager bind target "Command Palette"), the pill's event listener, and then
 * ticks the pill, the first-run tour and the env-gated dev harness. Classic and No-addons modes skip all of it.
 */
public final class UxRuntime {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean registered;

    private UxRuntime() {
    }

    public static boolean jelloReady() {
        return registered && UxRender.jello();
    }

    public static void tick(Minecraft mc) {
        try {
            // The harness picks the client mode itself, so it ticks before the client is set up.
            UxDevHarness.tick(mc);
            if (Client.getInstance().moduleManager == null) {
                return;
            }
            if (UxRender.jello()) {
                if (!registered) {
                    registered = true;
                    StatusPill.register();
                    PillEvents.register();
                    RouteOverlay.registerWorld();
                    Chains.register();
                    LOGGER.info("UX: status pill, Command Palette and tour registered");
                }
                // GuiManager rebuilds its screen table on a mode switch; keep our entry in it.
                if (GuiManager.get().method33477(CommandPalette.SCREEN_NAME) == null) {
                    GuiManager.registerReplacement(CommandPalette.PaletteHolder.class, CommandPalette.class, CommandPalette.SCREEN_NAME);
                }
                StatusPill.register();
                StatusPill.tick();
                WelcomeTour.tick(mc);
            }
        } catch (RuntimeException e) {
            LOGGER.error("UX tick failed", e);
        }
    }
}
