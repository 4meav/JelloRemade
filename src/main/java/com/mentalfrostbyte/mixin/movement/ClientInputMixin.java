package com.mentalfrostbyte.mixin.movement;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.player.AutoSprint;
import net.minecraft.client.player.ClientInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import net.minecraft.world.phys.Vec2;

/**
 * Sprint "Omni": vanilla starts and keeps sprinting only with forward impulse. While Omni is on, any movement input
 * counts. Lands in src/ after contracts-v1 (references the Sprint module).
 */
@Mixin(ClientInput.class)
public abstract class ClientInputMixin {
    @Shadow
    protected Vec2 moveVector;

    @ModifyReturnValue(method = "hasForwardImpulse", at = @At("RETURN"))
    private boolean sigma$omniSprint(boolean original) {
        if (original) {
            return true;
        }

        AutoSprint sprint = Client.getInstance().getModule(AutoSprint.class);
        return sprint != null && sprint.omni() && this.moveVector.lengthSquared() > 1.0E-5F;
    }
}
