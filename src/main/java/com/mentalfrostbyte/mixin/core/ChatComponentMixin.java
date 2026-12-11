package com.mentalfrostbyte.mixin.core;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderChat;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import team.sdhq.eventBus.EventBus;

/**
 * E21 {@link EventRenderChat}: {@code yOffset} (GUI pixels, negative is up) moves the whole chat. It shifts the screen
 * height the chat lays out from, which both drawing and click/hover detection use, so clicks follow the moved lines.
 * Fires once per layout pass instead of once per line (every line used the same offset).
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {

    @ModifyVariable(
            method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0
    )
    private int sigma$renderChat(int screenHeight) {
        if (!EventBus.hasListeners(EventRenderChat.class)) {
            return screenHeight;
        }

        EventRenderChat event = new EventRenderChat();
        EventBus.call(event);
        return screenHeight + event.getYOffset();
    }
}
