package com.mentalfrostbyte.mixin.pvpqol;

import com.mentalfrostbyte.jello.module.impl.player.qol.SmartDisconnect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * SmartDisconnect. The pause menu's Disconnect button runs its action through
 * {@code ReportingContext.draftReportHandled(..., quitToTitle = true)}; this asks first and, on "Disconnect", runs
 * that call again unchanged.
 */
@Mixin(ReportingContext.class)
abstract class ReportingContextMixin {
    @Unique
    private boolean sigmaPvpQol$confirmed;

    @Inject(method = "draftReportHandled", at = @At("HEAD"), cancellable = true)
    private void sigmaPvpQol$confirm(Minecraft minecraft, Screen lastScreen, Runnable onDiscard, boolean quitToTitle, CallbackInfo ci) {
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
                            self.draftReportHandled(minecraft, lastScreen, onDiscard, true);
                        } finally {
                            this.sigmaPvpQol$confirmed = false;
                        }
                    } else {
                        minecraft.gui.setScreen(lastScreen);
                    }
                },
                Component.literal("Disconnect?"),
                Component.literal("Leave the current world or server?"),
                Component.literal("Disconnect"),
                Component.literal("Cancel")));
    }
}
