package com.mentalfrostbyte.mixin.pvpqol;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.player.qol.SmartDisconnect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.chat.report.Report;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Predicate;

/**
 * SmartDisconnect. The pause menu's Disconnect button runs its action through
 * {@code ReportingContext.draftReportHandled(..., quitToTitle = true, canHandle)}; this asks first and, on "Disconnect",
 * runs that call again unchanged. The 4-argument overload forwards to this one, so only this one is hooked.
 */
@Mixin(ReportingContext.class)
abstract class ReportingContextMixin {
    @Unique
    private boolean sigmaPvpQol$confirmed;

    @Inject(method = "draftReportHandled(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/screens/Screen;Ljava/lang/Runnable;ZLjava/util/function/Predicate;)V",
            at = @At("HEAD"), cancellable = true)
    private void sigmaPvpQol$confirm(Minecraft minecraft, Screen lastScreen, Runnable onDiscard, boolean quitToTitle,
                                     Predicate<Report> canHandle, CallbackInfo ci) {
        if (!quitToTitle || !(lastScreen instanceof PauseScreen) || this.sigmaPvpQol$confirmed || SmartDisconnect.active() == null) {
            return;
        }

        ci.cancel();
        ReportingContext self = (ReportingContext) (Object) this;
        minecraft.gui.setScreen(new ConfirmScreen(
                disconnect -> {
                    if (disconnect) {
                        this.sigmaPvpQol$confirmed = true;
                        try {
                            self.draftReportHandled(minecraft, lastScreen, onDiscard, true, canHandle);
                        } finally {
                            this.sigmaPvpQol$confirmed = false;
                        }
                    } else {
                        minecraft.gui.setScreen(lastScreen);
                    }
                },
                Component.literal(JelloText.t("mixin.disconnect.title", "Disconnect?")),
                Component.literal(JelloText.t("mixin.disconnect.body", "Leave the current world or server?")),
                Component.literal(JelloText.t("mixin.disconnect.yes", "Disconnect")),
                Component.literal(JelloText.t("mixin.disconnect.cancel", "Cancel"))));
    }
}
