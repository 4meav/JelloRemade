package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiHooks;
import net.fabricmc.api.ClientModInitializer;

/**
 * Puts Tell Jello's box in the Jello AI Hub's title row, its page in Jello AI Settings and Build a module in the Hub's
 * list when the game starts, and lets {@link TellJello#openWith} open the box.
 */
public final class TellClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        AiHooks.setHubBox(TellBox.get());
        AiHooks.setSettingsPage(TellSettingsPage.get());
        AiHooks.setBuildModule(() -> BuildScreen.open(null));
        TellJello.setOpener(TellBox::openWith);
    }
}
