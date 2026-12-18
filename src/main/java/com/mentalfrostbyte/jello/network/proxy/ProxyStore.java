package com.mentalfrostbyte.jello.network.proxy;

import com.google.common.net.HostAndPort;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.util.vault.TokenVault;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The proxies and who uses them, in {@code jello/proxies.json}:
 * <pre>{@code
 * { "version": 1,
 *   "proxies":  [ { "id": "3f9c0a1e", "name": "Home SOCKS", "type": "SOCKS5", "host": "127.0.0.1", "port": 1080,
 *                   "username": "player", "proxyDns": true, "lastTest": { ... } } ],
 *   "servers":  { "mc.example.net:25565": "3f9c0a1e", "127.0.0.1:25601": "none" },
 *   "accounts": { "<account uuid>": "3f9c0a1e" } }
 * }</pre>
 * Passwords are in the shared vault ({@link TokenVault}) under {@link #vaultTarget}. A server without an entry follows the
 * account's proxy; {@code "none"} is an explicit "No proxy". Every method is safe from any thread.
 */
public final class ProxyStore {
    private static final Logger LOGGER = LoggerFactory.getLogger("Jello Proxy");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final SecureRandom RANDOM = new SecureRandom();
    /** The value that marks a server as "No proxy". */
    static final String NONE = "none";

    private static volatile @Nullable ProxyStore instance;

    private final Path file;
    private final TokenVault secrets;
    private final List<ProxyEntry> proxies = new ArrayList<>();
    private final Map<String, String> servers = new LinkedHashMap<>();
    private final Map<String, String> accounts = new LinkedHashMap<>();

    /** A server entry's choice: follow the account, no proxy, or one proxy. */
    public sealed interface ServerChoice permits FollowAccount, NoProxy, UseProxy {
    }

    public record FollowAccount() implements ServerChoice {
    }

    public record NoProxy() implements ServerChoice {
    }

    public record UseProxy(String id) implements ServerChoice {
    }

    public static final ServerChoice FOLLOW_ACCOUNT = new FollowAccount();
    public static final ServerChoice NO_PROXY = new NoProxy();

    public ProxyStore(Path file, TokenVault secrets) {
        this.file = file;
        this.secrets = secrets;
        this.load();
    }

    /** The store in {@code <game dir>/jello/proxies.json}, with the system vault (a memory one in capture runs). */
    public static ProxyStore get() {
        ProxyStore store = instance;
        if (store == null) {
            synchronized (ProxyStore.class) {
                store = instance;
                if (store == null) {
                    TokenVault vault = com.mentalfrostbyte.jello.debug.capture.CaptureRunner.ENABLED
                            ? new com.mentalfrostbyte.jello.util.vault.MemoryVault()
                            : TokenVault.open("Jello Proxies", "Jello: proxy password");
                    store = new ProxyStore(FabricLoader.getInstance().getGameDir().resolve("jello").resolve("proxies.json"), vault);
                    instance = store;
                }
            }
        }
        return store;
    }

    /** The vault target for a proxy's password. */
    public static String vaultTarget(String id) {
        return "Jello/proxy/" + id;
    }

    /** The key a server address is kept under: lower-case host and port, 25565 when none is typed. */
    public static String serverKey(String address) {
        String a = address == null ? "" : address.trim();
        try {
            HostAndPort hp = HostAndPort.fromString(a).withDefaultPort(25565);
            return hp.getHost().toLowerCase(Locale.ROOT) + ":" + hp.getPort();
        } catch (IllegalArgumentException e) {
            return a.toLowerCase(Locale.ROOT);
        }
    }

    public TokenVault secrets() {
        return this.secrets;
    }

    // =====================================================================================================
    // Proxies
    // =====================================================================================================

    public synchronized List<ProxyEntry> proxies() {
        return List.copyOf(this.proxies);
    }

    public synchronized @Nullable ProxyEntry find(@Nullable String id) {
        if (id == null) {
            return null;
        }
        for (ProxyEntry e : this.proxies) {
            if (e.id().equals(id)) {
                return e;
            }
        }
        return null;
    }

    /** The password for proxy {@code id}, or null when the vault has none. */
    public @Nullable String password(String id) {
        return this.secrets.read(vaultTarget(id));
    }

    /**
     * Adds or replaces a proxy (a blank id makes a new one) and returns it as stored.
     *
     * @param password the new password, or null to keep the one in the vault. A proxy without a login (or a SOCKS4
     *                 proxy, which has only a user ID) keeps no password.
     */
    public synchronized ProxyEntry save(ProxyEntry entry, @Nullable String password) {
        String id = entry.id() == null || entry.id().isBlank() ? this.newId() : entry.id();
        ProxyEntry stored = new ProxyEntry(id, entry.name(), entry.type(), entry.host(), entry.port(), entry.username(),
                entry.remoteDns(), entry.lastTest());
        int at = this.indexOf(id);
        if (at >= 0) {
            this.proxies.set(at, stored);
        } else {
            this.proxies.add(stored);
        }
        if (!stored.hasLogin() || !stored.type().hasPassword()) {
            this.secrets.delete(vaultTarget(id));
        } else if (password != null) {
            if (!this.secrets.write(vaultTarget(id), password)) {
                LOGGER.warn("The vault didn't take the password for proxy {}", stored.label());
            }
        }
        this.write();
        return stored;
    }

    /** Deletes a proxy, its password, and every server and account choice that named it. */
    public synchronized void remove(String id) {
        int at = this.indexOf(id);
        if (at < 0) {
            return;
        }
        this.proxies.remove(at);
        this.servers.values().removeIf(id::equals);
        this.accounts.values().removeIf(id::equals);
        this.secrets.delete(vaultTarget(id));
        this.write();
    }

    public synchronized void setLastTest(String id, ProxyEntry.TestResult result) {
        int at = this.indexOf(id);
        if (at >= 0) {
            this.proxies.set(at, this.proxies.get(at).withLastTest(result));
            this.write();
        }
    }

    /** How many server entries and accounts name proxy {@code id}: {servers, accounts}. */
    public synchronized int[] usage(String id) {
        int s = (int) this.servers.values().stream().filter(id::equals).count();
        int a = (int) this.accounts.values().stream().filter(id::equals).count();
        return new int[]{s, a};
    }

    private int indexOf(String id) {
        for (int i = 0; i < this.proxies.size(); i++) {
            if (this.proxies.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private String newId() {
        String id;
        do {
            byte[] b = new byte[4];
            RANDOM.nextBytes(b);
            id = HexFormat.of().formatHex(b);
        } while (this.indexOf(id) >= 0);
        return id;
    }

    // =====================================================================================================
    // Servers and accounts
    // =====================================================================================================

    public synchronized ServerChoice serverChoice(String address) {
        String v = this.servers.get(serverKey(address));
        if (v == null) {
            return FOLLOW_ACCOUNT;
        }
        return NONE.equals(v) ? NO_PROXY : new UseProxy(v);
    }

    public synchronized void setServerChoice(String address, ServerChoice choice) {
        String key = serverKey(address);
        switch (choice) {
            case FollowAccount f -> this.servers.remove(key);
            case NoProxy n -> this.servers.put(key, NONE);
            case UseProxy u -> this.servers.put(key, u.id());
        }
        this.write();
    }

    /** A server entry's address changed: its choice moves with it. */
    public synchronized void moveServer(String oldAddress, String newAddress) {
        String from = serverKey(oldAddress);
        String to = serverKey(newAddress);
        if (from.equals(to)) {
            return;
        }
        String v = this.servers.remove(from);
        if (v != null) {
            this.servers.put(to, v);
            this.write();
        }
    }

    /** The proxy id account {@code uuid} uses, or null for none. */
    public synchronized @Nullable String accountProxy(@Nullable UUID uuid) {
        return uuid == null ? null : this.accounts.get(uuid.toString());
    }

    public synchronized void setAccountProxy(UUID uuid, @Nullable String id) {
        if (id == null) {
            this.accounts.remove(uuid.toString());
        } else {
            this.accounts.put(uuid.toString(), id);
        }
        this.write();
    }

    // =====================================================================================================
    // File
    // =====================================================================================================

    private void load() {
        if (!Files.isRegularFile(this.file)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(this.file, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("proxies")) {
                for (JsonElement el : root.getAsJsonArray("proxies")) {
                    ProxyEntry e = readEntry(el.getAsJsonObject());
                    if (e != null && this.indexOf(e.id()) < 0) {
                        this.proxies.add(e);
                    }
                }
            }
            readMap(root, "servers", this.servers);
            readMap(root, "accounts", this.accounts);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Couldn't read {}; starting with no proxies", this.file.getFileName(), e);
        }
    }

    private static void readMap(JsonObject root, String name, Map<String, String> into) {
        if (root.has(name) && root.get(name).isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject(name).entrySet()) {
                if (e.getValue().isJsonPrimitive()) {
                    into.put(e.getKey(), e.getValue().getAsString());
                }
            }
        }
    }

    private static @Nullable ProxyEntry readEntry(JsonObject o) {
        String id = str(o, "id");
        String host = str(o, "host");
        if (id.isBlank() || host.isBlank()) {
            return null;
        }
        ProxyType type = ProxyType.parse(str(o, "type"));
        int port = o.has("port") ? o.get("port").getAsInt() : type.defaultPort();
        boolean dns = !o.has("proxyDns") || o.get("proxyDns").getAsBoolean();
        ProxyEntry.TestResult test = null;
        if (o.has("lastTest") && o.get("lastTest").isJsonObject()) {
            JsonObject t = o.getAsJsonObject("lastTest");
            String failure = str(t, "failure");
            ProxyFailure f = null;
            if (!failure.isEmpty()) {
                try {
                    f = ProxyFailure.valueOf(failure);
                } catch (IllegalArgumentException ignored) {
                    f = ProxyFailure.GENERAL;
                }
            }
            test = new ProxyEntry.TestResult(t.has("at") ? t.get("at").getAsLong() : 0L, t.has("ms") ? t.get("ms").getAsLong() : -1L,
                    t.has("exitIp") ? str(t, "exitIp") : null, f, t.has("detail") ? str(t, "detail") : null);
        }
        return new ProxyEntry(id, str(o, "name"), type, host, port, str(o, "username"), dns, test);
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    private void write() {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonArray list = new JsonArray();
        for (ProxyEntry e : this.proxies) {
            JsonObject o = new JsonObject();
            o.addProperty("id", e.id());
            o.addProperty("name", e.name());
            o.addProperty("type", e.type().name());
            o.addProperty("host", e.host());
            o.addProperty("port", e.port());
            o.addProperty("username", e.username());
            o.addProperty("proxyDns", e.remoteDns());
            ProxyEntry.TestResult t = e.lastTest();
            if (t != null) {
                JsonObject to = new JsonObject();
                to.addProperty("at", t.at());
                to.addProperty("ms", t.latencyMs());
                if (t.exitIp() != null) {
                    to.addProperty("exitIp", t.exitIp());
                }
                if (t.failure() != null) {
                    to.addProperty("failure", t.failure().name());
                }
                if (t.detail() != null) {
                    to.addProperty("detail", t.detail());
                }
                o.add("lastTest", to);
            }
            list.add(o);
        }
        root.add("proxies", list);
        JsonObject s = new JsonObject();
        this.servers.forEach(s::addProperty);
        root.add("servers", s);
        JsonObject a = new JsonObject();
        this.accounts.forEach(a::addProperty);
        root.add("accounts", a);
        try {
            Files.createDirectories(this.file.getParent());
            Path tmp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOGGER.warn("Couldn't save {}", this.file.getFileName(), e);
        }
    }
}
