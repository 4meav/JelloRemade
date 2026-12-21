package com.mentalfrostbyte.mixin.gui;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Backdrop;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Buffers;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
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

    @Shadow
    @Final
    private GuiRenderState renderState;

    /** UI 6 elements may borrow pooled vertex arrays from a state this renderer draws ({@link Ui6Buffers}). */
    @Inject(method = "render", at = @At("HEAD"))
    private void sigma$ui6BuffersDrawing(CallbackInfo ci) {
        UiPerf.begin(UiPerf.GUI_DRAW); // TODO(release-remove): UiPerf, inert unless SIGMA_UI_PERF=1
        Ui6Buffers.drawing(this.renderState);
    }

    /** {@code render} ends with {@code renderState.reset()}: the elements are gone, so their arrays are free. */
    @Inject(method = "render", at = @At("RETURN"))
    private void sigma$ui6BuffersDrawn(CallbackInfo ci) {
        Ui6Buffers.drawn(this.renderState);
        UiPerf.end(UiPerf.GUI_DRAW); // TODO(release-remove)
    }
}
