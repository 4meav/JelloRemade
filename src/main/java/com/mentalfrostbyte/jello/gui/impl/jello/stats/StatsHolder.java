package com.mentalfrostbyte.jello.gui.impl.jello.stats;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Vanilla stand-in for the Stats dashboard, mapped to {@link StatsScreen} in GuiManager's Jello table (as ReplaysHolder). */
public class StatsHolder extends Screen {
    public StatsHolder(Component title) {
        super(title);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
