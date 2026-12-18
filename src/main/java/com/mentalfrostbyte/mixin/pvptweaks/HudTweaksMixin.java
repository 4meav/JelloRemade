package com.mentalfrostbyte.mixin.pvptweaks;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.BossBarTweaks;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.OverlaysTweaks;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.ScoreboardTweaks;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.TitlesTweaks;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.TweakHooks;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.chat.numbers.NumberFormat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Scoreboard, BossBar, Titles and Overlays (vignette) tweaks. Every hook wraps a vanilla call, so with the modules off
 * the calls go through unchanged. The wraps sit around the {@code Hud} methods NoRender and BossBar's Stacked style already
 * replace or cancel, so those keep working.
 */
@Mixin(Hud.class)
public abstract class HudTweaksMixin {
    @Shadow
    @Final
    private BossHealthOverlay bossOverlay;

    @Shadow
    private Component overlayMessageString;

    @Shadow
    private int overlayMessageTime;

    // ---- BossBar ----------------------------------------------------------------------------------------------------

    @WrapOperation(
        method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractBossOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V")
    )
    private void sigmaTweaks$bossBar(Hud hud, GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, Operation<Void> original) {
        BossBarTweaks module = TweakHooks.bossBar();
        if (module == null) {
            original.call(hud, graphics, deltaTracker);
            return;
        }

        int count = ((BossHealthOverlayAccessor) this.bossOverlay).sigmaTweaks$events().size();
        module.draw(graphics, count, () -> original.call(hud, graphics, deltaTracker));
    }

    // ---- Titles -----------------------------------------------------------------------------------------------------

    @WrapOperation(
        method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractTitle(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V")
    )
    private void sigmaTweaks$title(Hud hud, GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, Operation<Void> original) {
        TitlesTweaks module = TweakHooks.titles();
        if (module == null) {
            original.call(hud, graphics, deltaTracker);
            return;
        }

        module.drawTitle(graphics, () -> original.call(hud, graphics, deltaTracker));
    }

    @WrapOperation(
        method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractOverlayMessage(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V")
    )
    private void sigmaTweaks$actionBar(Hud hud, GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, Operation<Void> original) {
        TitlesTweaks module = TweakHooks.titles();
        if (module == null) {
            original.call(hud, graphics, deltaTracker);
            return;
        }

        int width = this.overlayMessageString == null || this.overlayMessageTime <= 0 ? 0 : hud.getFont().width(this.overlayMessageString);
        module.drawActionBar(graphics, width, () -> original.call(hud, graphics, deltaTracker));
    }

    @ModifyArg(
        method = "extractTitle",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;textWithBackdrop(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIII)V"),
        index = 5
    )
    private int sigmaTweaks$titleColor(int color) {
        TitlesTweaks module = TweakHooks.titles();
        return module == null ? color : module.titleColor(color);
    }

    @ModifyArg(
        method = "extractOverlayMessage",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;textWithBackdrop(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIII)V"),
        index = 5
    )
    private int sigmaTweaks$actionBarColor(int color) {
        TitlesTweaks module = TweakHooks.titles();
        return module == null ? color : module.actionBarColor(color);
    }

    // ---- Overlays: vignette -----------------------------------------------------------------------------------------

    @WrapWithCondition(
        method = "extractCameraOverlays",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractVignette(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/world/entity/Entity;)V")
    )
    private boolean sigmaTweaks$vignette(Hud hud, GuiGraphicsExtractor graphics, Entity camera) {
        OverlaysTweaks module = TweakHooks.overlays();
        return module == null || !module.hidesVignette();
    }

    // ---- Scoreboard -------------------------------------------------------------------------------------------------

    @WrapOperation(
        method = "extractScoreboardSidebar",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;displayScoreboardSidebar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/world/scores/Objective;)V")
    )
    private void sigmaTweaks$sidebar(Hud hud, GuiGraphicsExtractor graphics, Objective objective, Operation<Void> original) {
        ScoreboardTweaks module = TweakHooks.scoreboard();
        if (module == null) {
            original.call(hud, graphics, objective);
            return;
        }

        module.draw(graphics, () -> original.call(hud, graphics, objective));
    }

    /** "Hide numbers": a blank number format gives empty scores with no width, so the sidebar also gets narrower. */
    @WrapOperation(
        method = "displayScoreboardSidebar",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/scores/Objective;numberFormatOrDefault(Lnet/minecraft/network/chat/numbers/NumberFormat;)Lnet/minecraft/network/chat/numbers/NumberFormat;")
    )
    private NumberFormat sigmaTweaks$sidebarNumbers(Objective objective, NumberFormat fallback, Operation<NumberFormat> original) {
        ScoreboardTweaks module = TweakHooks.scoreboard();
        return module != null && module.hidesNumbers() ? BlankFormat.INSTANCE : original.call(objective, fallback);
    }

    @WrapOperation(
        method = "displayScoreboardSidebar",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V")
    )
    private void sigmaTweaks$sidebarFill(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int color, Operation<Void> original) {
        ScoreboardTweaks module = TweakHooks.scoreboard();
        original.call(graphics, x0, y0, x1, y1, module == null ? color : module.fill(x0, y0, x1, y1, color));
    }

    @WrapOperation(
        method = "displayScoreboardSidebar",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V")
    )
    private void sigmaTweaks$sidebarText(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int color, boolean shadow, Operation<Void> original) {
        ScoreboardTweaks module = TweakHooks.scoreboard();
        original.call(graphics, font, text, x, y, color, module == null ? shadow : module.textShadow(shadow));
    }
}
