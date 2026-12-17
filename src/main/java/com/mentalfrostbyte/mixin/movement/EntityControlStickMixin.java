package com.mentalfrostbyte.mixin.movement;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.movement.EntityControl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.Strider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * EntityControl: pigs and striders also want their stick in the rider's hand; that check passes too while the local
 * player rides them.
 */
@Mixin({Pig.class, Strider.class})
public abstract class EntityControlStickMixin {
    @ModifyExpressionValue(
            method = "getControllingPassenger",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isHolding(Lnet/minecraft/world/item/Item;)Z")
    )
    private boolean sigma$holdingStick(boolean holding) {
        if (holding) {
            return true;
        }

        EntityControl control = Client.getInstance().getModule(EntityControl.class);
        return control != null && control.controls((Entity) (Object) this);
    }
}
