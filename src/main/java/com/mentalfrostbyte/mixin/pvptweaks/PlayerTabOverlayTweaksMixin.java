package com.mentalfrostbyte.mixin.pvptweaks;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.module.impl.render.BetterTab;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Tab Editor options of BetterTab: row colour, yourself first, no heads, no header and footer. Each reads the module
 * through {@link BetterTab#active} and is vanilla while the option is off.
 */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayTweaksMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @ModifyExpressionValue(
        method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;getBackgroundColor(I)I")
    )
    private int sigmaTweaks$rowColor(int color) {
        BetterTab tab = BetterTab.active;
        if (tab == null || !tab.getBooleanValueFromSettingName("Custom row color")) {
            return color;
        }

        int alpha = Math.round(tab.getNumberValueBySettingName("Row opacity") * 2.55F);
        return ARGB.color(alpha, ((ColorSetting) tab.getSettingMap().get("Row color")).getCurrentValue());
    }

    @ModifyReturnValue(method = "getPlayerInfos", at = @At("RETURN"))
    private List<PlayerInfo> sigmaTweaks$selfFirst(List<PlayerInfo> infos) {
        BetterTab tab = BetterTab.active;
        if (tab == null || !tab.getBooleanValueFromSettingName("Self first") || this.minecraft.player == null) {
            return infos;
        }

        java.util.UUID self = this.minecraft.player.getUUID();
        for (int i = 1; i < infos.size(); i++) {
            if (infos.get(i).getProfile().id().equals(self)) {
                List<PlayerInfo> moved = new ArrayList<>(infos);
                moved.add(0, moved.remove(i));
                return moved;
            }
        }
        return infos;
    }

    @ModifyExpressionValue(
        method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;onlineMode()Z")
    )
    private boolean sigmaTweaks$heads(boolean showHeads) {
        BetterTab tab = BetterTab.active;
        return showHeads && (tab == null || !tab.getBooleanValueFromSettingName("Hide heads"));
    }

    @ModifyExpressionValue(
        method = "extractRenderState",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;header:Lnet/minecraft/network/chat/Component;", opcode = 180)
    )
    private @Nullable Component sigmaTweaks$header(@Nullable Component header) {
        BetterTab tab = BetterTab.active;
        return tab != null && tab.getBooleanValueFromSettingName("Hide header and footer") ? null : header;
    }

    @ModifyExpressionValue(
        method = "extractRenderState",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;footer:Lnet/minecraft/network/chat/Component;", opcode = 180)
    )
    private @Nullable Component sigmaTweaks$footer(@Nullable Component footer) {
        BetterTab tab = BetterTab.active;
        return tab != null && tab.getBooleanValueFromSettingName("Hide header and footer") ? null : footer;
    }
}
