package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Weather: the client level reports the module's rain and thunder levels instead of the server's. Everything that
 * reads weather on the client goes through these two getters (precipitation, splashes and rain sound, sky and fog
 * darkening, {@code isRaining}/{@code isThundering}), so the server's state is still tracked and comes back on disable.
 */
@Mixin(Level.class)
public abstract class LevelMixin {
    @Shadow
    public abstract boolean isClientSide();

    @ModifyReturnValue(method = "getRainLevel", at = @At("RETURN"))
    private float sigma$rainLevel(float original) {
        float rain = VisualsHooks.rainOverride;
        return rain >= 0.0F && this.isClientSide() ? rain : original;
    }

    @ModifyReturnValue(method = "getThunderLevel", at = @At("RETURN"))
    private float sigma$thunderLevel(float original) {
        return VisualsHooks.rainOverride >= 0.0F && this.isClientSide() ? VisualsHooks.thunderOverride : original;
    }
}
