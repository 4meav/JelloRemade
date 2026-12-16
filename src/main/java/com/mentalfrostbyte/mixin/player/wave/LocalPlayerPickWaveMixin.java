package com.mentalfrostbyte.mixin.player.wave;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.world.LiquidInteract;
import com.mentalfrostbyte.jello.module.impl.world.NoMiningTrace;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Module wave, player lane: the local player's crosshair pick.
 * <ul>
 *   <li>LiquidInteract: the block pick inside {@code pick(Entity, double, double, float)} includes fluids. Chains with
 *       the core KillAura-raytrace wrap of the same call.</li>
 *   <li>NoMiningTrace: in {@code raycastHitResult}, an entity result of that pick is swapped for the block behind it.</li>
 * </ul>
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerPickWaveMixin {
    @WrapOperation(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;pick(DFZ)Lnet/minecraft/world/phys/HitResult;"))
    private static HitResult sigmaPlayer$pickFluids(Entity camera, double range, float partialTicks, boolean withLiquids, Operation<HitResult> original) {
        return original.call(camera, range, partialTicks, withLiquids || LiquidInteract.targetsFluids(camera));
    }

    @WrapOperation(method = "raycastHitResult",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;"))
    private HitResult sigmaPlayer$mineThroughEntities(Entity camera, double blockRange, double entityRange, float partialTicks, Operation<HitResult> original) {
        HitResult vanilla = original.call(camera, blockRange, entityRange, partialTicks);
        return NoMiningTrace.filter(camera, vanilla, blockRange, partialTicks,
                () -> camera.pick(blockRange, partialTicks, LiquidInteract.targetsFluids(camera)));
    }
}
