package com.mentalfrostbyte.mixin.b5render;

import com.mentalfrostbyte.jello.module.impl.render.b5.SkinLayers3D;
import com.mentalfrostbyte.jello.module.impl.render.b5.SkinLayers3DLayer;
import com.mentalfrostbyte.jello.module.impl.render.b5.SkinLayersState;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skin Layers 3D: its layer on every player renderer, and the parts it takes over once the state is filled in. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererSkinLayersMixin extends LivingEntityRenderer<Avatar, AvatarRenderState, PlayerModel> {
    protected AvatarRendererSkinLayersMixin(EntityRendererProvider.Context context, PlayerModel model, float shadow) {
        super(context, model, shadow);
    }

    @SuppressWarnings("unchecked")
    @Inject(method = "<init>", at = @At("TAIL"))
    private void jello$skinLayersLayer(EntityRendererProvider.Context context, boolean slimSteve, CallbackInfo ci) {
        this.addLayer(new SkinLayers3DLayer((RenderLayerParent<AvatarRenderState, PlayerModel>) (Object) this));
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void jello$skinLayersTakeOver(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        SkinLayers3D module = SkinLayers3D.active();
        ((SkinLayersState) state).jello$setSkinLayers(module != null ? module.takeOver(state) : 0);
    }
}
