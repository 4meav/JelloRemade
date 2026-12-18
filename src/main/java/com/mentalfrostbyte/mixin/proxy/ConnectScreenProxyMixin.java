package com.mentalfrostbyte.mixin.proxy;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.proxy.ProxyNoAddonsWarning;
import com.mentalfrostbyte.jello.network.proxy.ProxyRoutes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The connect screen and proxies. No Addons mode: a join that would use a proxy in Jello asks first
 * ({@link ProxyNoAddonsWarning}). Every join starts here (server list, direct connect, quick play, AutoReconnect); a
 * transfer is the server moving you on and is never stopped. In Jello, a join through a proxy says "via <name>" under
 * the status line (board 05); a direct join shows nothing.
 */
@Mixin(ConnectScreen.class)
public abstract class ConnectScreenProxyMixin extends Screen {
    @Unique
    private static final int JELLO_PROXY$VIA_COLOR = 0xFF9EC5FF;

    protected ConnectScreenProxyMixin(Component title) {
        super(title);
    }

    @Inject(method = "startConnecting", at = @At("HEAD"), cancellable = true)
    private static void jelloProxy$warnNoAddons(Screen parent, Minecraft minecraft, ServerAddress hostAndPort, ServerData data,
                                                boolean isQuickPlay, @Nullable TransferState transferState, CallbackInfo ci) {
        if (transferState == null && ProxyNoAddonsWarning.intercept(parent, minecraft, hostAndPort, data, isQuickPlay)) {
            ci.cancel();
            return;
        }
        ProxyRoutes.joinStarting();
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void jelloProxy$via(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        String via = ProxyRoutes.viaLabel();
        if (via != null) {
            graphics.centeredText(this.font, Component.literal(JelloText.t("proxy.connect.via", "via {0}", via)), this.width / 2,
                    this.height / 2 - 50 + this.font.lineHeight + 3, JELLO_PROXY$VIA_COLOR);
        }
    }
}
