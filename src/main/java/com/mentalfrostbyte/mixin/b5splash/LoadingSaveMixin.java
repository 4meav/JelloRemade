package com.mentalfrostbyte.mixin.b5splash;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.gui.loading.LoadingFacts;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProgressListener;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * Which dimension the server is saving, for the saving screen's three steps (board L5a). Vanilla saves with no progress
 * listener; this only notes each dimension as its save starts, on the server thread.
 */
@Mixin(MinecraftServer.class)
public abstract class LoadingSaveMixin {
    @Shadow
    public abstract Iterable<ServerLevel> getAllLevels();

    @Inject(method = "saveAllChunks", at = @At("HEAD"))
    private void b5splash$savingStarts(boolean silent, boolean flush, boolean force, CallbackInfoReturnable<Boolean> cir) {
        List<ResourceKey<Level>> order = new ArrayList<>();
        for (ServerLevel level : this.getAllLevels()) {
            order.add(level.dimension());
        }
        LoadingFacts.savingStarted(order);
    }

    @WrapOperation(method = "saveAllChunks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;save(Lnet/minecraft/util/ProgressListener;ZZ)V"))
    private void b5splash$saving(ServerLevel level, ProgressListener listener, boolean flush, boolean skip,
                                 Operation<Void> original) {
        LoadingFacts.saving(level.dimension());
        original.call(level, listener, flush, skip);
    }
}
