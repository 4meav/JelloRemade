package com.mentalfrostbyte.jello.network;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * The opt-in and privacy choices shared with the launcher, its {@code network.json} (see
 * {@code docs/jello6/NETWORK_CLIENT.md}). The launcher owns the file: the game reads it, and writes back an account's
 * {@code appearOffline} and {@code showCosmetics} switches, and its opt-in when the player presses Join in the welcome
 * tour. No token is ever stored in it.
 *
 * <p>The Orbit server in use is the player's own: there is no built-in one. An account joins per server, in its
 * {@code joinedOn} (server origin to the time it joined).
 *
 * <p>The file is re-read when it changes on disk. A file that is missing, unreadable or half written reads as "not joined".
 * It is never renamed or rewritten as a whole.
 */
public final class NetworkConfig {
    /** The launcher's "This PC" server, and the only one beta 1 could use: a legacy {@code joined} counts only here. */
    public static final String THIS_PC = "http://127.0.0.1:8787";

    /** One account's choices. {@code joined} is "joined on the server in use". */
    public record Account(boolean joined, boolean appearOffline, boolean showServer, boolean sharePosition,
                          boolean showCosmetics, boolean cloudSync) {
        public static final Account NOT_JOINED = new Account(false, false, true, true, true, false);
    }

    /** An address by the rule the launcher shares. */
    public enum Kind {
        /** No server is set. */
        NONE,
        /** https, to any host. */
        SECURE,
        /** Plain http to this computer. */
        THIS_PC,
        /** Plain http to a private IPv4 address: not encrypted on your network. */
        UNENCRYPTED,
        /** Anything else. Nothing is sent to it. */
        REFUSED
    }

    /** The server in use: its origin (trimmed, no trailing slash; empty when none), its kind and its display name. */
    public record Server(String origin, Kind kind, String name) {
        public static final Server NONE = new Server("", Kind.NONE, "");

        public boolean usable() {
            return this.kind == Kind.SECURE || this.kind == Kind.THIS_PC || this.kind == Kind.UNENCRYPTED;
        }

        /** {@code host[:port]}. */
        public String host() {
            return NetworkConfig.host(this.origin);
        }
    }

    private final Path file;
    private long modified = Long.MIN_VALUE;
    private long size = -1;
    private JsonObject root = new JsonObject();

    public NetworkConfig() {
        this(resolve());
    }

    NetworkConfig(Path file) {
        this.file = file;
    }

    /**
     * {@code -Djello.network.file}, which the launcher passes, else {@code <game dir>/sigma5/network.json} for a game it did
     * not start.
     */
    private static Path resolve() {
        String explicit = System.getProperty("jello.network.file");
        if (explicit != null && !explicit.isBlank()) {
            return Path.of(explicit.trim());
        }

        return Client.getInstance().file.toPath().resolve("network.json");
    }

    public Path file() {
        return this.file;
    }

    /** Re-reads the file if it changed. Returns true when it did. */
    public synchronized boolean refresh() {
        long time;
        long length;
        try {
            time = Files.getLastModifiedTime(this.file).toMillis();
            length = Files.size(this.file);
        } catch (IOException e) {
            if (this.modified == Long.MIN_VALUE) {
                return false;
            }

            this.modified = Long.MIN_VALUE;
            this.size = -1;
            this.root = new JsonObject();
            return true;
        }

        if (time == this.modified && length == this.size) {
            return false;
        }

        JsonObject read = read();
        if (read == null) {
            return false; // mid-write: try again on the next refresh
        }

        this.modified = time;
        this.size = length;
        this.root = read;
        return true;
    }

