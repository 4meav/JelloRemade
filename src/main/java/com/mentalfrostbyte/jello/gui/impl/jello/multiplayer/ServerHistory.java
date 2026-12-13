package com.mentalfrostbyte.jello.gui.impl.jello.multiplayer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.config.ConfigIO;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Per-server play history for the Jello Multiplayer screen, {@code sigma5/server-history.json} (lane C2): time played,
 * when the server was last left, and where the player was when they left it. Recorded from the first run of this
 * version on; a server with no record shows none of these (nothing is guessed).
 * <ul>
 *   <li>A connection to a server (not singleplayer) starts a session at the join; leaving it, or quitting the game,
 *   adds the session's time and keeps the last position seen.</li>
 *   <li>The position is copied each client tick into plain fields (no allocation); it is written only at the leave.</li>
 *   <li>Keyed by the address as typed, lower case, without the default port.</li>
 * </ul>
 */
public final class ServerHistory {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FILE = "server-history.json";
    private static final int MAX_RECORDS = 200;

    /** One server's history. Fields are read on the client thread only. */
    public static final class Record {
        public final String key;
        public String ip;
        public String name;
        public long playMillis;
        /** When the last session ended (epoch ms); 0 when unknown. */
        public long lastPlayed;
        public boolean hasPosition;
        public int x;
        public int y;
        public int z;
        /** The dimension's path ("overworld", "the_nether"), or null. */
        public @Nullable String dimension;

        Record(String key) {
            this.key = key;
        }
    }

    private static final Map<String, Record> RECORDS = new LinkedHashMap<>();
    private static boolean installed;
    private static boolean loaded;
    private static @Nullable String sessionKey;
    private static @Nullable String sessionIp;
    private static @Nullable String sessionName;
    private static long sessionStart;
    private static boolean seenPosition;
    private static double lastX;
    private static double lastY;
    private static double lastZ;
    private static @Nullable String lastDimension;

    private ServerHistory() {
    }

