package com.mentalfrostbyte.jello.network.proxy;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * No Addons mode never uses proxies. A join that would go through one in Jello or Jello Legit (the server's choice or the
 * account's proxy) asks first, on Minecraft's own confirm screen: "Join directly" or "Cancel". "Join directly" isn't asked
 * again for that address until the game restarts, so retries don't ask each time. A server transfer is never stopped.
 * Client thread only.
 */
public final class ProxyNoAddonsWarning {
    /** Addresses the player chose "Join directly" for, until the game restarts. */
    private static final Set<String> ALLOWED = new HashSet<>();

    private ProxyNoAddonsWarning() {
    }

    /** The decision, without game state: No Addons mode, a proxy Jello would use, not already allowed. */
    static boolean warns(@Nullable ClientMode mode, ProxyRoutes.@Nullable Pick pick, boolean allowed) {
        return mode == ClientMode.NOADDONS && pick != null && !allowed;
    }

    /**
     * From the head of {@code ConnectScreen.startConnecting}: true when the join was stopped and the question shown
     * instead. "Join directly" starts the same join again, which then passes.
     */
    public static boolean intercept(Screen parent, Minecraft minecraft, ServerAddress address, @Nullable ServerData data, boolean quickPlay) {
        Client client = Client.getInstance();
        ClientMode mode = client == null ? null : client.clientMode;
        if (mode != ClientMode.NOADDONS) {
            return false;
        }
        String key = address.getHost().toLowerCase(Locale.ROOT) + ":" + address.getPort();
        ProxyRoutes.Pick pick = ProxyRoutes.wouldPick(data, address);
        if (!warns(mode, pick, ALLOWED.contains(key))) {
            return false;
        }
        ProxyEntry entry = ProxyStore.get().find(pick.id());
        String name = entry == null ? JelloText.t("proxy.deleted", "Deleted proxy") : entry.label();
        String who = pick.source() == ProxyRoute.Source.SERVER
                ? JelloText.t("proxy.noAddons.server", "this server's choice")
                : JelloText.t("proxy.noAddons.account", "this account's proxy");
        minecraft.gui.setScreen(new ConfirmScreen(
                join -> {
                    if (join) {
                        ALLOWED.add(key);
                        ConnectScreen.startConnecting(parent, minecraft, address, data, quickPlay, null);
                    } else {
                        minecraft.gui.setScreen(parent);
                    }
                },
                Component.literal(JelloText.t("proxy.noAddons.title", "No Addons mode doesn't use proxies")),
                Component.literal(JelloText.t("proxy.noAddons.body",
                        "In Jello, this join goes through the proxy \"{0}\" ({1}). No Addons mode connects directly, so the server sees your own address.",
                        name, who)),
                Component.literal(JelloText.t("proxy.noAddons.join", "Join directly")),
                CommonComponents.GUI_CANCEL));
        return true;
    }

    /** For dev shots and tests: forget every "Join directly". */
    public static void forgetAllowed() {
        ALLOWED.clear();
    }
}
