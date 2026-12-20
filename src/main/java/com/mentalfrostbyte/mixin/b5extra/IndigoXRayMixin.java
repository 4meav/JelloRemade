package com.mentalfrostbyte.mixin.b5extra;

import com.mentalfrostbyte.jello.module.impl.render.XRay;
import com.mojang.blaze3d.vertex.QuadInstance;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * XRay's bright blocks in Fabric API's Indigo, which builds every chunk mesh in place of vanilla's
 * {@code ModelBlockRenderer}: the light, ambient occlusion and face shading worked out for a quad are replaced with full
 * light. With Sodium, {@code mixin.compat.sodium.SodiumBlockRenderContextMixin} does the same.
 * <b>Chunk-build worker threads</b>; each has its own renderer.
 */
@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.client.indigo.renderer.render.TerrainAltModelBlockRendererImpl")
public abstract class IndigoXRayMixin {
    @Shadow
    @Final
    private QuadInstance quadInstance;
    @Unique
    private boolean sigmaB5extra$bright;

    @Inject(method = "tesselateBlock", at = @At("HEAD"))
    private void sigmaB5extra$xrayBlock(float x, float y, float z, BlockAndTintGetter level, BlockPos pos, BlockState state,
                                        BlockStateModel model, long seed, CallbackInfo ci) {
        this.sigmaB5extra$bright = XRay.drawsBright(state);
    }

    @Inject(method = "fillQuadInstance", at = @At("TAIL"))
    private void sigmaB5extra$xrayLight(@Coerce MutableQuadView quad, boolean ao, boolean emissive, boolean vanillaShade, CallbackInfo ci) {
        if (this.sigmaB5extra$bright) {
            int full = LightCoordsUtil.FULL_BRIGHT;
            quad.lightmap(full, full, full, full);
            this.quadInstance.setBrightness((short) 255);
        }
    }
}
