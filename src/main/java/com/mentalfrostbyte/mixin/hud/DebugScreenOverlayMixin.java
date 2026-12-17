package com.mentalfrostbyte.mixin.hud;

import com.mentalfrostbyte.jello.hud.DebugOverlayLines;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Counts the right-column debug lines for Jello ActiveMods (see {@code DebugOverlayLines}). In 26.3
 * {@code extractLines(graphics, lines, left, screenWidth)} draws the left column at x = 2 when {@code left} is true.
 */
@Mixin(DebugScreenOverlay.class)
public class DebugScreenOverlayMixin {
    @Inject(method = "extractLines", at = @At("HEAD"))
    private void sigma$countRightLines(GuiGraphicsExtractor graphics, List<String> lines, boolean left, int x, CallbackInfo ci) {
        if (!left) {
            DebugOverlayLines.setRightLineCount(lines.size());
        }
        if (!lines.isEmpty()) {
            DebugOverlayLines.noteLines();
        }
    }
}
