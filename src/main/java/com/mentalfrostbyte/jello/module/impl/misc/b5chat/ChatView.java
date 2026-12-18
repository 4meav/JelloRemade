package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.chat.GuiMessage;

import java.util.List;

/** What the b5chat mixins add to vanilla's chat: implemented by {@code ChatComponentTabsMixin}. */
public interface ChatView {
    /** Rebuilds the visible lines from the history (vanilla's {@code refreshTrimmedMessages}). */
    void sigma$refresh();

    /** How many lines the open chat shows now. */
    int sigma$shownLines();

    /** Every line in the chat history, newest first, whatever the open tab shows (vanilla's {@code allMessages}). */
    List<GuiMessage> sigma$history();

    /** The chat screen's input box: implemented by {@code ChatScreenInputAccessor}. */
    interface Input {
        EditBox sigma$input();
    }
}
