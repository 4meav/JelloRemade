package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mojang.authlib.exceptions.AuthenticationException;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Proves the player's Minecraft account to the service without handing over its token: the client joins Mojang itself with
 * a server id derived from the service's nonce, and the service asks Mojang whether that happened.
 *
 * <p>The game keeps its own Jello session (the launcher keeps a separate one): the rotating refresh token is stored in
 * {@code <game dir>/sigma5/network-session.json}, keyed by service and account so it is only ever sent back to where it
 * came from. It is never logged.
 */
final class NetworkIdentity {
    private final Path file;

    NetworkIdentity() {
        this(Client.getInstance().file.toPath().resolve("network-session.json"));
    }

    NetworkIdentity(Path file) {
        this.file = file;
    }

    /** True for a Microsoft account's token; developer and offline runs have nothing to prove. */
    static boolean canSignIn() {
        String token = Minecraft.getInstance().getUser().getAccessToken();
        return token != null && token.startsWith("eyJ") && token.split("\\.").length == 3;
    }

    /**
     * Signs in with the stored refresh token, or with a fresh Mojang handshake when there is none or it is refused. Sets the
     * access token on {@code api}. Returns how long, in seconds, that token is good for.
     */
    long signIn(NetworkApi api, UUID uuid, String name, NetworkConfig.Account choices) throws NetworkApi.ApiException {
        JsonObject stored = load();
        String key = api.origin() + "|" + uuid;
        String refresh = NetJson.str(NetJson.obj(stored, "sessions"), key);
        if (refresh != null) {
            try {
                return accept(api, key, api.postAnonymous("/auth/refresh", NetJson.of("refresh_token", refresh)));
            } catch (NetworkApi.ApiException e) {
                if (e.status() != 401) {
                    throw e;
                }

                forget(key);
            }
        }

        String nonce = NetJson.str(api.postAnonymous("/auth/challenge", NetJson.of("uuid", uuid.toString())), "nonce");
        if (nonce == null) {
            throw new NetworkApi.ApiException("internal", "Orbit sent no challenge.", 502);
        }

        try {
            Minecraft mc = Minecraft.getInstance();
            mc.services().sessionService().joinServer(uuid, mc.getUser().getAccessToken(), serverId(nonce));
        } catch (AuthenticationException e) {
            throw new NetworkApi.ApiException("mojang_rejected", "Mojang did not confirm this account.", 401);
        }

        JsonObject body = NetJson.of(
                "uuid", uuid.toString(),
                "name", name,
                "nonce", nonce,
                "device", NetJson.of("id", deviceId(), "name", deviceName(), "os", System.getProperty("os.name", ""),
                        "app", "mod"),
                "privacy", NetJson.of("appear_offline", choices.appearOffline(), "show_server", choices.showServer(),
                        "share_position", choices.sharePosition(), "show_cosmetics", choices.showCosmetics(),
                        "cloud_sync", choices.cloudSync()));
        return accept(api, key, api.postAnonymous("/auth/verify", body));
    }

    private long accept(NetworkApi api, String key, JsonObject answer) throws NetworkApi.ApiException {
        JsonObject session = NetJson.obj(answer, "session");
        if (session == null) {
            session = answer;
        }

        String access = NetJson.str(session, "access_token");
        String refresh = NetJson.str(session, "refresh_token");
        if (access == null || refresh == null) {
            throw new NetworkApi.ApiException("internal", "Orbit sent no session.", 502);
        }

        // The refresh token rotates: keep the new one before the access token is used.
        JsonObject stored = load();
        JsonObject sessions = NetJson.obj(stored, "sessions");
        if (sessions == null) {
            sessions = new JsonObject();
            stored.add("sessions", sessions);
        }

        sessions.addProperty(key, refresh);
        save(stored);
        api.setAccessToken(access);
        return NetJson.num(session, "expires_in", 900);
    }

    void forget(String origin, UUID uuid) {
        forget(origin + "|" + uuid);
    }

    private void forget(String key) {
        JsonObject stored = load();
        JsonObject sessions = NetJson.obj(stored, "sessions");
        if (sessions != null && sessions.remove(key) != null) {
            save(stored);
        }
    }

    /** This computer's id: the launcher's when it passes one, else one made here once. */
    private String deviceId() {
        String passed = System.getProperty("jello.network.device");
        if (passed != null && NetJson.uuid(passed) != null) {
            return passed;
        }

        JsonObject stored = load();
        String id = NetJson.str(stored, "device_id");
        if (id == null) {
            id = UUID.randomUUID().toString();
            stored.addProperty("device_id", id);
            save(stored);
        }

        return id;
    }

    private static String deviceName() {
        return pickDeviceName(System.getenv("COMPUTERNAME"), System.getenv("HOSTNAME"), NetworkIdentity::systemName);
    }

    /**
     * The first name that is there: Windows' computer name, the shell's host name, then the system's own name (a game
     * started from the Mac Dock or a Linux menu has neither variable). Cut to 64 characters; "This PC" if none.
     */
    static String pickDeviceName(@Nullable String computerName, @Nullable String hostName, java.util.function.Supplier<@Nullable String> system) {
        String name = computerName;
        if (name == null || name.isBlank()) {
            name = hostName;
        }
        if (name == null || name.isBlank()) {
            name = system.get();
        }
        if (name != null) {
            name = name.strip();
            // "nova-laptop.local" reads better without the Bonjour suffix; "localhost" names nothing
            if (name.endsWith(".local")) {
                name = name.substring(0, name.length() - ".local".length());
            }
            if (name.equalsIgnoreCase("localhost")) {
                name = null;
            }
        }
        return name == null || name.isBlank() ? "This PC" : name.substring(0, Math.min(64, name.length()));
    }

    /** The name the system gives itself: a Mac's Computer Name (as Finder shows it), else the host name. */
    private static @Nullable String systemName() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        try {
            if (os.startsWith("mac")) {
                Process p = new ProcessBuilder("scutil", "--get", "ComputerName").redirectErrorStream(true).start();
                if (p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS) && p.exitValue() == 0) {
                    String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
                    if (!out.isEmpty()) {
                        return out;
                    }
                } else {
                    p.destroy();
                }
            } else if (os.startsWith("linux")) {
                Path kernel = Path.of("/proc/sys/kernel/hostname");
                if (Files.isReadable(kernel)) {
                    return Files.readString(kernel, StandardCharsets.UTF_8).strip();
                }
            }
            return java.net.InetAddress.getLocalHost().getHostName();
        } catch (IOException | InterruptedException | SecurityException e) {
            return null;
        }
    }

    /** {@code SHA-1("jello-network:" + nonce)} in hex. The client derives it itself, so it can never name a real server. */
    private static String serverId(String nonce) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            return HexFormat.of().formatHex(digest.digest(("jello-network:" + nonce).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private JsonObject load() {
        try {
            JsonElement element = JsonParser.parseString(Files.readString(this.file, StandardCharsets.UTF_8));
            return element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
        } catch (IOException | RuntimeException e) {
            return new JsonObject();
        }
    }

    private void save(JsonObject json) {
        Path temp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
        try {
            Files.createDirectories(this.file.getParent());
            Files.deleteIfExists(temp);
            try {
                Files.createFile(temp, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            } catch (UnsupportedOperationException e) {
                // Windows: the game directory is already the user's own.
                Files.createFile(temp);
            }

            Files.writeString(temp, json.toString(), StandardCharsets.UTF_8);
            Files.move(temp, this.file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Client.logger.warn("Jello Network could not store its session: {}", e.getClass().getSimpleName());
        }
    }
}
