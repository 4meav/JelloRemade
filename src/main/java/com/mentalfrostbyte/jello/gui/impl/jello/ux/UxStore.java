package com.mentalfrostbyte.jello.gui.impl.jello.ux;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lane UX's own small state file, {@code sigma5/ux.json} in Sigma's config dir: whether the welcome tour was seen, the
 * version whose changelog was last seen, the
 * mode kept by "Remember my choice" on the mode-select screen, the Spotlight pins and recent results, the last status of the servers that were pinged, and the status pill's popup switches (totem pops, module toggles). Separate from config.json so UX never races the client's config writer.
 */
public final class UxStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static boolean loaded;
    private static boolean welcomeSeen;
    /** "fresh" or "update": how Jello 6 first found this folder. */
    private static String welcomeInstall;
    /** The client version whose changelog was last seen; null before any. */
    private static String changelogSeen;
    /** The mode "Remember my choice" kept ({@code ClientMode} name), started without asking; null asks every start. */
    private static String rememberedMode;
    /** The mode picked last time on the mode-select screen ({@code ClientMode} name), remembered or not; null before any. */
    private static String lastMode;
    private static boolean pillTotems = true;
    private static boolean pillToggles = true;
    private static final Set<String> PINS = new LinkedHashSet<>();
    /** Keys of Spotlight results run lately, most recent first. */
    private static final List<String> RECENTS = new ArrayList<>();
    private static final int MAX_RECENTS = 20;
    private static final Map<String, ServerPing> PINGS = new LinkedHashMap<>();
    private static final int MAX_PINGS = 64;

    /** A server's last status; {@code ms} below 0 means it did not answer. {@code version} may be empty. */
    public record ServerPing(long ms, int online, int max, String version, long at) {
    }

    private UxStore() {
    }

    public static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("ux.json");
    }

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path file = file();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (root.isJsonObject()) {
                JsonObject json = root.getAsJsonObject();
                welcomeSeen = json.has("welcomeSeen") && json.get("welcomeSeen").getAsBoolean();
                welcomeInstall = json.has("welcomeInstall") ? json.get("welcomeInstall").getAsString() : null;
                changelogSeen = json.has("changelogSeen") ? json.get("changelogSeen").getAsString() : null;
                rememberedMode = json.has("rememberedMode") ? json.get("rememberedMode").getAsString() : null;
                lastMode = json.has("lastMode") ? json.get("lastMode").getAsString() : null;
                pillTotems = !json.has("pillTotems") || json.get("pillTotems").getAsBoolean();
                pillToggles = !json.has("pillToggles") || json.get("pillToggles").getAsBoolean();
                if (json.has("pins") && json.get("pins").isJsonArray()) {
                    for (JsonElement pin : json.getAsJsonArray("pins")) {
                        PINS.add(pin.getAsString());
                    }
                }
                if (json.has("serverPings") && json.get("serverPings").isJsonObject()) {
                    for (var entry : json.getAsJsonObject("serverPings").entrySet()) {
                        PINGS.put(entry.getKey(), GSON.fromJson(entry.getValue(), ServerPing.class));
                    }
                }
                if (json.has("recents") && json.get("recents").isJsonArray()) {
                    for (JsonElement recent : json.getAsJsonArray("recents")) {
                        if (RECENTS.size() < MAX_RECENTS && !RECENTS.contains(recent.getAsString())) {
                            RECENTS.add(recent.getAsString());
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("UX: could not read {}", file, e);
        }
    }

    private static void save() {
        JsonObject json = new JsonObject();
        json.addProperty("welcomeSeen", welcomeSeen);
        if (welcomeInstall != null) {
            json.addProperty("welcomeInstall", welcomeInstall);
        }
        if (changelogSeen != null) {
            json.addProperty("changelogSeen", changelogSeen);
        }
        if (rememberedMode != null) {
            json.addProperty("rememberedMode", rememberedMode);
        }
        if (lastMode != null) {
            json.addProperty("lastMode", lastMode);
        }
        json.addProperty("pillTotems", pillTotems);
        json.addProperty("pillToggles", pillToggles);
        JsonArray pins = new JsonArray();
        PINS.forEach(pins::add);
        json.add("pins", pins);
        JsonArray recents = new JsonArray();
        RECENTS.forEach(recents::add);
        json.add("recents", recents);
        json.add("serverPings", GSON.toJsonTree(PINGS));
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(json), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("UX: could not write {}", file, e);
        }
    }

    /** The Jello 6 welcome tour was finished or skipped. */
    public static boolean welcomeSeen() {
        load();
        return welcomeSeen;
    }

    public static void setWelcomeSeen(boolean seen) {
        load();
        welcomeSeen = seen;
        save();
    }

    /** "fresh" or "update", as decided on the first start of Jello 6; null before. */
    public static String welcomeInstall() {
        load();
        return welcomeInstall;
    }

    public static void setWelcomeInstall(String install) {
        load();
        welcomeInstall = install;
        save();
    }

    /** The client version ("6.0.0") whose changelog was last seen; null when none was. */
    public static String changelogSeen() {
        load();
        return changelogSeen;
    }

    /** {@code version} null forgets it (captures only). */
    public static void setChangelogSeen(String version) {
        load();
        changelogSeen = version;
        save();
    }

    /** The mode "Remember my choice" kept (a {@code ClientMode} name), or null when the screen asks every start. */
    public static String rememberedMode() {
        load();
        return rememberedMode;
    }

    /** {@code mode} null forgets it. */
    public static void setRememberedMode(String mode) {
        load();
        if (java.util.Objects.equals(rememberedMode, mode)) {
            return;
        }
        rememberedMode = mode;
        save();
    }

    /** The mode picked last time (a {@code ClientMode} name), or null before the first pick. */
    public static String lastMode() {
        load();
        return lastMode;
    }

    public static void setLastMode(String mode) {
        load();
        if (java.util.Objects.equals(lastMode, mode)) {
            return;
        }
        lastMode = mode;
        save();
    }

    public static boolean isPinned(String key) {
        load();
        return PINS.contains(key);
    }

    /** Pins or unpins; returns the new state. */
    public static boolean togglePin(String key) {
        load();
        boolean pinned = !PINS.remove(key);
        if (pinned) {
            PINS.add(key);
        }
        save();
        return pinned;
    }

    public static List<String> pins() {
        load();
        return new ArrayList<>(PINS);
    }

    /** The last status a ping of {@code address} gave, or null when it was never pinged. */
    public static ServerPing serverPing(String address) {
        load();
        return PINGS.get(address.toLowerCase(java.util.Locale.ROOT));
    }

    /** Remembers a ping's answer (the Multiplayer screen's), for the Spotlight's server rows. */
    public static void setServerPing(String address, ServerPing ping) {
        load();
        String key = address.toLowerCase(java.util.Locale.ROOT);
        ServerPing old = PINGS.remove(key);
        PINGS.put(key, ping);
        while (PINGS.size() > MAX_PINGS) {
            PINGS.remove(PINGS.keySet().iterator().next());
        }
        // The Multiplayer screen pings the selected server every few seconds: only write when something worth keeping changed.
        if (old == null || old.online() != ping.online() || (old.ms() < 0) != (ping.ms() < 0) || ping.at() - old.at() > 60_000L) {
            save();
        }
    }

    public static void removeRecent(String key) {
        load();
        if (RECENTS.remove(key)) {
            save();
        }
    }

    /** Spotlight results run lately, most recent first (read-only view). */
    public static List<String> recents() {
        load();
        return java.util.Collections.unmodifiableList(RECENTS);
    }

    /** Moves {@code key} to the front of the recent results. */
    public static void addRecent(String key) {
        load();
        if (!RECENTS.isEmpty() && RECENTS.get(0).equals(key)) {
            return;
        }
        RECENTS.remove(key);
        RECENTS.add(0, key);
        while (RECENTS.size() > MAX_RECENTS) {
            RECENTS.remove(RECENTS.size() - 1);
        }
        save();
    }

    /** Status pill: show totem-pop popups (default on). */
    public static boolean pillTotems() {
        load();
        return pillTotems;
    }

    public static void setPillTotems(boolean on) {
        load();
        pillTotems = on;
        save();
    }

    /** Status pill: show module on/off popups (default on). */
    public static boolean pillToggles() {
        load();
        return pillToggles;
    }

    public static void setPillToggles(boolean on) {
        load();
        pillToggles = on;
        save();
    }
}
