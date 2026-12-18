package com.mentalfrostbyte.mixin.b5chat;

import com.mentalfrostbyte.jello.module.impl.misc.b5chat.ChatSender;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells {@link ChatSender} where the line vanilla is adding comes from: each of 26.4's three ways in passes its source
 * on to the private {@code addMessage}, where Chat rewrites the line.
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentSourceMixin {
    @Inject(method = "addPlayerMessage", at = @At("HEAD"))
    private void sigma$fromPlayer(CallbackInfo ci) {
        ChatSender.adding(GuiMessageSource.PLAYER);
    }

    @Inject(method = "addServerSystemMessage", at = @At("HEAD"))
    private void sigma$fromServer(CallbackInfo ci) {
        ChatSender.adding(GuiMessageSource.SYSTEM_SERVER);
    }

    @Inject(method = "addClientSystemMessage", at = @At("HEAD"))
    private void sigma$fromClient(CallbackInfo ci) {
        ChatSender.adding(GuiMessageSource.SYSTEM_CLIENT);
    }

    @Inject(method = {"addPlayerMessage", "addServerSystemMessage", "addClientSystemMessage"}, at = @At("RETURN"))
    private void sigma$added(CallbackInfo ci) {
        ChatSender.adding(null);
    }
}
