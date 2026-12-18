package com.mentalfrostbyte.mixin.b5qol;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mentalfrostbyte.jello.module.impl.player.b5qol.GuiScale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * GUI Scale: a container screen is drawn at its inventory scale around the middle of the window, its panel, slots,
 * widgets and tooltips alike; the dimmed backdrop behind it still covers the whole window.
 */
@Mixin(Screen.class)
public abstract class ScreenGuiScaleMixin {
    @Shadow
    public int width;
    @Shadow
    public int height;

    @Unique
    private float jello$scale = 1.0F;

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"))
    private void jello$guiScaleIn(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        float scale = GuiScale.inventory((Screen) (Object) this);
        this.jello$scale = scale;
        if (scale != 1.0F) {
            jello$around(graphics.pose(), this.width / 2.0F, this.height / 2.0F, scale);
            GuiScale.setDrawing(scale);
        }
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("TAIL"))
    private void jello$guiScaleOut(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        if (this.jello$scale != 1.0F) {
            graphics.pose().popMatrix();
            GuiScale.setDrawing(1.0F);
            this.jello$scale = 1.0F;
        }
    }

    @WrapMethod(method = "extractTransparentBackground")
    private void jello$guiScaleBackdrop(GuiGraphicsExtractor graphics, Operation<Void> original) {
        if (this.jello$scale == 1.0F) {
            original.call(graphics);
            return;
        }
        jello$around(graphics.pose(), this.width / 2.0F, this.height / 2.0F, 1.0F / this.jello$scale);
        original.call(graphics);
        graphics.pose().popMatrix();
    }

    /** Pushes a scale by {@code scale} around (cx, cy). */
    @Unique
    private static void jello$around(Matrix3x2fStack pose, float cx, float cy, float scale) {
        pose.pushMatrix();
        pose.translate(cx, cy);
        pose.scale(scale, scale);
        pose.translate(-cx, -cy);
    }
}
