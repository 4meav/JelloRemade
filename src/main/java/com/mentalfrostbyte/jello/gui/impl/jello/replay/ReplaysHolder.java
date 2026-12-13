package com.mentalfrostbyte.jello.gui.impl.jello.replay;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Vanilla stand-in for the Replays screen, mapped to {@link ReplaysScreen} in GuiManager's Jello table (as SchematicsHolder). */
public class ReplaysHolder extends Screen {
    public ReplaysHolder(Component title) {
        super(title);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
