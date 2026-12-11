package com.mentalfrostbyte.jello.gui.impl.others;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/**
 * The disconnected screen's "Reconnect" button (upstream: patched {@code DisconnectedScreen} plus
 * {@code AutoReconnect.serverData}). The UI is lane C2's ({@code mixin.menus.DisconnectedScreenMixin}); the logic is
 * lane M7's {@code AutoReconnect}, agreed as four static hooks: {@code showReconnectButton()}, {@code canReconnect()},
 * {@code getReconnectButtonLabel()} and {@code reconnect(DisconnectedScreen)}.
 * <p>TODO(merge): once M7's {@code AutoReconnect} is on main, each method here forwards to its hook, and
 * {@code mixin.menus.ConnectScreenMixin} plus {@link #record} go (M7's {@code mixin.misc.ConnectScreenMixin} records
 * the server). Until then this is a stand-alone version: button always shown, no countdown.
 */
public final class Reconnect {
    private static volatile ServerData lastServer;
    private static volatile ServerAddress lastAddress;

    private Reconnect() {
    }

    /** Called at the start of every {@code ConnectScreen.startConnecting}. */
    public static void record(ServerAddress address, ServerData server) {
        lastAddress = address;
        lastServer = server;
    }

    /** {@code AutoReconnect.showReconnectButton()}: its "Reconnect button" setting, read even when the module is off. */
    public static boolean showButton() {
        return true;
    }

    /** {@code AutoReconnect.canReconnect()}: the button is active only when a server is known. */
    public static boolean canReconnect() {
        return lastServer != null && lastAddress != null;
    }

    /** {@code AutoReconnect.getReconnectButtonLabel()}: "Reconnect", or "Reconnect (4)" during its countdown. */
    public static String label() {
        return "Reconnect";
    }

    /**
     * {@code AutoReconnect.reconnect(screen)}. PORT: upstream passed the disconnected screen itself as the
     * {@code ConnectingScreen} parent; M7 returns to its parent (the server list), so a second failure doesn't stack
     * disconnected screens.
     */
    public static void reconnect(DisconnectedScreen screen, Screen parent) {
        ServerData server = lastServer;
        ServerAddress address = lastAddress;
        if (server != null && address != null) {
            ConnectScreen.startConnecting(parent, Minecraft.getInstance(), address, server, false, null);
        }
    }
}
