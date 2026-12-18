package com.mentalfrostbyte.mixin.b5splash;

import com.mentalfrostbyte.jello.gui.loading.LoadingFacts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The connect thread found the server's address: the joining screen's "Resolving" step is done (board L1). */
@Mixin(targets = "net.minecraft.client.gui.screens.ConnectScreen$1")
public abstract class LoadingConnectThreadMixin {
    @Inject(method = "run", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/multiplayer/resolver/ServerNameResolver;resolveAddress(Lnet/minecraft/client/multiplayer/resolver/ServerAddress;)Ljava/util/Optional;"))
    private void b5splash$resolved(CallbackInfo ci) {
        LoadingFacts.resolved();
    }
}
