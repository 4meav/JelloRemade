package com.mentalfrostbyte.mixin.b5qol;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.module.impl.player.b5qol.GuiScale;
import com.mentalfrostbyte.jello.module.impl.player.b5qol.GuiScaleMath;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** GUI Scale: over a scaled container screen, the mouse is where it is on the scaled screen (clicks, hover, scroll). */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerGuiScaleMixin {
    @ModifyReturnValue(method = "getScaledXPos(Lcom/mojang/blaze3d/platform/Window;)D", at = @At("RETURN"))
    private double jello$guiScaleX(double x) {
        float scale = GuiScale.inventory(Minecraft.getInstance().gui.screen());
        Window window = Minecraft.getInstance().getWindow();
        return scale == 1.0F ? x : GuiScaleMath.unscale(x, window.getGuiScaledWidth() / 2.0, scale);
    }

    @ModifyReturnValue(method = "getScaledYPos(Lcom/mojang/blaze3d/platform/Window;)D", at = @At("RETURN"))
    private double jello$guiScaleY(double y) {
        float scale = GuiScale.inventory(Minecraft.getInstance().gui.screen());
        Window window = Minecraft.getInstance().getWindow();
        return scale == 1.0F ? y : GuiScaleMath.unscale(y, window.getGuiScaledHeight() / 2.0, scale);
    }
}
