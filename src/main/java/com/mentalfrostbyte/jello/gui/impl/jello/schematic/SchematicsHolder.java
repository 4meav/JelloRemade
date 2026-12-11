package com.mentalfrostbyte.jello.gui.impl.jello.schematic;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Vanilla stand-in for the Schematics screen, mapped to {@link SchematicsScreen} in GuiManager's Jello table (as
 * BaritoneHubHolder). Does not pause the game, so the printer and the builder keep working behind it.
 */
public class SchematicsHolder extends Screen {
    public SchematicsHolder(Component title) {
        super(title);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
