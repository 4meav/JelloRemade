package com.mentalfrostbyte.mixin.pvpqol;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.module.impl.player.qol.ScrollableTooltips;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import org.joml.Vector2i;
import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** ScrollableTooltips: moves a tooltip that is cut off at the top of the screen down by the scroll offset. */
@Mixin(DefaultTooltipPositioner.class)
abstract class DefaultTooltipPositionerMixin {
    @ModifyReturnValue(method = "positionTooltip(IIIIII)Lorg/joml/Vector2ic;", at = @At("RETURN"))
    private Vector2ic sigmaPvpQol$scroll(Vector2ic position) {
        ScrollableTooltips module = ScrollableTooltips.active();
        if (module == null || !(Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?>)) {
            return position;
        }

        int shift = module.shift(position.y());
        return shift == 0 ? position : new Vector2i(position.x(), position.y() + shift);
    }
}
