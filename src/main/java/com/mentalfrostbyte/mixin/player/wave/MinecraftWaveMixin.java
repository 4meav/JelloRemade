package com.mentalfrostbyte.mixin.player.wave;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.player.MultiTask;
import com.mentalfrostbyte.jello.module.impl.world.PacketMine;
import com.mentalfrostbyte.mixin.combat.MinecraftInvoker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Module wave, player lane: MultiTask and PacketMine in vanilla's attack and use handling.
 * <ul>
 *   <li>MultiTask "Attack while using": in {@code handleKeybinds} vanilla drains the attack clicks while an item is in
 *       use; each drained click now runs {@code startAttack()} instead (the clicks of the "not using" branch are left
 *       alone: there the player is not using an item). {@code continueAttack} no longer stops at "using an item", so
 *       holding attack keeps mining.</li>
 *   <li>MultiTask "Use while mining": {@code startUseItem} no longer returns while a block is being mined.</li>
 *   <li>PacketMine: while it has blocks to mine, {@code continueAttack} is skipped, so vanilla's held-attack mining
 *       does not restart the server's break timer on the block under the crosshair.</li>
 * </ul>
 */
@Mixin(Minecraft.class)
public abstract class MinecraftWaveMixin {
    @WrapOperation(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z"))
    private boolean sigmaPlayer$attackWhileUsing(KeyMapping key, Operation<Boolean> original) {
        boolean clicked = original.call(key);
        Minecraft minecraft = (Minecraft) (Object) this;
        LocalPlayer player = minecraft.player;
        if (clicked && key == minecraft.options.keyAttack && player != null && player.isUsingItem() && MultiTask.attacksWhileUsing()) {
            ((MinecraftInvoker) minecraft).sigmaCombat$startAttack();
        }
        return clicked;
    }

    @WrapOperation(method = "continueAttack", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z"))
    private boolean sigmaPlayer$mineWhileUsing(LocalPlayer player, Operation<Boolean> original) {
        return original.call(player) && !MultiTask.attacksWhileUsing();
    }

    @WrapOperation(method = "startUseItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;isDestroying()Z"))
    private boolean sigmaPlayer$useWhileMining(MultiPlayerGameMode gameMode, Operation<Boolean> original) {
        return original.call(gameMode) && !MultiTask.usesWhileMining();
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void sigmaPlayer$packetMineHoldsAttack(boolean down, CallbackInfo ci) {
        if (PacketMine.holdsAttack()) {
            ci.cancel();
        }
    }
}
