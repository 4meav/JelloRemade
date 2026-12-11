package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Weather "Disable rain": the client level reports no rain (thunder is scaled by rain, so it goes too). Replaces the
 * old cancel of the weather game-event packet; the server's state is still tracked.
 */
@Mixin(Level.class)
public abstract class LevelMixin {
    @Shadow
    public abstract boolean isClientSide();

    @ModifyReturnValue(method = "getRainLevel", at = @At("RETURN"))
    private float sigma$noRain(float original) {
        return VisualsHooks.noWeather && this.isClientSide() ? 0.0F : original;
    }
}
