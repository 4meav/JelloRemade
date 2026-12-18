package com.mentalfrostbyte.jello.music.spotify;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * {@code sigma5/music/spotify.json}: the player's own app (Client ID), how often to check Spotify, whether the HUD
 * shows it, and the account name for "Connected as". No tokens (they are in the vault), no listening history.
 * Disconnect clears the account name; the Client ID stays so reconnecting is one click.
 */
public final class SpotifyConfig {
    private static final Logger LOGGER = LogManager.getLogger("Jello Spotify");

    private final Path file;
    private String clientId = "";
    private int pollSeconds = PollPolicy.HUD_DEFAULT;
    private boolean showInHud = true;
    private boolean stopGameMusic = true;
    private String account = "";

    public SpotifyConfig(Path file) {
        this.file = file;
    }

    /** A config that is never saved (tests, captures). */
    public static SpotifyConfig inMemory() {
        return new SpotifyConfig(null);
    }

    public synchronized SpotifyConfig load() {
        if (this.file == null || !Files.isRegularFile(this.file)) {
            return this;
        }
        try {
            JsonObject o = SpotifyJson.object(Files.readString(this.file, StandardCharsets.UTF_8));
            String id = SpotifyJson.str(o, "clientId");
            this.clientId = ClientIds.check(id) == ClientIds.Check.OK ? ClientIds.clean(id) : "";
            this.pollSeconds = PollPolicy.hudSeconds(o.has("pollSeconds") ? (int) SpotifyJson.num(o, "pollSeconds") : PollPolicy.HUD_DEFAULT);
            this.showInHud = !o.has("showInHud") || SpotifyJson.bool(o, "showInHud");
            this.stopGameMusic = !o.has("stopGameMusic") || SpotifyJson.bool(o, "stopGameMusic");
            this.account = SpotifyJson.str(o, "account");
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read the Spotify settings: {}", e.getClass().getSimpleName());
        }
        return this;
    }

    public synchronized void save() {
        if (this.file == null) {
            return;
        }
        JsonObject o = new JsonObject();
        o.addProperty("clientId", this.clientId);
        o.addProperty("pollSeconds", this.pollSeconds);
        o.addProperty("showInHud", this.showInHud);
        o.addProperty("stopGameMusic", this.stopGameMusic);
        if (!this.account.isEmpty()) {
            o.addProperty("account", this.account);
        }
        try {
            Files.createDirectories(this.file.getParent());
            Path tmp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
            Files.writeString(tmp, new GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8);
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not save the Spotify settings: {}", e.getClass().getSimpleName());
        }
    }

    public synchronized String clientId() {
        return this.clientId;
    }

    public synchronized void setClientId(String id) {
        this.clientId = ClientIds.check(id) == ClientIds.Check.OK ? ClientIds.clean(id) : "";
        this.save();
    }

    public synchronized int pollSeconds() {
        return this.pollSeconds;
    }

    public synchronized void setPollSeconds(int seconds) {
        this.pollSeconds = PollPolicy.hudSeconds(seconds);
        this.save();
    }

    public synchronized boolean showInHud() {
        return this.showInHud;
    }

    public synchronized void setShowInHud(boolean show) {
        this.showInHud = show;
        this.save();
    }

    /** "Stop Minecraft's music while Spotify plays" (Settings › Music; on by default). */
    public synchronized boolean stopGameMusic() {
        return this.stopGameMusic;
    }

    public synchronized void setStopGameMusic(boolean stop) {
        this.stopGameMusic = stop;
        this.save();
    }

    public synchronized String account() {
        return this.account;
    }

    public synchronized void setAccount(String account) {
        this.account = account == null ? "" : account;
        this.save();
    }
}
