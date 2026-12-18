package com.mentalfrostbyte.mixin.b5chat;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mentalfrostbyte.jello.module.impl.misc.b5chat.ChatLinks;
import com.mentalfrostbyte.jello.module.impl.misc.b5chat.ChatTabs;
import com.mentalfrostbyte.jello.module.impl.misc.b5chat.ChatView;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/**
 * Chat Tabs and Coord Guard (lane b5-modules-a, board 05). The history ({@code allMessages}) is left as it is: only the
 * visible lines are filtered by the open tab, search and mutes, and new lines are counted as unread on other tabs.
 * Coordinates become links (or dots while streaming) as a line arrives. Holding the peek key draws the chat as if it
 * were open. Works beside ChatTweaks' {@code ChatComponentChatMixin}, which rewrites the same line and lifts the caps.
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentTabsMixin implements ChatView {
    @Shadow
    @Final
    private List<GuiMessage.Line> trimmedMessages;

    @Shadow
    @Final
    private List<GuiMessage> allMessages;

    @Shadow
    private int chatScrollbarPos;

    @Shadow
    private void refreshTrimmedMessages() {
    }

    @Shadow
    public abstract int getLinesPerPage();

    @Override
    public void sigma$refresh() {
        this.refreshTrimmedMessages();
    }

    @Override
    public List<GuiMessage> sigma$history() {
        return this.allMessages;
    }

    @Override
    public int sigma$shownLines() {
        return Math.max(0, Math.min(this.trimmedMessages.size() - this.chatScrollbarPos, this.getLinesPerPage()));
    }

    @ModifyVariable(
            method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD"), argsOnly = true
    )
    private Component sigma$coordinateLinks(Component message) {
        return ChatLinks.rewrite(message);
    }

    @WrapWithCondition(
            method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;addMessageToDisplayQueue(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V")
    )
    private boolean sigma$showNewLine(ChatComponent chat, GuiMessage message) {
        return ChatTabs.arrived(message);
    }

    @WrapWithCondition(
            method = "refreshTrimmedMessages",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;addMessageToDisplayQueue(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V")
    )
    private boolean sigma$showOldLine(ChatComponent chat, GuiMessage message) {
        return ChatTabs.visible(message);
    }

    @ModifyVariable(
            method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;ILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
            at = @At("HEAD"), argsOnly = true
    )
    private ChatComponent.DisplayMode sigma$peek(ChatComponent.DisplayMode mode) {
        return mode == ChatComponent.DisplayMode.BACKGROUND && ChatTabs.peeking() ? ChatComponent.DisplayMode.FOREGROUND : mode;
    }
}
