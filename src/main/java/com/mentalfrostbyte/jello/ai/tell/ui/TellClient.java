package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiHooks;
import net.fabricmc.api.ClientModInitializer;

/** Puts Tell Jello's box in the Jello AI Hub's title row, and its page in Jello AI Settings, when the game starts. */
public final class TellClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        AiHooks.setHubBox(TellBox.get());
        AiHooks.setSettingsPage(TellSettingsPage.get());
    }
}
