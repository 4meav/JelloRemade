package com.mentalfrostbyte.mixin.b5chat;

import com.mentalfrostbyte.jello.module.impl.misc.b5chat.ChatScreenUi;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chat Tabs and Coord Guard take keys, typing and clicks first (lane b5-modules-a, board 05): the link menu, the search
 * while it is focused, the tabs, and Coord Guard's Enter / Tab / Esc. On the screen itself rather than Fabric's screen
 * events, so every caller of these methods goes through it.
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenTabsMixin extends Screen {
    protected ChatScreenTabsMixin(Component title) {
        super(title);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void sigma$key(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (!ChatScreenUi.key((ChatScreen) (Object) this, event)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void sigma$click(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (!ChatScreenUi.click(event)) {
            cir.setReturnValue(true);
        }
    }

    /** ChatScreen has no charTyped of its own: this one goes to the search while it is focused, else on as before. */
    @Override
    public boolean charTyped(CharacterEvent event) {
        return !ChatScreenUi.type(event) || super.charTyped(event);
    }
}
