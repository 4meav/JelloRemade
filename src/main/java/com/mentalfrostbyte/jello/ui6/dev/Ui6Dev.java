package com.mentalfrostbyte.jello.ui6.dev;

import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

/**
 * Dev keys of Jello UI 6, active in a development launch or with {@code -Dsigma.devKeys=true} (the same switch as
 * {@code DevKeys}):
 * <ul>
 *     <li>{@code F9}: toggles the UI 6 HUD proof (watermark and coordinates).</li>
 *     <li>{@code F10}: opens the sample screen, or closes it when it is open; with Shift, the widget gallery.</li>
 * </ul>
 * Called first from {@code DevKeys.onKey}, which the keyboard mixin runs at the head of {@code KeyboardHandler.keyPress}.
 */
public final class Ui6Dev {
    private static final boolean ENABLED = FabricLoader.getInstance().isDevelopmentEnvironment() || Boolean.getBoolean("sigma.devKeys");

    private Ui6Dev() {
    }

    /** @return true when the key was used here and vanilla should not see it */
    public static boolean onKey(long handle, int action, KeyEvent event) {
        if (!ENABLED || action != InputConstants.PRESS) {
            return false;
        }

        int key = event.key();
        if (key != InputConstants.KEY_F9 && key != InputConstants.KEY_F10) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        if (handle != mc.getWindow().handle() || mc.gui.overlay() != null) {
            return false;
        }

        Screen screen = mc.gui.screen();
        if (key == InputConstants.KEY_F9) {
            Ui6Hud.toggle();
            return true;
        }

        if (screen instanceof Ui6SampleScreen || screen instanceof Ui6GalleryScreen) {
            mc.gui.setScreen(null);
            return true;
        }

        // Only from the world or the title screen, never on top of another screen the user is using.
        if (screen == null || screen instanceof net.minecraft.client.gui.screens.TitleScreen) {
            mc.gui.setScreen(event.hasShiftDown() ? new Ui6GalleryScreen() : new Ui6SampleScreen());
            return true;
        }

        return false;
    }
}
