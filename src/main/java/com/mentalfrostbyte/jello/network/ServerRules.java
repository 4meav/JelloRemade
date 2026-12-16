package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

import java.util.List;
import java.util.Locale;

/**
 * Which servers get party positions. Large servers whose rules restrict minimaps and radars are off unless the player turns
 * sharing on for that server; the choice is kept in {@code sigma5/config.json} as {@code "networkPositionServers"}.
 */
public final class ServerRules {
    private static final String KEY = "networkPositionServers";
    private static final List<String> RESTRICTED = List.of("hypixel.net", "hypixel.io", "mccisland.net", "cubecraft.net",
            "cubecraftgames.com", "wynncraft.com", "2b2t.org");

    private ServerRules() {
    }

    private static String host(String address) {
        String host = ServerAddress.parseString(address).getHost().toLowerCase(Locale.ROOT);
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }

    public static boolean restricted(String address) {
        String host = host(address);
        return RESTRICTED.stream().anyMatch(domain -> host.equals(domain) || host.endsWith("." + domain));
    }

    public static boolean allowsPosition(String address) {
        JsonObject overrides = NetJson.obj(Client.getInstance().config, KEY);
        return NetJson.bool(overrides, host(address), !restricted(address));
    }

    public static void setAllowsPosition(String address, boolean allowed) {
        JsonObject config = Client.getInstance().config;
        if (config == null) {
            return;
        }

        JsonObject overrides = NetJson.obj(config, KEY);
        if (overrides == null) {
            overrides = new JsonObject();
            config.add(KEY, overrides);
        }

        overrides.addProperty(host(address), allowed);
    }
}
