package com.mentalfrostbyte.jello.gui.impl.jello.skins;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinLibrary.SkinException;
import com.mentalfrostbyte.mixin.core.MinecraftSessionAccessor;
import com.mentalfrostbyte.mixin.menus.PlayerInfoAccessor;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTextures;
import com.mojang.authlib.services.ProfileResult;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The network side of the Skins screen (lane C2). Reading skins needs no sign-in: profiles come from Mojang's session
 * service through the game's own authlib services, and the PNGs from {@code textures.minecraft.net}. Wearing a skin
 * uploads it to the signed-in account through the Minecraft services skin endpoint
 * ({@code POST /minecraft/profile/skins}), with the account's access token.
 * <p>
 * The token is only ever put in that request's Authorization header: it is never logged, shown or saved. For local
 * testing, {@code -Dsigma.skins.api=http://127.0.0.1:<port>} sends the upload to a mock server instead; any other host
 * is ignored, so the token can only go to Minecraft's services or this machine.
 */
public final class SkinServices {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String SERVICES = "https://api.minecraftservices.com";
    private static final int TIMEOUT = 15_000;

    /** A skin read from Minecraft's servers. {@code hash} is its texture hash there. */
    public record Remote(String name, byte[] png, boolean slim, @Nullable String hash) {
    }

    /** What the account wears now: its texture hash and arm model, or a null hash for a default skin. */
    public record Worn(@Nullable String hash, boolean slim) {
    }

    /** A finished upload: the texture hash Minecraft gave the skin, if its answer named one. */
    public record Uploaded(@Nullable String hash) {
    }

    private SkinServices() {
    }

    // =====================================================================================================
    // Account
    // =====================================================================================================

    /**
     * Whether the signed-in account can change its skin: a Microsoft sign-in, whose Minecraft access token is a JWT
     * (three dot-separated base64url parts). Offline names, cracked launchers and development runs carry a placeholder
     * ("0", "FabricMC", ...) and are refused before anything is sent.
     */
    public static boolean signedIn() {
        Minecraft minecraft = Minecraft.getInstance();
        String token = minecraft.getUser().getAccessToken();
        return token != null && token.split("\\.", -1).length == 3 && token.startsWith("eyJ") && token.matches("[A-Za-z0-9_.-]+")
                && !((MinecraftSessionAccessor) minecraft).sigma$isOfflineDeveloperMode();
    }

    /**
     * The account's skin as Minecraft's session service has it (off the render thread). Completes with null for an
     * offline account or when the profile can't be fetched.
     */
    public static CompletableFuture<@Nullable Remote> accountSkin() {
        Minecraft minecraft = Minecraft.getInstance();
        User user = minecraft.getUser();
        UUID id = user.getProfileId();
        String name = user.getName();
        if (!signedIn()) {
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                ProfileResult result = minecraft.services().sessionService().fetchProfile(id, true);
                if (result == null) {
                    return null;
                }
                MinecraftProfileTexture skin = minecraft.services().sessionService().getTextures(result.profile()).skin();
                if (skin == null) {
                    return new Remote(name, new byte[0], false, null);
                }
                byte[] png = download(skin.getUrl());
                return new Remote(name, png, "slim".equals(skin.getMetadata("model")), hashOf(skin.getUrl()));
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Could not read this account's skin: {}", e.toString());
                return null;
            }
        }, Util.nonCriticalIoPool());
    }

    /** A player's skin by name (off the render thread); the exception's message is for the player. */
    public static Remote playerSkin(String name) throws SkinException {
        String clean = name.strip();
        if (!clean.matches("[A-Za-z0-9_]{1,16}")) {
            throw new SkinException(JelloText.t("screens.skins.err.badName", "\"{0}\" isn't a Minecraft name.", clean));
        }
        Minecraft minecraft = Minecraft.getInstance();
        try {
            Optional<GameProfile> found = minecraft.services().profileResolver().fetchByName(clean);
            if (found.isEmpty()) {
                throw new SkinException(JelloText.t("screens.skins.err.noPlayer", "No player is called {0}.", clean));
            }
            GameProfile profile = found.get();
            ProfileResult full = minecraft.services().sessionService().fetchProfile(profile.id(), false);
            MinecraftProfileTextures textures = minecraft.services().sessionService().getTextures(full != null ? full.profile() : profile);
            MinecraftProfileTexture skin = textures.skin();
            String shown = profile.name() == null || profile.name().isBlank() ? clean : profile.name();
            if (skin == null) {
                throw new SkinException(JelloText.t("screens.skins.err.defaultSkin", "{0} uses a default skin, so there's nothing to copy.", shown));
            }
            byte[] png = download(skin.getUrl());
            SkinLibrary.decode(png);
            return new Remote(shown, png, "slim".equals(skin.getMetadata("model")), hashOf(skin.getUrl()));
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not copy a player's skin: {}", e.toString());
            throw new SkinException(JelloText.t("screens.skins.err.unreachable", "Couldn't reach Minecraft's servers. Check your connection."));
        }
    }

    // =====================================================================================================
    // Wear
    // =====================================================================================================

    /**
     * Uploads {@code png} as the account's skin with the given arm model (off the render thread). Throws with a message
     * for the player: offline account, sign-in refused, rate limit, a file Minecraft rejects, no connection.
     */
    public static Uploaded upload(String token, byte[] png, boolean slim) throws SkinException {
        String boundary = "----JelloSkin" + Long.toHexString(System.nanoTime());
        ByteArrayOutputStream body = new ByteArrayOutputStream(png.length + 512);
        try {
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic") + "\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            body.write(png);
            body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new SkinException(JelloText.t("screens.skins.err.fileRead", "That skin file couldn't be read."));
        }

        int status;
        String answer;
        try {
            HttpURLConnection connection = open(api() + "/minecraft/profile/skins");
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            connection.setRequestProperty("Accept", "application/json");
            connection.setFixedLengthStreamingMode(body.size());
            try (OutputStream out = connection.getOutputStream()) {
                body.writeTo(out);
            }
            status = connection.getResponseCode();
            answer = readText(status < 400 ? connection.getInputStream() : connection.getErrorStream());
            connection.disconnect();
        } catch (IOException e) {
            // e names the host at most; never the request's headers.
            LOGGER.warn("Skin upload failed: {}", e.getClass().getSimpleName());
            throw new SkinException(JelloText.t("screens.skins.err.unreachable", "Couldn't reach Minecraft's servers. Check your connection."));
        }

        if (status == 200 || status == 204) {
            return new Uploaded(activeHash(answer));
        }
        LOGGER.warn("Skin upload refused: HTTP {}", status);
        throw new SkinException(switch (status) {
            case 401, 403 -> JelloText.t("screens.skins.err.signIn", "Minecraft didn't accept this account's sign-in. Log in again from the Alt Manager.");
            case 429 -> JelloText.t("screens.skins.err.rate", "Too many skin changes in a row. Wait a minute, then try again.");
            case 400 -> JelloText.t("screens.skins.err.rejected", "Minecraft rejected this skin file.");
            default -> JelloText.t("screens.skins.err.service", "Minecraft's skin service answered with error {0}. Try again later.", status);
        });
    }

    /**
     * After a successful Wear: shows {@code skin} on the local player at once (in a world, its tab-list entry is what
     * draws it) and fetches the account's profile again, which the game uses for its own player in singleplayer.
     * Render thread. Other players see the new skin when their game next loads it (servers: after a rejoin).
     */
    public static void applyLocally(PlayerSkin skin) {
        Minecraft minecraft = Minecraft.getInstance();
        UUID id = minecraft.getUser().getProfileId();
        ClientPacketListener connection = minecraft.getConnection();
        if (connection != null) {
            PlayerInfo info = connection.getPlayerInfo(id);
            if (info != null) {
                ((PlayerInfoAccessor) info).sigma$setSkinLookup(() -> skin);
            }
        }
        ((MinecraftSessionAccessor) minecraft).sigma$setProfileFuture(CompletableFuture.supplyAsync(
                () -> minecraft.services().sessionService().fetchProfile(id, true), Util.nonCriticalIoPool()));
    }

    // =====================================================================================================
    // HTTP
    // =====================================================================================================

    /** Minecraft's services, or a mock on this machine ({@code -Dsigma.skins.api}). */
    static String api() {
        String override = System.getProperty("sigma.skins.api");
        if (override != null) {
            try {
                URI uri = URI.create(override.strip());
                String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
                if ("http".equals(uri.getScheme()) && (host.equals("127.0.0.1") || host.equals("localhost")) && uri.getPort() > 0) {
                    return "http://" + host + ":" + uri.getPort();
                }
            } catch (IllegalArgumentException ignored) {
                // A bad override is ignored.
            }
            LOGGER.warn("Ignoring sigma.skins.api: only http://127.0.0.1:<port> or http://localhost:<port> is allowed");
        }
        return SERVICES;
    }

    /** A skin PNG from Minecraft's texture server; other hosts are refused. */
    private static byte[] download(String url) throws IOException {
        URI uri = URI.create(url);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!host.equals("textures.minecraft.net")) {
            throw new IOException("Skin texture on an unexpected host");
        }
        HttpURLConnection connection = open(url);
        connection.setRequestProperty("Accept", "image/png");
        if (connection.getResponseCode() != 200) {
            throw new IOException("Texture server answered " + connection.getResponseCode());
        }
        try (InputStream in = connection.getInputStream()) {
            byte[] png = in.readNBytes(SkinLibrary.MAX_BYTES + 1);
            if (png.length > SkinLibrary.MAX_BYTES) {
                throw new IOException("Skin texture too large");
            }
            return png;
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        Proxy proxy = ((MinecraftSessionAccessor) Minecraft.getInstance()).sigma$getProxy();
        URL target = URI.create(url).toURL();
        HttpURLConnection connection = (HttpURLConnection) (proxy != null ? target.openConnection(proxy) : target.openConnection());
        connection.setConnectTimeout(TIMEOUT);
        connection.setReadTimeout(TIMEOUT);
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(false);
        return connection;
    }

    private static String readText(@Nullable InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try (in) {
            return new String(in.readNBytes(64 * 1024), StandardCharsets.UTF_8);
        }
    }

    /** The active skin's texture hash in a profile answer ({@code {"skins":[{"state":"ACTIVE","url":...}]}}). */
    static @Nullable String activeHash(String json) {
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject() || !root.getAsJsonObject().has("skins")) {
                return null;
            }
            for (JsonElement element : root.getAsJsonObject().getAsJsonArray("skins")) {
                JsonObject skin = element.getAsJsonObject();
                if (skin.has("state") && "ACTIVE".equals(skin.get("state").getAsString()) && skin.has("url")) {
                    return hashOf(skin.get("url").getAsString());
                }
            }
        } catch (RuntimeException ignored) {
            // No hash: the screen finds out on its next profile read.
        }
        return null;
    }

    /** The last path segment of a texture URL, which is the texture's hash. */
    static @Nullable String hashOf(@Nullable String url) {
        if (url == null) {
            return null;
        }
        int slash = url.lastIndexOf('/');
        String hash = slash >= 0 ? url.substring(slash + 1) : url;
        return hash.matches("[0-9a-fA-F]{16,128}") ? hash.toLowerCase(Locale.ROOT) : null;
    }
}
