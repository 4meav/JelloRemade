package com.mentalfrostbyte.mixin.b5splash;

import com.mentalfrostbyte.jello.gui.loading.LoadingFacts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The world or server being left, read before it is torn down (boards L5 and L6). */
@Mixin(Minecraft.class)
public abstract class LoadingDisconnectMixin {
    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("HEAD"))
    private void b5splash$leaving(Screen next, boolean keepResourcePacks, boolean stopSound, CallbackInfo ci) {
        LoadingFacts.disconnecting((Minecraft) (Object) this);
    }
}
