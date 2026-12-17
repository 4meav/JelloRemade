package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Jello Legit's one switch per server, "Party positions here": live positions both ways, shared pins and pings, and the
 * party list's distances. Off until the player allows a server; a server in {@link ServerRules}' list stays off with no
 * way around it. Kept in {@code sigma5/config.json} as {@code "legitPartyServers"} (host to a small record), apart from
 * Jello's {@code "networkPositionServers"}, so a choice made in Jello does not carry into Legit.
 */
public final class LegitServers {
    private static final String KEY = "legitPartyServers";
    private static final String ASK = "legitPartyAsk";

    /** How a server got its entry: allowed or turned off by a switch, "Not now" on the ask, or its rules. */
    public enum How {
        SWITCH, NOT_NOW, RULES
    }

    /** One server decided so far. {@code at} is when, {@link System#currentTimeMillis()}. */
    public record Entry(String host, boolean allowed, long at, How how) {
    }

    private LegitServers() {
    }

    public static String host(String address) {
        String host = ServerAddress.parseString(address).getHost().toLowerCase(Locale.ROOT);
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }

    private static @Nullable JsonObject map() {
        return NetJson.obj(Client.getInstance().config, KEY);
    }

    public static @Nullable Entry entry(String address) {
        JsonObject map = map();
        String host = host(address);
        JsonObject o = map == null ? null : NetJson.obj(map, host);
        return o == null ? null : read(host, o);
    }

    private static Entry read(String host, JsonObject o) {
        How how;
        try {
            how = How.valueOf(NetJson.str(o, "how", "SWITCH"));
        } catch (IllegalArgumentException e) {
            how = How.SWITCH;
        }

        return new Entry(host, NetJson.bool(o, "allowed", false), NetJson.num(o, "at", 0L), how);
    }

    /** Whether party positions, pins and pings go both ways on this server in Legit. */
    public static boolean allowed(String address) {
        if (ServerRules.restricted(address)) {
            return false;
        }

        Entry entry = entry(address);
        return entry != null && entry.allowed();
    }

    /** True once the player has answered for this server (or its rules did). */
    public static boolean decided(String address) {
        return entry(address) != null;
    }

    public static void set(String address, boolean allowed, How how) {
        put(address, allowed, System.currentTimeMillis(), how);
    }

    /** {@link #set} with the time it happened, for dev shots. */
    public static void put(String address, boolean allowed, long at, How how) {
        JsonObject config = Client.getInstance().config;
        if (config == null || address.isEmpty()) {
            return;
        }

        JsonObject map = NetJson.obj(config, KEY);
        if (map == null) {
            map = new JsonObject();
            config.add(KEY, map);
        }

        JsonObject o = new JsonObject();
        o.addProperty("allowed", allowed && !ServerRules.restricted(address));
        o.addProperty("at", at);
        o.addProperty("how", how.name());
        map.add(host(address), o);
    }

    /** Every server decided so far, allowed first, then off, then locked by rules. */
    public static List<Entry> all() {
        JsonObject map = map();
        List<Entry> out = new ArrayList<>();
        if (map != null) {
            for (Map.Entry<String, JsonElement> e : map.entrySet()) {
                if (e.getValue().isJsonObject()) {
                    out.add(read(e.getKey(), e.getValue().getAsJsonObject()));
                }
            }
        }

        // allowed first, then turned off or not now, then the ones a server's rules lock; newest first in each
        out.sort(Comparator.comparingInt((Entry e) -> e.allowed() ? 0 : e.how() == How.RULES ? 2 : 1)
                .thenComparing(Comparator.comparingLong(Entry::at).reversed()));
        return out;
    }

    /** "Ask when I join a party on a new server": on until the player turns it off. */
    public static boolean ask() {
        return NetJson.bool(Client.getInstance().config, ASK, true);
    }

    public static void setAsk(boolean value) {
        JsonObject config = Client.getInstance().config;
        if (config != null) {
            config.addProperty(ASK, value);
        }
    }

    /** For dev shots: forget every choice. */
    public static void clear() {
        JsonObject config = Client.getInstance().config;
        if (config != null) {
            config.remove(KEY);
            config.remove(ASK);
        }
    }
}
