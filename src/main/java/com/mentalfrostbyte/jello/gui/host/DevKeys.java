package com.mentalfrostbyte.jello.gui.host;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder;
import com.mentalfrostbyte.jello.ui6.dev.Ui6Dev;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * Development key: right shift opens the Click GUI holder from the title screen (through the screen-replacement
 * hook, so it lands in a {@link SigmaScreenHost}), so the GUI can be tried without a world. In game the real bind
 * (KeyManager, right shift by default) opens it, so this key does nothing there. Never while an overlay is up.
 *
 * <p>Active in a development launch or with {@code -Dsigma.devKeys=true}. {@code -Dsigma.devKeys=false} turns it off in a
 * development launch too, which then shows what a player sees.
 */
public final class DevKeys {
    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("sigma.devKeys",
            String.valueOf(FabricLoader.getInstance().isDevelopmentEnvironment())));

    private DevKeys() {
    }

    /** Whether this is a developer's launch (see the class comment); what only developers see asks this. */
    public static boolean enabled() {
        return ENABLED;
    }

    /** @return true when the key was used here and vanilla should not see it */
    public static boolean onKey(long handle, int action, KeyEvent event) {
        // Jello UI 6 dev keys (F9 HUD proof, F10 sample screen).
        if (Ui6Dev.onKey(handle, action, event)) {
            return true;
        }

        if (!ENABLED || action != InputConstants.PRESS || event.key() != InputConstants.KEY_RSHIFT) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.gui.screen();
        if (handle != mc.getWindow().handle() || mc.gui.overlay() != null || screen == null || !isTitleScreen(screen)) {
            return false;
        }

        // Before a mode is picked there are no modules for the ClickGUI to list.
        if (Client.getInstance().moduleManager == null) {
            return false;
        }

        mc.gui.setScreen(new ClickGuiHolder(Component.literal("Click GUI")));
        return true;
    }

    private static boolean isTitleScreen(Screen screen) {
        return screen instanceof TitleScreen || screen instanceof SigmaScreenHost host && host.getHolder() instanceof TitleScreen;
    }
}
