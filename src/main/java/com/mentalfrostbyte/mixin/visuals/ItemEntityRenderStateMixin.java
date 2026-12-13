package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.jello.visuals.ItemPhysicsState;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** {@link ItemPhysicsState} on the dropped item's render state. */
@Mixin(ItemEntityRenderState.class)
public abstract class ItemEntityRenderStateMixin implements ItemPhysicsState {
    @Unique
    private boolean sigma$onGround;

    @Override
    public boolean sigma$isOnGround() {
        return this.sigma$onGround;
    }

    @Override
    public void sigma$setOnGround(boolean onGround) {
        this.sigma$onGround = onGround;
    }
}
