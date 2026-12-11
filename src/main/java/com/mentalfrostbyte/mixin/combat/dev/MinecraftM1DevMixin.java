package com.mentalfrostbyte.mixin.combat.dev;

import com.mentalfrostbyte.jello.module.impl.combat.dev.M1DevCheck;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Development-only: drives the in-game M1 combat check (temporary, lane M1). Inert unless {@code SIGMA_M1_TEST} is set. */
@Mixin(Minecraft.class)
abstract class MinecraftM1DevMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaCombat$m1DevCheckTick(CallbackInfo ci) {
        M1DevCheck.tick((Minecraft) (Object) this);
    }
}
