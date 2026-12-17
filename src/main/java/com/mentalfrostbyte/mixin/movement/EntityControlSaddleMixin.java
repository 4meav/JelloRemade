package com.mentalfrostbyte.mixin.movement;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.movement.EntityControl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.Strider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * EntityControl: in the mount's {@code getControllingPassenger}, the saddle check passes while the local player rides
 * it (horses, donkeys, mules, camels and the like through {@link AbstractHorse}, pigs, striders).
 */
@Mixin({AbstractHorse.class, Pig.class, Strider.class})
public abstract class EntityControlSaddleMixin {
    @ModifyExpressionValue(method = "getControllingPassenger", at = @At(value = "INVOKE", target = "isSaddled()Z"))
    private boolean sigma$saddled(boolean saddled) {
        if (saddled) {
            return true;
        }

        EntityControl control = Client.getInstance().getModule(EntityControl.class);
        return control != null && control.controls((Entity) (Object) this);
    }
}
