package com.mentalfrostbyte.mixin.hud;

import com.mentalfrostbyte.jello.hud.DebugOverlayLines;
import com.mentalfrostbyte.jello.module.impl.gui.legit.F3Customizer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.gui.components.debug.DebugColumn;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Counts the right-column debug lines for Jello ActiveMods (see {@code DebugOverlayLines}). In 26.4.1 the overlay draws
 * groups into two {@link DebugColumn}s; the right one's height, in 9-pixel lines, is the count. F3 Customizer sets the
 * count itself while it draws the columns.
 */
@Mixin(DebugScreenOverlay.class)
public class DebugScreenOverlayMixin {
    @Shadow
    @Final
    private DebugColumn rightColumn;

    @Unique
    private boolean sigma$drewLines;

    @Inject(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/debug/DebugColumn;add(Lnet/minecraft/client/gui/components/debug/DebugGroupContents;Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;I)V"))
    private void sigma$noteLines(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        this.sigma$drewLines = true;
        DebugOverlayLines.noteLines();
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void sigma$countRightLines(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (this.sigma$drewLines && F3Customizer.active() == null) {
            // The column starts at y = 2 and leaves a 9-pixel gap after each group.
            int height = this.rightColumn.getHeightSoFar() - 2 - 9;
            DebugOverlayLines.setRightLineCount(height <= 0 ? 0 : (height + 8) / 9);
        }
        this.sigma$drewLines = false;
    }
}
