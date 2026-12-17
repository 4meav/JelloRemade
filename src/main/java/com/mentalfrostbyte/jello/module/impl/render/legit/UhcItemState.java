package com.mentalfrostbyte.jello.module.impl.render.legit;

/** UHC Overlay's scale on a dropped item's render state ({@code mixin.legitmods.LegitItemEntityRenderStateMixin}). */
public interface UhcItemState {
    float sigmaLegit$uhcScale();

    void sigmaLegit$setUhcScale(float scale);
}
