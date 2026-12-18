package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.util.profile.ProfileRules;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Jello Legit's per-server allowance for a Jello-only module (legit-allow mockup boards 15 and 16). Only Surround is
 * Jello-only for now: Legit lists it under "Jello only" with a lock, and it stays off unless you allow it for the
 * server you are on. Stored in {@code config.json} (the Jello config) under {@value #KEY}, by module name, as a list
 * of normalized server addresses ({@link ProfileRules#normalizeAddress}: lower case, no default port, no trailing
 * dot), or {@value ProfileRules#SINGLEPLAYER} for singleplayer:
 * <pre>"legitAllowed": {"Surround": ["smp.example.net"]}</pre>
 */
public final class LegitAllowance {
    public static final String KEY = "legitAllowed";

    private LegitAllowance() {
    }

    /** True in Jello Legit for a Jello module it lists under "Jello only". */
    public static boolean jelloOnly(Module module) {
        return Client.getInstance().clientMode == ClientMode.LEGIT && module instanceof Surround;
    }

    /** True for a Jello-only module that is not allowed on the server you are on: it cannot be turned on. */
    public static boolean locked(Module module) {
        return jelloOnly(module) && !allowedHere(module);
    }

    /** The current server's key, or null when not in a world. */
    public static @Nullable String server() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hasSingleplayerServer()) {
            return ProfileRules.SINGLEPLAYER;
        }
        ServerData data = mc.getCurrentServer();
        return data == null ? null : ProfileRules.normalizeAddress(data.ip);
    }

    /** How a server key reads in the dialog and on the HUD. */
    public static String display(@Nullable String server) {
        if (server == null) {
            return JelloText.t("modtext.legitallowance.notOnServer", "Not on a server");
        }
        return server.equals(ProfileRules.SINGLEPLAYER) ? JelloText.t("modtext.legitallowance.singleplayer", "Singleplayer") : server;
    }

    public static boolean allowedHere(Module module) {
        String server = server();
        return server != null && servers(module).contains(server);
    }

    /** The servers the module is allowed on, in the order they were allowed. */
    public static List<String> servers(Module module) {
        List<String> servers = new ArrayList<>();
        JsonObject all = Client.getInstance().config.getAsJsonObject(KEY);
        JsonElement list = all == null ? null : all.get(module.getName());
        if (list != null && list.isJsonArray()) {
            for (JsonElement element : list.getAsJsonArray()) {
                servers.add(element.getAsString());
            }
        }
        return servers;
    }

    /** Allows the module on the current server (after the one-time confirm). */
    public static void allowHere(Module module) {
        String server = server();
        if (server == null) {
            return;
        }
        List<String> servers = servers(module);
        if (!servers.contains(server)) {
            servers.add(server);
            store(module, servers);
        }
    }

    /** Takes the current server's allowance back and turns the module off. */
    public static void disallowHere(Module module) {
        List<String> servers = servers(module);
        if (servers.remove(server())) {
            store(module, servers);
        }
        module.setEnabled(false);
    }

    /** Forgets every server the module was allowed on and turns it off. */
    public static void forget(Module module) {
        store(module, List.of());
        module.setEnabled(false);
    }

    private static void store(Module module, List<String> servers) {
        Client client = Client.getInstance();
        JsonObject all = client.config.getAsJsonObject(KEY);
        if (all == null) {
            all = new JsonObject();
            client.config.add(KEY, all);
        }
        if (servers.isEmpty()) {
            all.remove(module.getName());
        } else {
            JsonArray list = new JsonArray();
            servers.forEach(list::add);
            all.add(module.getName(), list);
        }
        client.saveClientData();
    }
}
