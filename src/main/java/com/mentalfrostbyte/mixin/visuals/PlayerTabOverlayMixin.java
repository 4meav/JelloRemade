package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.render.BetterTab;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** BetterTab: list size, column height, highlighted names and the ping in milliseconds. Off: vanilla. */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    private static final int SIGMA$SELF_COLOR = 0x5FB7FF;
    private static final int SIGMA$FRIEND_COLOR = 0x55FF55;

    @Shadow
    @Final
    private Minecraft minecraft;

    @ModifyConstant(method = "getPlayerInfos", constant = @Constant(longValue = 80L))
    private long sigma$tabSize(long max) {
        BetterTab tab = BetterTab.active;
        return tab == null ? max : (long) tab.getNumberValueBySettingName("Tab size");
    }

    @ModifyConstant(method = "extractRenderState", constant = @Constant(intValue = 20))
    private int sigma$columnHeight(int rows) {
        BetterTab tab = BetterTab.active;
        return tab == null ? rows : Math.max(1, (int) tab.getNumberValueBySettingName("Column height"));
    }

    /** The ping column's width: room for "999" instead of the 13-pixel bars. */
    @ModifyConstant(method = "extractRenderState", constant = @Constant(intValue = 13))
    private int sigma$pingWidth(int width) {
        BetterTab tab = BetterTab.active;
        if (tab == null || !tab.getBooleanValueFromSettingName("Accurate latency")) {
            return width;
        }
        return Math.max(width, this.minecraft.font.width("9999") + 2);
    }

    @ModifyReturnValue(method = "getNameForDisplay", at = @At("RETURN"))
    private Component sigma$highlight(Component name, PlayerInfo info) {
        BetterTab tab = BetterTab.active;
        if (tab == null) {
            return name;
        }

        boolean self = this.minecraft.player != null && info.getProfile().id().equals(this.minecraft.player.getUUID());
        if (self && tab.getBooleanValueFromSettingName("Highlight self")) {
            return name.copy().withColor(SIGMA$SELF_COLOR);
        }

        if (!self && tab.getBooleanValueFromSettingName("Highlight friends")
                && Client.getInstance().friendManager.isFriend(info.getProfile().name())) {
            return name.copy().withColor(SIGMA$FRIEND_COLOR);
        }
        return name;
    }

    @Inject(method = "extractPingIcon", at = @At("HEAD"), cancellable = true)
    private void sigma$pingText(GuiGraphicsExtractor graphics, int width, int x, int y, PlayerInfo info, CallbackInfo ci) {
        BetterTab tab = BetterTab.active;
        if (tab == null || !tab.getBooleanValueFromSettingName("Accurate latency") || info.getLatency() < 0) {
            return;
        }

        int latency = info.getLatency();
        int color = latency < 150 ? 0xFF55FF55 : latency < 300 ? 0xFFFFFF55 : latency < 600 ? 0xFFFFAA00 : 0xFFFF5555;
        String text = String.valueOf(Math.min(latency, 9999));
        graphics.text(this.minecraft.font, text, x + width - 1 - this.minecraft.font.width(text), y, color, true);
        ci.cancel();
    }
}
