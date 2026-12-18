package com.mentalfrostbyte.mixin.b5render;

import com.mentalfrostbyte.jello.module.impl.render.b5.SkinLayersState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Which parts Skin Layers 3D draws for this player, from extract to submit. */
@Mixin(AvatarRenderState.class)
public abstract class AvatarRenderStateSkinLayersMixin implements SkinLayersState {
    @Unique
    private int jello$skinLayers;

    @Override
    public int jello$skinLayers() {
        return this.jello$skinLayers;
    }

    @Override
    public void jello$setSkinLayers(int parts) {
        this.jello$skinLayers = parts;
    }
}
