package com.mentalfrostbyte.mixin.legithud;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.hud.DebugOverlayLines;
import com.mentalfrostbyte.jello.module.impl.gui.legit.F3Customizer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** F3 Customizer: draws the debug columns itself while it is on; otherwise vanilla draws them. */
@Mixin(value = DebugScreenOverlay.class, priority = 900)
public abstract class LegitHudDebugMixin {
    @Shadow
    @Final
    private Font font;

    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/debug/DebugScreenEntry;display(Lnet/minecraft/client/gui/components/debug/DebugScreenDisplayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/chunk/LevelChunk;)V"))
    private void sigmaLegitHud$skipReplaced(DebugScreenEntry entry, DebugScreenDisplayer displayer, Level level,
                                            LevelChunk clientChunk, LevelChunk serverChunk, Operation<Void> original) {
        F3Customizer module = F3Customizer.active();
        if (module != null && (module.compact() || F3Customizer.replaces(entry))) {
            return;
        }
        original.call(entry, displayer, level, clientChunk, serverChunk);
    }

    /** Draws the module's two columns where vanilla's groups would have been, before the charts. */
    @Inject(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;nextStratum()V", ordinal = 1))
    private void sigmaLegitHud$columns(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        F3Customizer module = F3Customizer.active();
        if (module == null) {
            F3Customizer.clearGathered();
            return;
        }
        int screenWidth = F3Customizer.gatheredWidth(graphics.guiWidth());
        boolean drew = false;
        for (boolean right : new boolean[] {false, true}) {
            List<Component> column = module.column(right, F3Customizer.gathered(right));
            if (right) {
                DebugOverlayLines.setRightLineCount(column.size());
            }
            for (int i = 0; i < column.size(); i++) {
                Component line = column.get(i);
                if (line.getString().isEmpty()) {
                    continue;
                }
                int width = this.font.width(line);
                int x = right ? screenWidth - 2 - width : 2;
                int y = 2 + 9 * i;
                graphics.fill(x - 1, y - 1, x + width + 1, y + 9 - 1, 0x90505050);
                graphics.text(this.font, line, x, y, 0xFFE0E0E0, false);
                drew = true;
            }
        }
        if (drew) {
            DebugOverlayLines.noteLines();
        }
        F3Customizer.clearGathered();
    }
}
