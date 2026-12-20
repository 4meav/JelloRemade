package com.mentalfrostbyte.mixin.compat.sodium;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderBlocks;
import com.mentalfrostbyte.jello.module.impl.render.XRay;
import net.caffeinemc.mods.sodium.client.model.light.LightMode;
import net.caffeinemc.mods.sodium.client.model.light.data.QuadLightData;
import net.caffeinemc.mods.sodium.client.render.model.MutableQuadViewImpl;
import net.caffeinemc.mods.sodium.client.render.model.SodiumShadeMode;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import team.sdhq.eventBus.EventBus;

import java.util.Arrays;

/**
 * E43 {@link EventRenderBlocks} on Sodium's chunk meshing, which never calls vanilla's
 * {@code ModelBlockRenderer.shouldRenderFace}: Sodium's face-cull check for the block being meshed (cached per face).
 * Same semantics as the vanilla hook: {@code setShouldRenderSide(true)} forces the face, cancel hides it.
 * Also XRay's bright blocks: full light with no ambient occlusion or face shading, as {@code IndigoXRayMixin}.
 * <b>Chunk-build worker threads.</b> Applied only when Sodium is loaded ({@code CompatMixinPlugin}); checked against
 * Sodium 0.9.4+mc26.4.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.model.AbstractBlockRenderContext")
public abstract class SodiumBlockRenderContextMixin {
    @Shadow
    protected BlockState state;
    @Shadow
    @Final
    protected QuadLightData quadLightData;

    @Inject(method = "shouldDrawSide", at = @At("HEAD"), cancellable = true)
    private void sigma$renderBlockFace(Direction side, CallbackInfoReturnable<Boolean> cir) {
        if (!EventBus.hasListeners(EventRenderBlocks.class)) {
            return;
        }

        EventRenderBlocks event = new EventRenderBlocks(this.state);
        EventBus.call(event);
        if (event.shouldRenderSide()) {
            cir.setReturnValue(true);
        } else if (event.isCancelled()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "shadeQuad", at = @At("TAIL"))
    private void sigma$xrayLight(MutableQuadViewImpl quad, LightMode lightMode, boolean emissive, SodiumShadeMode shadeMode, CallbackInfo ci) {
        if (this.state != null && XRay.drawsBright(this.state)) {
            for (int i = 0; i < 4; i++) {
                quad.setLight(i, LightCoordsUtil.FULL_BRIGHT);
            }
            Arrays.fill(this.quadLightData.br, 1.0F);
        }
    }
}
