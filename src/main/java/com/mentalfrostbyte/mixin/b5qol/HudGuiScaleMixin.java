package com.mentalfrostbyte.mixin.b5qol;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mentalfrostbyte.jello.module.impl.player.b5qol.GuiScale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Mixin;

/** GUI Scale: the hotbar with the hearts, food, armour, air and experience bars at the HUD scale, from the bottom middle. */
@Mixin(Hud.class)
public abstract class HudGuiScaleMixin {
    @WrapMethod(method = "extractHotbarAndDecorations")
    private void jello$guiScaleHotbar(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, Operation<Void> original) {
        float scale = GuiScale.hud();
        if (scale == 1.0F) {
            original.call(graphics, deltaTracker);
            return;
        }
        float cx = graphics.guiWidth() / 2.0F;
        float bottom = graphics.guiHeight();
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(cx, bottom);
        pose.scale(scale, scale);
        pose.translate(-cx, -bottom);
        try {
            original.call(graphics, deltaTracker);
        } finally {
            pose.popMatrix();
        }
    }
}
