package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderCapeLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.sdhq.eventBus.EventBus;

/**
 * E41 {@link EventRenderCapeLayer}: cape physics, now computed when the player's render state is extracted (render
 * thread). {@code factor1} replaces the swing multiplier 100 (forward and sideways lean), {@code factor2} the
 * sideways clamp 20.
 */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
    @Unique
    private float sigma$capeSwing = 100.0F;
    @Unique
    private float sigma$capeSideClamp = 20.0F;

    @Inject(method = "extractCapeState", at = @At("HEAD"))
    private void sigma$renderCapeLayer(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        this.sigma$capeSwing = 100.0F;
        this.sigma$capeSideClamp = 20.0F;
        if (EventBus.hasListeners(EventRenderCapeLayer.class)) {
            EventRenderCapeLayer event = new EventRenderCapeLayer(100.0F, 20.0F);
            EventBus.call(event);
            this.sigma$capeSwing = event.factor1;
            this.sigma$capeSideClamp = event.factor2;
        }
    }

    @ModifyExpressionValue(method = "extractCapeState", at = @At(value = "CONSTANT", args = "floatValue=100.0"))
    private float sigma$capeSwing(float swing) {
        return this.sigma$capeSwing;
    }

    @ModifyExpressionValue(method = "extractCapeState", at = @At(value = "CONSTANT", args = "floatValue=20.0"))
    private float sigma$capeSideMax(float max) {
        return this.sigma$capeSideClamp;
    }

    @ModifyExpressionValue(method = "extractCapeState", at = @At(value = "CONSTANT", args = "floatValue=-20.0"))
    private float sigma$capeSideMin(float min) {
        return -this.sigma$capeSideClamp;
    }
}
