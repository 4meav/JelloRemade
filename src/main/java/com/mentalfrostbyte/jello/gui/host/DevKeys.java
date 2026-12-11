package com.mentalfrostbyte.jello.gui.host;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * Temporary development key: right shift opens the Click GUI holder (through the screen-replacement
 * hook, so it lands in a {@link SigmaScreenHost}) in game with no screen open, or from the title screen
 * (so it can be tried without a world). Never while an overlay is up.
 *
 * <p>Active in a development launch or with {@code -Dsigma.devKeys=true}. Remove once the key
 * manager and the ClickGui module are ported and bind the real key.
 */
public final class DevKeys {
    private static final boolean ENABLED = FabricLoader.getInstance().isDevelopmentEnvironment() || Boolean.getBoolean("sigma.devKeys");

    private DevKeys() {
    }

    /** @return true when the key was used here and vanilla should not see it */
    public static boolean onKey(long handle, int action, KeyEvent event) {
        if (!ENABLED || action != InputConstants.PRESS || event.key() != InputConstants.KEY_RSHIFT) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.gui.screen();
        if (handle != mc.getWindow().handle() || mc.gui.overlay() != null || screen != null && !isTitleScreen(screen)) {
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
