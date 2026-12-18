package com.mentalfrostbyte.mixin.b5splash;

import com.mentalfrostbyte.jello.gui.loading.LoadingFacts;
import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.util.HttpUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A server resource pack's download (board L2b) and the reload that applies it. */
@Mixin(DownloadedPackSource.class)
public abstract class LoadingPackSourceMixin {
    @Inject(method = "createDownloadNotifier", at = @At("RETURN"), cancellable = true)
    private void b5splash$track(int count, CallbackInfoReturnable<HttpUtil.DownloadProgressListener> cir) {
        cir.setReturnValue(LoadingFacts.track(cir.getReturnValue()));
    }

    @Inject(method = "startReload", at = @At("HEAD"))
    private void b5splash$reload(CallbackInfo ci) {
        LoadingFacts.serverPackReloadStarting();
    }
}
