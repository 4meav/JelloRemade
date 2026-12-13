package com.mentalfrostbyte.mixin.pvpvisuals;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.jello.module.impl.render.pvp.FlatItems;
import net.minecraft.client.renderer.entity.state.ItemClusterRenderState;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 2D Items: a dropped item's model is resolved for the GUI display context, which is its inventory icon. */
@Mixin(ItemClusterRenderState.class)
public abstract class PvpItemClusterRenderStateMixin {
    @ModifyExpressionValue(
        method = "extractItemGroupRenderState",
        at = @At(value = "FIELD", target = "Lnet/minecraft/world/item/ItemDisplayContext;GROUND:Lnet/minecraft/world/item/ItemDisplayContext;")
    )
    private ItemDisplayContext sigma$pvpFlatContext(ItemDisplayContext context) {
        Object self = this;
        return self instanceof ItemEntityRenderState && FlatItems.enabledModule() != null ? ItemDisplayContext.GUI : context;
    }
}
