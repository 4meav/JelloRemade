package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * NoRender HUD parts. Old NoServerInfo cancelled the boss-bar and scoreboard packets, which corrupted client state;
 * here only the drawing is skipped. Also the pumpkin, powder-snow, portal and nausea overlays.
 */
@Mixin(Hud.class)
public abstract class HudMixin {
    @Inject(method = "extractBossOverlay", at = @At("HEAD"), cancellable = true)
    private void sigma$noBossBar(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (VisualsHooks.noBossBar) {
            ci.cancel();
        }
    }

    @Inject(method = "extractScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void sigma$noScoreboard(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (VisualsHooks.noScoreboard) {
            ci.cancel();
        }
    }

    @WrapWithCondition(
        method = "extractCameraOverlays",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractTextureOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;F)V")
    )
    private boolean sigma$textureOverlay(Hud hud, GuiGraphicsExtractor graphics, Identifier texture, float alpha) {
        if (texture.getPath().contains("powder_snow")) {
            return !VisualsHooks.noPowderSnowOverlay;
        }

        return !VisualsHooks.noPumpkinOverlay;
    }

    @WrapWithCondition(
        method = "extractCameraOverlays",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractPortalOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;F)V")
    )
    private boolean sigma$portalOverlay(Hud hud, GuiGraphicsExtractor graphics, float alpha) {
        return !VisualsHooks.noPortalOverlay;
    }

    @WrapWithCondition(
        method = "extractCameraOverlays",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractConfusionOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;F)V")
    )
    private boolean sigma$nauseaOverlay(Hud hud, GuiGraphicsExtractor graphics, float strength) {
        return !VisualsHooks.noNausea;
    }
}
