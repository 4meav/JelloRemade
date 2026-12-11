package com.mentalfrostbyte.mixin.core;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2D;
import com.mentalfrostbyte.jello.hooks.TextReplacer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.sdhq.eventBus.EventBus;

/**
 * Frame hooks in {@code GameRenderer}.
 * <ul>
 *   <li>E11 {@link EventRender2D} (misnamed: a per-frame hook before the world is drawn). 26.3 interpolates the camera
 *   and entities while extracting the render state, so it fires in {@code extract}, before the camera is extracted,
 *   when a level is drawn this frame. Consumers that fudge {@code yo/yOld/bob} still act before interpolation.</li>
 *   <li>H09: frees the Slick textures queued by {@link Client#addTexture} after the frame, on the render thread, and
 *   empties the {@link TextReplacer} cache.</li>
 * </ul>
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @Inject(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;extractCamera(Lnet/minecraft/client/DeltaTracker;F)V"))
    private void sigma$render2D(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
        EventBus.call(new EventRender2D(deltaTracker.getGameTimeDeltaPartialTick(false), Util.getNanos()));
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void sigma$releaseTextures(CallbackInfo ci) {
        Client.releaseTextures();
        TextReplacer.endFrame();
    }
}
