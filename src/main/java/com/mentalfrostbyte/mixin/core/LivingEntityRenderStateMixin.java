package com.mentalfrostbyte.mixin.core;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderEntity;
import com.mentalfrostbyte.jello.hooks.RenderEntityHolder;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Carries {@link EventRenderEntity} from extraction to submission (see {@link RenderEntityHolder}). */
@Mixin(LivingEntityRenderState.class)
public abstract class LivingEntityRenderStateMixin implements RenderEntityHolder {
    @Unique
    private @Nullable EventRenderEntity sigma$renderEntity;

    @Override
    public @Nullable EventRenderEntity sigma$getRenderEntity() {
        return this.sigma$renderEntity;
    }

    @Override
    public void sigma$setRenderEntity(@Nullable EventRenderEntity event) {
        this.sigma$renderEntity = event;
    }
}
