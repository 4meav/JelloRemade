package com.mentalfrostbyte.mixin.menus;

import com.mentalfrostbyte.jello.gui.impl.others.DevShot;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Development screenshots ({@link DevShot}); does nothing unless {@code -Dsigma.c2.shot} is set. */
@Mixin(Minecraft.class)
public abstract class MinecraftDevShotMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigma$devShot(CallbackInfo ci) {
        DevShot.tick((Minecraft) (Object) this);
    }
}
