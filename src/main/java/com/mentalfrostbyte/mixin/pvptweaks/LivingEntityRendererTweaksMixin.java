package com.mentalfrostbyte.mixin.pvptweaks;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.NameTagTweaks;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.TweakHooks;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * NameTag Tweaks "Own nametag": vanilla never labels the camera entity; in third person the module lets the local
 * player's own tag through. It still passes {@code EventRenderNameTag}, which fires on this result.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererTweaksMixin {
    @ModifyReturnValue(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At("RETURN"))
    private boolean sigmaTweaks$ownTag(boolean show, LivingEntity entity, double distanceToCameraSq) {
        NameTagTweaks module = TweakHooks.nameTag();
        return module == null ? show : module.showOwn(show, entity);
    }
}
