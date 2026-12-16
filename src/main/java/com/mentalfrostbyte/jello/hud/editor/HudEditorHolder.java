package com.mentalfrostbyte.jello.hud.editor;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Vanilla stand-in that {@code GuiManager} replaces with {@link Ui6HudEditorScreen}, as {@code ClickGuiHolder} is for the
 * Click GUI. It makes the editor a {@code KeyManager} screen target named {@link Ui6HudEditorScreen#SCREEN_NAME}.
 */
public class HudEditorHolder extends Screen {

    public HudEditorHolder(Component title) {
        super(title);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
