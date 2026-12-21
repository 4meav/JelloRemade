package com.mentalfrostbyte.mixin.gui;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Backdrop;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.mentalfrostbyte.jello.hud.dev.UiPerf;

/**
 * Jello UI 6 glass over UI: at the boundary where vanilla blurs behind its menus, capture the blurred backdrop instead when
 * a {@code Ui6Canvas} started a glass layer this frame (the screen itself stays sharp; only the glass samples the copy).
 */
@Mixin(GuiRenderer.class)
public class GuiRendererUi6Mixin {
    @WrapOperation(method = "draw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;processBlurEffect()V"))
    private void sigma$ui6GlassLayer(GameRenderer renderer, Operation<Void> original) {
        if (Ui6Backdrop.consumeUiLayer()) {
            Ui6Backdrop.captureUi();
        } else {
            original.call(renderer);
        }
    }

    /** TODO(release-remove): {@link UiPerf}, inert unless {@code SIGMA_UI_PERF=1}. */
    @Inject(method = "render", at = @At("HEAD"))
    private void sigma$perfDrawStart(CallbackInfo ci) {
        UiPerf.begin(UiPerf.GUI_DRAW);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void sigma$perfDrawEnd(CallbackInfo ci) {
        UiPerf.end(UiPerf.GUI_DRAW);
    }
}
