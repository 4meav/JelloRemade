package com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class BirdHolder extends Screen {

    public BirdHolder(Component title) {
        super(title);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
