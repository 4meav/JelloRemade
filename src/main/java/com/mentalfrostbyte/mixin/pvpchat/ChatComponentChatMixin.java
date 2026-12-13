package com.mentalfrostbyte.mixin.pvpchat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.jello.module.impl.misc.hypixel.ChatTweaks;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/**
 * Chat and Toggle Chat (lane PVP-CHAT): rewrites each line before it is stored (timestamps, stacking, highlights,
 * channel abbreviations), lifts the 100-line history cap, and scales the line background opacity. Every hook returns
 * vanilla's value while the modules are off.
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentChatMixin {
    @Shadow
    @Final
    private List<GuiMessage> allMessages;

    @Shadow
    private void refreshTrimmedMessages() {
    }

    @ModifyVariable(
            method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD"), argsOnly = true
    )
    private Component sigma$rewriteLine(Component message) {
        return ChatTweaks.process(message, this.allMessages, this::refreshTrimmedMessages);
    }

    @ModifyConstant(
            method = "addMessageToQueue(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V",
            constant = @Constant(intValue = 100)
    )
    private int sigma$messageLimit(int vanilla) {
        return ChatTweaks.historyLimit(vanilla, false);
    }

    @ModifyConstant(
            method = "addMessageToDisplayQueue(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V",
            constant = @Constant(intValue = 100)
    )
    private int sigma$lineLimit(int vanilla) {
        return ChatTweaks.historyLimit(vanilla, true);
    }

    @ModifyExpressionValue(
            method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
            at = @At(value = "INVOKE", target = "Ljava/lang/Double;floatValue()F", ordinal = 1)
    )
    private float sigma$backgroundOpacity(float vanilla) {
        return ChatTweaks.backgroundOpacity(vanilla);
    }
}