    /** Registers the join, leave, tick and stop listeners once (from {@code AccountManager.init}). */
    public static void install() {
        if (installed) {
            return;
        }
        installed = true;
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> onClientThread(mc, () -> onJoin(mc)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> onClientThread(mc, () -> leave(false)));
        ClientTickEvents.END_CLIENT_TICK.register(ServerHistory::track);
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> leave(true));
    }

    /** The history of {@code ip}, or null when it was never played since history began. */
    public static @Nullable Record get(@Nullable String ip) {
        load();
        return ip == null ? null : RECORDS.get(key(ip));
    }

    /** Time played on {@code ip} in ms, the session in progress included; 0 when unknown. */
    public static long playMillis(@Nullable String ip) {
        Record record = get(ip);
        long total = record != null ? record.playMillis : 0L;
        if (ip != null && sessionKey != null && sessionKey.equals(key(ip))) {
            total += Math.max(0L, Util.getMillis() - sessionStart);
        }
        return total;
    }

    /** Servers played, most recently left first (a new list). */
    public static List<Record> recent() {
        load();
        List<Record> list = new ArrayList<>();
        for (Record record : RECORDS.values()) {
            if (record.lastPlayed > 0L) {
                list.add(record);
            }
        }
        list.sort((a, b) -> Long.compare(b.lastPlayed, a.lastPlayed));
        return list;
    }

    /** {@code ip} lower case, trimmed, without {@code :25565}. */
    public static String key(String ip) {
        String key = ip.trim().toLowerCase(Locale.ROOT);
        return key.endsWith(":25565") ? key.substring(0, key.length() - 6) : key;
    }

    private static void onClientThread(Minecraft mc, Runnable action) {
        if (mc.isSameThread()) {
            action.run();
        } else {
            mc.execute(action);
        }
    }

    private static void onJoin(Minecraft mc) {
        leave(false);
        ServerData server = mc.getCurrentServer();
        if (mc.hasSingleplayerServer() || server == null || server.ip == null || server.ip.isBlank()) {
            return;
        }
        sessionKey = key(server.ip);
        sessionIp = server.ip;
        sessionName = server.name;
        sessionStart = Util.getMillis();
        seenPosition = false;
    }

    private static void track(Minecraft mc) {
        if (sessionKey == null || mc.player == null || mc.level == null) {
            return;
        }
        lastX = mc.player.getX();
        lastY = mc.player.getY();
        lastZ = mc.player.getZ();
        if (!seenPosition || mc.level.getGameTime() % 100L == 0L) {
            lastDimension = mc.level.dimension().identifier().getPath();
        }
        seenPosition = true;
    }

    /** Ends the session in progress, if any; {@code now} writes the file at once (the game is stopping). */
    private static void leave(boolean now) {
        String key = sessionKey;
        if (key == null) {
            return;
        }
        sessionKey = null;
        load();
        Record record = RECORDS.computeIfAbsent(key, Record::new);
        record.ip = sessionIp;
        if (sessionName != null && !sessionName.isBlank()) {
            record.name = sessionName;
        }
        record.playMillis += Math.max(0L, Util.getMillis() - sessionStart);
        record.lastPlayed = System.currentTimeMillis();
        if (seenPosition) {
            record.hasPosition = true;
            record.x = (int) Math.floor(lastX);
            record.y = (int) Math.floor(lastY);
            record.z = (int) Math.floor(lastZ);
            record.dimension = lastDimension;
        }
        // Most recent last, so trimming drops the oldest.
        RECORDS.remove(key);
        RECORDS.put(key, record);
        while (RECORDS.size() > MAX_RECORDS) {
            RECORDS.remove(RECORDS.keySet().iterator().next());
        }
        JsonObject json = toJson();
        if (now) {
            write(json);
        } else {
            Util.ioPool().execute(() -> write(json));
        }
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve(FILE);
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
            JsonObject json = ConfigIO.read(file);
            JsonElement servers = json != null ? json.get("servers") : null;
            if (servers == null || !servers.isJsonArray()) {
                return;
            }
            for (JsonElement element : servers.getAsJsonArray()) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject entry = element.getAsJsonObject();
                if (!entry.has("ip")) {
                    continue;
                }
                String ip = entry.get("ip").getAsString();
                Record record = new Record(key(ip));
                record.ip = ip;
                record.name = entry.has("name") ? entry.get("name").getAsString() : null;
                record.playMillis = entry.has("playMillis") ? entry.get("playMillis").getAsLong() : 0L;
                record.lastPlayed = entry.has("lastPlayed") ? entry.get("lastPlayed").getAsLong() : 0L;
                if (entry.has("x") && entry.has("z")) {
                    record.hasPosition = true;
                    record.x = entry.get("x").getAsInt();
                    record.y = entry.has("y") ? entry.get("y").getAsInt() : 0;
                    record.z = entry.get("z").getAsInt();
                    record.dimension = entry.has("dimension") ? entry.get("dimension").getAsString() : null;
                }
                RECORDS.put(record.key, record);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read {}", file, e);
        }
    }

    private static JsonObject toJson() {
        JsonArray servers = new JsonArray();
        for (Record record : RECORDS.values()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("ip", record.ip != null ? record.ip : record.key);
            if (record.name != null) {
                entry.addProperty("name", record.name);
            }
            entry.addProperty("playMillis", record.playMillis);
            entry.addProperty("lastPlayed", record.lastPlayed);
            if (record.hasPosition) {
                entry.addProperty("x", record.x);
                entry.addProperty("y", record.y);
                entry.addProperty("z", record.z);
                if (record.dimension != null) {
                    entry.addProperty("dimension", record.dimension);
                }
            }
            servers.add(entry);
        }
        JsonObject json = new JsonObject();
        json.addProperty("version", 1);
        json.add("servers", servers);
        return json;
    }

    private static synchronized void write(JsonObject json) {
        try {
            ConfigIO.write(file(), json);
        } catch (IOException e) {
            LOGGER.warn("Could not write {}", FILE, e);
        }
    }
}