    private @Nullable JsonObject read() {
        try {
            String text = Files.readString(this.file, StandardCharsets.UTF_8);
            if (!text.isEmpty() && text.charAt(0) == '﻿') {
                text = text.substring(1);
            }

            JsonElement parsed = JsonParser.parseString(text);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * The server in use: {@code -Djello.network.url}, {@code JELLO_NETWORK_URL}, else the file's {@code server}. None of
     * them set is no server.
     */
    public synchronized Server current() {
        String url = System.getProperty("jello.network.url");
        if (url == null || url.isBlank()) {
            url = System.getenv("JELLO_NETWORK_URL");
        }

        if (url == null || url.isBlank()) {
            url = string(this.root, "server");
        }

        String origin = clean(url);
        Kind kind = kind(origin);
        return kind == Kind.NONE ? Server.NONE : new Server(origin, kind, name(origin, kind));
    }

    /** The origin of the server in use, or null when there is none or its address is refused. */
    public @Nullable String server() {
        Server server = current();
        return server.usable() ? server.origin() : null;
    }

    /** Trimmed, without trailing slashes; empty for none. */
    static String clean(@Nullable String url) {
        if (url == null) {
            return "";
        }

        url = url.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }

        return url;
    }

    /**
     * The address rule: https to any host; plain http only to this computer or to a private IPv4 address typed as numbers
     * (10/8, 172.16/12, 192.168/16, 100.64/10). User info, no host or another scheme is refused.
     */
    static Kind kind(String origin) {
        if (origin.isEmpty()) {
            return Kind.NONE;
        }

        URI uri;
        try {
            uri = new URI(origin);
        } catch (URISyntaxException e) {
            return Kind.REFUSED;
        }

        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || host == null || host.isEmpty() || uri.getRawUserInfo() != null) {
            return Kind.REFUSED;
        }

        if (scheme.equalsIgnoreCase("https")) {
            return Kind.SECURE;
        }

        if (!scheme.equalsIgnoreCase("http")) {
            return Kind.REFUSED;
        }

        if (host.equalsIgnoreCase("localhost") || host.equals("127.0.0.1") || host.equals("[::1]")) {
            return Kind.THIS_PC;
        }

        int[] ip = ipv4(host);
        if (ip == null) {
            return Kind.REFUSED;
        }

        boolean home = ip[0] == 10 || ip[0] == 172 && ip[1] >= 16 && ip[1] <= 31 || ip[0] == 192 && ip[1] == 168
                || ip[0] == 100 && ip[1] >= 64 && ip[1] <= 127;
        return home ? Kind.UNENCRYPTED : Kind.REFUSED;
    }

    /** Four decimal numbers 0-255 without leading zeros, else null. */
    private static int @Nullable [] ipv4(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }

