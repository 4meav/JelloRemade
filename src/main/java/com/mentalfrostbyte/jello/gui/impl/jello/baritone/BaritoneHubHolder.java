package com.mentalfrostbyte.jello.gui.impl.jello.baritone;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Vanilla holder for the Baritone Hub, like {@code MapsHolder}: GuiManager swaps it for
 * {@code baritone.hub.BaritoneHubScreen} once registered (W2-2), so key binds and Spotlight can open the Hub.
 */
public class BaritoneHubHolder extends Screen {
    public BaritoneHubHolder(Component title) {
        super(title);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
