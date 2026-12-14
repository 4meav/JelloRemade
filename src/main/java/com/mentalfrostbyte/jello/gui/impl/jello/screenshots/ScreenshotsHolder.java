package com.mentalfrostbyte.jello.gui.impl.jello.screenshots;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Vanilla stand-in for the Screenshots manager, mapped to {@link ScreenshotsScreen} in GuiManager's Jello table. */
public class ScreenshotsHolder extends Screen {
    public ScreenshotsHolder(Component title) {
        super(title);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
