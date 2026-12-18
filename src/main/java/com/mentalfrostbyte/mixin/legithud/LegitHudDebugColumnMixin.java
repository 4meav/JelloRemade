package com.mentalfrostbyte.mixin.legithud;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.gui.legit.F3Customizer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.debug.DebugColumn;
import net.minecraft.client.gui.components.debug.DebugGroupContents;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * F3 Customizer: while it is on, a debug group is not drawn but handed to the module, which draws both columns itself
 * ({@code LegitHudDebugMixin}). The group still takes the room vanilla gives it, so Minecraft's own split of the groups
 * between the two sides is kept.
 */
@Mixin(DebugColumn.class)
public abstract class LegitHudDebugColumnMixin {
    @WrapOperation(method = "add", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/debug/DebugGroupContents;extract(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;Lnet/minecraft/client/gui/components/debug/DebugColumn$Side;I)Lnet/minecraft/client/renderer/Rect2i;"))
    private Rect2i sigmaLegitHud$gather(DebugGroupContents contents, GuiGraphicsExtractor graphics, int top, Font font,
                                        DebugColumn.Side side, int screenWidth, Operation<Rect2i> original) {
        if (F3Customizer.active() == null) {
            return original.call(contents, graphics, top, font, side, screenWidth);
        }
        F3Customizer.gather(side == DebugColumn.Side.RIGHT, contents, screenWidth);
        int height = (contents.lines().size() + contents.facts().size()) * 9;
        if (!contents.group().title().getString().isEmpty()) {
            height += 9;
        }
        for (var renderer : contents.customRenderers()) {
            height += renderer.height();
        }
        return new Rect2i(0, top, 0, height);
    }
}
