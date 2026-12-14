package com.mentalfrostbyte.mixin.misc;

import com.mentalfrostbyte.jello.cosmetics.EmotePlayer;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Emotes: any key pressed in game (but F1, F2 and the wheel key) stops the emote that is playing. */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerEmoteMixin {
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void sigma$stopEmote(long handle, int action, KeyEvent event, CallbackInfo ci) {
        if (action != 1 || EmotePlayer.current() == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (handle == mc.getWindow().handle() && mc.gui.screen() == null) {
            EmotePlayer.keyPressed(InputConstants.getKey(event).getName());
        }
    }
}
