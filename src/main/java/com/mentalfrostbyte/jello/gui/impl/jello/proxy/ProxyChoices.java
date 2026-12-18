package com.mentalfrostbyte.jello.gui.impl.jello.proxy;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.proxy.ProxyEntry;
import com.mentalfrostbyte.jello.network.proxy.ProxyStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * What board 04 shows for a server address: the card's tag, the panel's picker field and menu, the direct-connect
 * chip. The choice is kept per address, so a saved server and a direct connect to the same address share it.
 */
public final class ProxyChoices {
    private ProxyChoices() {
    }

    /** A card tag: "via Office HTTP" (blue) or "no proxy" (grey). */
    public record Tag(String text, boolean proxy) {
    }

    /** The card's tag, only when the server doesn't follow the account (the default shows nothing). */
    public static @Nullable Tag cardTag(String address) {
        ProxyStore store = ProxyStore.get();
        return switch (store.serverChoice(address)) {
            case ProxyStore.FollowAccount f -> null;
            case ProxyStore.NoProxy n -> new Tag(JelloText.t("proxy.ui.noProxyTag", "no proxy"), false);
            case ProxyStore.UseProxy u -> {
                ProxyEntry proxy = store.find(u.id());
                yield proxy == null ? null : new Tag(JelloText.t("proxy.ui.via", "via {0}", proxy.label()), true);
            }
        };
    }

    /** The picker field's text: the choice and a hint after it. */
    public record Field(String label, String hint, boolean proxy) {
    }

    public static Field field(String address, boolean lan) {
        ProxyStore store = ProxyStore.get();
        return switch (store.serverChoice(address)) {
            case ProxyStore.FollowAccount f -> {
                ProxyEntry now = lan ? null : accountProxy();
                yield new Field(JelloText.t("proxy.ui.account", "Account's proxy"), accountHint(now, lan), now != null);
            }
            case ProxyStore.NoProxy n -> new Field(JelloText.t("proxy.ui.none", "No proxy"), JelloText.t("proxy.ui.direct", "connect directly"), false);
            case ProxyStore.UseProxy u -> {
                // deleting a proxy clears the choices that named it, so it is always there
                ProxyEntry proxy = store.find(u.id());
                yield new Field(proxy == null ? u.id() : proxy.label(), JelloText.t("proxy.ui.serverChoice", "this server's choice"), true);
            }
        };
    }

    /** The direct-connect chip: "Account's proxy", "No proxy" or the proxy's name. */
    public static Field chip(String address) {
        if (address.isBlank()) {
            return new Field(JelloText.t("proxy.ui.account", "Account's proxy"), "", accountProxy() != null);
        }
        Field field = field(address, false);
        return new Field(field.label(), "", field.proxy());
    }

    /** The menu: Account's proxy, No proxy, each proxy, Manage proxies…; a pick is kept for {@code address}. */
    public static List<ProxyPicker.Item> items(String address, boolean lan) {
        ProxyStore store = ProxyStore.get();
        ProxyStore.ServerChoice choice = store.serverChoice(address);
        List<ProxyPicker.Item> items = new ArrayList<>();
        items.add(ProxyPicker.Item.of(JelloText.t("proxy.ui.account", "Account's proxy"), accountHint(lan ? null : accountProxy(), lan),
                choice instanceof ProxyStore.FollowAccount, () -> store.setServerChoice(address, ProxyStore.FOLLOW_ACCOUNT)));
        items.add(ProxyPicker.Item.of(JelloText.t("proxy.ui.none", "No proxy"), JelloText.t("proxy.ui.direct", "connect directly"),
                choice instanceof ProxyStore.NoProxy, () -> store.setServerChoice(address, ProxyStore.NO_PROXY)));
        String chosen = choice instanceof ProxyStore.UseProxy u ? u.id() : null;
        ProxyPicker.addProxies(items, chosen, id -> store.setServerChoice(address, new ProxyStore.UseProxy(id)));
        return items;
    }

    /** "CONNECT TO JELLO TEST THROUGH". */
    public static String menuTitle(String serverName) {
        return JelloText.t("proxy.ui.connectThrough", "Connect to {0} through", serverName).toUpperCase(Locale.ROOT);
    }

    private static String accountHint(@Nullable ProxyEntry now, boolean lan) {
        if (lan) {
            return JelloText.t("proxy.ui.lanDirect", "LAN games connect directly");
        }
        return now == null ? JelloText.t("proxy.ui.nowNone", "now: no proxy") : JelloText.t("proxy.ui.now", "now: {0}", now.label());
    }

    /** The signed-in account's proxy, or null. */
    public static @Nullable ProxyEntry accountProxy() {
        User user = Minecraft.getInstance().getUser();
        UUID uuid = user == null ? null : user.getProfileId();
        ProxyStore store = ProxyStore.get();
        return store.find(store.accountProxy(uuid));
    }
}
