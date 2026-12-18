package com.mentalfrostbyte.mixin.b5chat;

import com.mentalfrostbyte.jello.module.impl.misc.b5chat.ChatSender;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.time.Instant;

/** Tells {@link ChatSender} who sent the signed chat message vanilla is showing, while it adds it to the chat. */
@Mixin(ChatListener.class)
public abstract class ChatListenerSenderMixin {
    @Inject(method = "showMessageToPlayer", at = @At("HEAD"))
    private void sigma$signedBy(ChatType.Bound bound, PlayerChatMessage message, Component decorated, GameProfile sender,
            boolean onlyShowSecureChat, Instant received, CallbackInfoReturnable<Boolean> cir) {
        ChatSender.signedBy(message.sender());
    }

    @Inject(method = "showMessageToPlayer", at = @At("RETURN"))
    private void sigma$shown(ChatType.Bound bound, PlayerChatMessage message, Component decorated, GameProfile sender,
            boolean onlyShowSecureChat, Instant received, CallbackInfoReturnable<Boolean> cir) {
        ChatSender.signedBy(null);
    }
}