        int[] ip = new int[4];
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3 || part.length() > 1 && part.charAt(0) == '0') {
                return null;
            }

            for (int j = 0; j < part.length(); j++) {
                if (part.charAt(j) < '0' || part.charAt(j) > '9') {
                    return null;
                }
            }

            ip[i] = Integer.parseInt(part);
            if (ip[i] > 255) {
                return null;
            }
        }

        return ip;
    }

    /** {@code host[:port]} of an origin, else the origin itself. */
    static String host(String origin) {
        try {
            URI uri = new URI(origin);
            if (uri.getHost() == null) {
                return origin;
            }

            return uri.getPort() == -1 ? uri.getHost() : uri.getHost() + ":" + uri.getPort();
        } catch (URISyntaxException e) {
            return origin;
        }
    }

    /** The {@code servers} entry's name, else "This PC" for this computer, else the host. */
    private String name(String origin, Kind kind) {
        JsonElement servers = this.root.get("servers");
        if (servers != null && servers.isJsonArray()) {
            for (JsonElement entry : servers.getAsJsonArray()) {
                if (entry.isJsonObject()) {
                    String url = string(entry.getAsJsonObject(), "url");
                    String name = string(entry.getAsJsonObject(), "name");
                    if (url != null && name != null && !name.isBlank() && clean(url).equals(origin)) {
                        return name.trim();
                    }
                }
            }
        }

        return kind == Kind.THIS_PC ? "This PC" : host(origin);
    }

    public synchronized Account account(UUID uuid) {
        JsonObject account = object(object(this.root, "accounts"), uuid.toString());
        if (account == null) {
            account = object(object(this.root, "accounts"), uuid.toString().replace("-", ""));
        }

        if (account == null) {
            return Account.NOT_JOINED;
        }

        Server server = current();
        JsonObject privacy = object(account, "privacy");
        JsonObject sync = object(account, "sync");
        return new Account(server.usable() && joinedOn(account, server.origin()), flag(privacy, "appearOffline", false),
                flag(privacy, "showServer", true), flag(privacy, "sharePosition", true),
                flag(privacy, "showCosmetics", true), flag(sync, "enabled", false));
    }

    /** Joined on that server: its {@code joinedOn} has it, or, in a file from before {@code joinedOn}, beta 1's flag. */
    static boolean joinedOn(JsonObject account, String origin) {
        JsonObject on = object(account, "joinedOn");
        if (on != null) {
            return on.has(origin);
        }

        return flag(account, "joined", false) && origin.equals(THIS_PC);
    }

    /** The account's {@code joinedOn}, made when missing (with beta 1's join on This PC carried over). */
    private static JsonObject joinedOn(JsonObject account) {
        JsonObject on = object(account, "joinedOn");
        if (on == null) {
            on = new JsonObject();
            if (flag(account, "joined", false)) {
                JsonElement at = account.get("joinedAt");
                on.addProperty(THIS_PC, at != null && at.isJsonPrimitive() && at.getAsJsonPrimitive().isNumber()
                        ? at.getAsLong() : System.currentTimeMillis());
            }

            account.add("joinedOn", on);
        }

        return on;
    }

    /**
     * Writes one privacy switch of an account that is in the file, keeping every other key. Returns false when it could not
     * (no such account, or the file cannot be read or replaced).
     */
    public synchronized boolean setPrivacy(UUID uuid, String key, boolean value) {
        JsonObject fresh = read();
        JsonObject accounts = object(fresh, "accounts");
        JsonObject account = object(accounts, uuid.toString());
        if (account == null) {
            account = object(accounts, uuid.toString().replace("-", ""));
        }

        if (fresh == null || account == null) {
            return false;
        }

        JsonObject privacy = object(account, "privacy");
        if (privacy == null) {
            privacy = new JsonObject();
            account.add("privacy", privacy);
        }

        privacy.addProperty(key, value);
        return replace(fresh);
    }

    /**
     * Leaves the server in use: it goes from the account's {@code joinedOn}, and the account stays in the file with its
     * switches kept, so joining again starts from them. Returns false when it could not.
     */
    public synchronized boolean leave(UUID uuid) {
        String origin = server();
        if (origin == null) {
            return false;
        }

        JsonObject fresh = read();
        JsonObject accounts = object(fresh, "accounts");
        JsonObject account = object(accounts, uuid.toString());
        if (account == null) {
            account = object(accounts, uuid.toString().replace("-", ""));
        }

        if (fresh == null) {
            return false;
        }

        if (account == null) {
            return true;
        }

        joinedOn(account).remove(origin);
        return replace(fresh);
    }

    /** The cloud sync switch the launcher keeps ({@code sync.enabled}). Returns false when it could not. */
    public synchronized boolean setSync(UUID uuid, boolean value) {
        JsonObject fresh = read();
        JsonObject accounts = object(fresh, "accounts");
        JsonObject account = object(accounts, uuid.toString());
        if (account == null) {
            account = object(accounts, uuid.toString().replace("-", ""));
        }

        if (fresh == null || account == null) {
            return false;
        }

        JsonObject sync = object(account, "sync");
        if (sync == null) {
            sync = new JsonObject();
            account.add("sync", sync);
        }

        sync.addProperty("enabled", value);
        return replace(fresh);
    }

    /**
     * Writes an account's opt-in on the server in use and its privacy switches in the launcher's format, for a Join
     * pressed in the game (the welcome tour). Every other key is kept. Returns false when it could not: no usable server,
     * or the file is there but unreadable, or cannot be replaced.
     */
    public synchronized boolean join(UUID uuid, String name, Account choices) {
        String origin = server();
        if (origin == null) {
            return false;
        }

        JsonObject fresh = read();
        if (fresh == null) {
            if (Files.exists(this.file)) {
                return false;
            }

            fresh = new JsonObject();
            fresh.addProperty("version", 1);
        }

        JsonObject accounts = object(fresh, "accounts");
        if (accounts == null) {
            accounts = new JsonObject();
            fresh.add("accounts", accounts);
        }

        String key = object(accounts, uuid.toString().replace("-", "")) != null
                ? uuid.toString().replace("-", "") : uuid.toString();
        JsonObject account = object(accounts, key);
        if (account == null) {
            account = new JsonObject();
            accounts.add(key, account);
        }

        account.addProperty("name", name);
        JsonObject on = joinedOn(account);
        if (!on.has(origin)) {
            on.addProperty(origin, System.currentTimeMillis());
        }

        JsonObject privacy = object(account, "privacy");
        if (privacy == null) {
            privacy = new JsonObject();
            account.add("privacy", privacy);
        }

        privacy.addProperty("appearOffline", choices.appearOffline());
        privacy.addProperty("showServer", choices.showServer());
        privacy.addProperty("sharePosition", choices.sharePosition());
        privacy.addProperty("showCosmetics", choices.showCosmetics());
        return replace(fresh);
    }

    private boolean replace(JsonObject fresh) {
        Path temp = this.file.resolveSibling(this.file.getFileName() + "." + ProcessHandle.current().pid() + ".tmp");
        try {
            Files.createDirectories(this.file.toAbsolutePath().getParent());
            Files.writeString(temp, new GsonBuilder().setPrettyPrinting().create().toJson(fresh), StandardCharsets.UTF_8);
            try {
                Files.move(temp, this.file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, this.file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
                // the leftover temp file is harmless
            }

            return false;
        }

        this.root = fresh;
        return true;
    }

    private static @Nullable JsonObject object(@Nullable JsonObject parent, String key) {
        if (parent == null) {
            return null;
        }

        JsonElement element = parent.get(key);
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    private static boolean flag(@Nullable JsonObject parent, String key, boolean fallback) {
        if (parent == null) {
            return fallback;
        }

        JsonElement element = parent.get(key);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()
                ? element.getAsBoolean() : fallback;
    }

    private static @Nullable String string(JsonObject parent, String key) {
        JsonElement element = parent.get(key);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()
                ? element.getAsString() : null;
    }
}
