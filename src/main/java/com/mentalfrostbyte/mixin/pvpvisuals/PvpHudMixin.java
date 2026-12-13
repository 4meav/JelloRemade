package com.mentalfrostbyte.mixin.pvpvisuals;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mentalfrostbyte.jello.module.impl.render.pvp.Crosshair;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Crosshair: the vanilla crosshair sprite is the first sprite {@code extractCrosshair} blits. The custom crosshair is
 * drawn there, and with "Hide Vanilla" the sprite is skipped. The attack indicator after it stays vanilla's.
 */
@Mixin(Hud.class)
public abstract class PvpHudMixin {
    @WrapWithCondition(
        method = "extractCrosshair",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V", ordinal = 0)
    )
    private boolean sigma$pvpCrosshair(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height) {
        return Crosshair.draw(graphics);
    }
}
