package com.mentalfrostbyte.mixin.j6render;

import com.mentalfrostbyte.jello.module.impl.render.j6.TrueSight;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** TrueSight's Opacity: replaces the fixed 15% white ({@code 0x26FFFFFF}) see-through models are tinted with. */
@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererTrueSightMixin {
    @ModifyConstant(method = "submit", constant = @Constant(intValue = 0x26FFFFFF))
    private int sigmaJ6$opacity(int original) {
        return TrueSight.tint(original);
    }
}
