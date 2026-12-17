package com.mentalfrostbyte.jello.network;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.network.ui.Toasts;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Jello Legit with ViaFabricPlus loaded: a server whose rules ban multi-version mods ({@link ServerRules.Server#bansVersionMods})
 * is warned about before joining. Every join goes through {@code ConnectScreen.startConnecting} ({@code mixin.via.ConnectScreenViaMixin}):
 * the server list, direct connect, a friend's Orbit invite, quick play. Instead of connecting, the Legit notice card asks
 * "Join anyway" or "Cancel". "Join anyway" connects and is not asked again for that host until the game restarts, so
 * AutoReconnect doesn't ask on every retry. Jello Multiplayer also marks such a server before you click ({@link #bannedHere}).
 * <p>
 * The warning is about having the mod: picking 26.3 in the Jello Portal doesn't avoid it. Jello mode is not warned, like every
 * other server-rules notice. Client thread only.
 */
public final class ViaJoinWarning {
    /** Hosts the player chose "Join anyway" for, until the game restarts. */
    private static final Set<String> ALLOWED = new HashSet<>();
    /** {@link #bannedHere} in Jello Legit by address (the server list asks every frame); the rules file never changes. */
    private static final Map<String, Optional<ServerRules.Server>> BANNED = new HashMap<>();

    private ViaJoinWarning() {
    }

    /** The decision, without game state: Jello Legit, ViaFabricPlus loaded, and the server's rules ban it. */
    static boolean warns(boolean legit, boolean viaLoaded, ServerRules.@Nullable Server server) {
        return legit && viaLoaded && server != null && server.bansVersionMods();
    }

    /**
     * The server on file for {@code address} when joining it would be warned about (Jello Legit, ViaFabricPlus loaded, its rules
     * ban it), else null. Also after "Join anyway": the server list keeps saying so.
     */
    public static ServerRules.@Nullable Server bannedHere(String address) {
        if (address.isBlank()) {
            return null;
        }
        Client client = Client.getInstance();
        if (client == null || client.clientMode != ClientMode.LEGIT || !ViaCompat.isLoaded()) {
            return null;
        }
        return BANNED.computeIfAbsent(address, a -> {
            ServerRules.Server server = ServerRules.server(a);
            return warns(true, true, server) ? Optional.of(server) : Optional.empty();
        }).orElse(null);
    }

    /**
     * From the head of {@code ConnectScreen.startConnecting}: true when the join was stopped and the card shown instead. Its
     * "Join anyway" starts the same connection again, which then passes.
     */
    public static boolean intercept(Screen parent, Minecraft minecraft, ServerAddress address, ServerData data, boolean quickPlay) {
        String host = host(address);
        if (ALLOWED.contains(host)) {
            return false;
        }
        ServerRules.Server server = bannedHere(address.getHost());
        if (server == null) {
            return false;
        }
        Toasts.viaBanned(server, host, () -> {
            ALLOWED.add(host);
            ConnectScreen.startConnecting(parent, minecraft, address, data, quickPlay, null);
        });
        return true;
    }

    private static String host(ServerAddress address) {
        String host = address.getHost().toLowerCase(Locale.ROOT);
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }

    /** For dev shots and tests: forget every "Join anyway". */
    public static void forgetAllowed() {
        ALLOWED.clear();
    }
}
