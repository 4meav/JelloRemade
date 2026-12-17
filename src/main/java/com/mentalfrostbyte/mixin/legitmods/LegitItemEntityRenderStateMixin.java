package com.mentalfrostbyte.mixin.legitmods;

import com.mentalfrostbyte.jello.module.impl.render.legit.UhcItemState;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** {@link UhcItemState} on the dropped item's render state: 1 unless UHC Overlay picked the item. */
@Mixin(ItemEntityRenderState.class)
public abstract class LegitItemEntityRenderStateMixin implements UhcItemState {
    @Unique
    private float sigmaLegit$uhcScale = 1.0F;

    @Override
    public float sigmaLegit$uhcScale() {
        return this.sigmaLegit$uhcScale;
    }

    @Override
    public void sigmaLegit$setUhcScale(float scale) {
        this.sigmaLegit$uhcScale = scale;
    }
}
