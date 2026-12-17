package com.mentalfrostbyte.mixin.j6render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.render.j6.DeathCam;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * DeathCam: the death screen waits while you look around. {@code setScreen} keeps it back; while the camera is out,
 * {@code tick} (which reopens a death screen whenever none is open) and {@code setScreen(null)} (which turns "no
 * screen" into a death screen for a dead player) do not see the player as dead.
 */
@Mixin(Gui.class)
abstract class GuiDeathCamMixin {
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void sigmaJ6$holdDeathScreen(@Nullable Screen screen, CallbackInfo ci) {
        if (DeathCam.holdBack(screen)) {
            ci.cancel();
        }
    }

    @WrapOperation(method = {"tick", "setScreen"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isDeadOrDying()Z"))
    private boolean sigmaJ6$aliveWhileLooking(LocalPlayer player, Operation<Boolean> original) {
        return original.call(player) && !DeathCam.looking();
    }
}
