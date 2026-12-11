package com.mentalfrostbyte.jello.hooks;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Implemented by {@code LivingEntityRenderState} (mixin): the {@link EventRenderEntity} fired while the state was
 * extracted, carried to the submit pass for its MID and POST dispatch. Null when nobody listened.
 */
public interface RenderEntityHolder {
    @Nullable EventRenderEntity sigma$getRenderEntity();

    void sigma$setRenderEntity(@Nullable EventRenderEntity event);
}
