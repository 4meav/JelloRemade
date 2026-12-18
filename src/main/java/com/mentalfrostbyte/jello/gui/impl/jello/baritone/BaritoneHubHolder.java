package com.mentalfrostbyte.jello.gui.impl.jello.baritone;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Vanilla holder for the Hub, like {@code MapsHolder}, so key binds and Spotlight can open it. Since beta 5 GuiManager
 * swaps it for the Jello AI Hub ({@code AiScreens.swap}) before its old {@code BaritoneHubScreen} mapping is reached.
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
