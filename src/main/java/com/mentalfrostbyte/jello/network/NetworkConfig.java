package com.mentalfrostbyte.jello.network;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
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
 * <p>The file is re-read when it changes on disk. A file that is missing, unreadable or half written reads as "not joined".
 * It is never renamed or rewritten as a whole.
 */
public final class NetworkConfig {
    public static final String DEFAULT_SERVER = "http://127.0.0.1:8787";

    /** One account's choices. */
    public record Account(boolean joined, boolean appearOffline, boolean showServer, boolean sharePosition,
                          boolean showCosmetics, boolean cloudSync) {
        public static final Account NOT_JOINED = new Account(false, false, true, true, true, false);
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
     * The service's origin, without a trailing slash: {@code -Djello.network.url}, {@code JELLO_NETWORK_URL}, the file, else
     * the local default. Null when it is not a safe place to send a session: only https, or plain http to this computer.
     */
    public synchronized @Nullable String server() {
        String url = System.getProperty("jello.network.url");
        if (url == null || url.isBlank()) {
            url = System.getenv("JELLO_NETWORK_URL");
        }

        if (url == null || url.isBlank()) {
            url = string(this.root, "server");
        }

        if (url == null || url.isBlank()) {
            url = DEFAULT_SERVER;
        }

        url = url.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }

        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (host == null) {
                return null;
            }

            boolean loopback = host.equalsIgnoreCase("localhost") || host.equals("127.0.0.1") || host.equals("[::1]");
            return "https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme) && loopback ? url : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public synchronized Account account(UUID uuid) {
        JsonObject account = object(object(this.root, "accounts"), uuid.toString());
        if (account == null) {
            account = object(object(this.root, "accounts"), uuid.toString().replace("-", ""));
        }

        if (account == null) {
            return Account.NOT_JOINED;
        }

        JsonObject privacy = object(account, "privacy");
        JsonObject sync = object(account, "sync");
        return new Account(flag(account, "joined", false), flag(privacy, "appearOffline", false),
                flag(privacy, "showServer", true), flag(privacy, "sharePosition", true),
                flag(privacy, "showCosmetics", true), flag(sync, "enabled", false));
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
     * Leaves: the account stays in the file with {@code joined} off and its switches kept, so joining again starts from
     * them. Returns false when it could not.
     */
    public synchronized boolean leave(UUID uuid) {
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

        account.addProperty("joined", false);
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
     * Writes an account's opt-in and privacy switches in the launcher's format, for a Join pressed in the game (the welcome
     * tour). Every other key is kept. Returns false when it could not: the file is there but unreadable, or cannot be
     * replaced.
     */
    public synchronized boolean join(UUID uuid, String name, Account choices) {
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
        if (!flag(account, "joined", false)) {
            account.addProperty("joinedAt", System.currentTimeMillis());
        }

        account.addProperty("joined", true);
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
