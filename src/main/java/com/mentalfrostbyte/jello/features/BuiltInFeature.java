package com.mentalfrostbyte.jello.features;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * The big features that stay inside the client but that a player can turn off (beta 5): Jello Studio, Jello Orbit
 * and Spotify. Turning one off takes away everything it adds (keys, HUD, menu buttons, Spotlight entries, welcome steps,
 * background work); its saved data stays.
 *
 * <p>Rules: each is on by default; Jello Legit runs it like Jello does; safe mode (Shift at launch, or
 * {@code -Djello.safeMode=true}) turns all three off for that start and keeps the player's choice for the next one.
 * Whether a client mode runs a feature at all stays the feature's own rule (Jello and Jello Legit run all three; No
 * Addons and Classic none).
 *
 * <p>The player's choice is kept in {@code config.json} as {@code "features": {"studio": true, "orbit": true,
 * "spotify": true}}; a missing entry means on. The switches are in Jello Settings, under Plugins.
 *
 * <p>Each feature's own code asks {@link #isEnabled()} where it adds something, and registers a listener with
 * {@link #addListener} to take away what is already on screen or running when the player turns it off. Listeners run
 * on the client thread.
 */
public enum BuiltInFeature {
    STUDIO("studio", "Jello Studio"),
    ORBIT("orbit", "Jello Orbit"),
    SPOTIFY("spotify", "Spotify");

    /** The {@code config.json} key holding the switches. */
    public static final String CONFIG_KEY = "features";

    private final String id;
    private final String title;
    private final List<Consumer<Boolean>> listeners = new CopyOnWriteArrayList<>();
    /** The player's switch, read from {@code config.json} once the client has started; null until then. */
    private volatile Boolean wanted;
    /** What the listeners were last told (the effective state). */
    private boolean announced = true;

    BuiltInFeature(String id, String title) {
        this.id = id;
        this.title = title;
    }

    /** The id in {@code config.json}: {@code studio}, {@code orbit}, {@code spotify}. */
    public String id() {
        return this.id;
    }

    /** The name players see: "Jello Studio", "Jello Orbit", "Spotify". A product name, never translated. */
    public String title() {
        return this.title;
    }

    /** Whether the feature runs now: the player has it on and this start is not in safe mode. */
    public boolean isEnabled() {
        return this.isWanted() && !safeMode();
    }

    /** The player's switch, which safe mode keeps for the next start. */
    public boolean isWanted() {
        Boolean value = this.wanted;
        if (value == null) {
            value = read(this.id);
            if (value == null) {
                // Before the client has read config.json: on, as a fresh client has it.
                return true;
            }
            this.wanted = value;
        }
        return value;
    }

    /**
     * Turns the feature on or off for the player, saves it, and tells the listeners when what runs changes (in safe
     * mode nothing runs either way, so they are told at the next start).
     */
    public void setEnabled(boolean on) {
        this.wanted = on;
        Client client = Client.getInstance();
        JsonObject features = features(client.config, true);
        features.addProperty(this.id, on);
        client.saveClientData();
        this.announce();
    }

    /** Called with the new state each time the feature starts or stops running. */
    public void addListener(Consumer<Boolean> listener) {
        this.listeners.add(listener);
    }

    public void removeListener(Consumer<Boolean> listener) {
        this.listeners.remove(listener);
    }

    /**
     * Tells the listeners of every feature whose running state changed since they were last told: called when safe mode
     * is decided (the first client mode is picked).
     */
    public static void refresh() {
        for (BuiltInFeature feature : values()) {
            feature.announce();
        }
    }

    private void announce() {
        boolean now = this.isEnabled();
        if (now == this.announced) {
            return;
        }
        this.announced = now;
        for (Consumer<Boolean> listener : this.listeners) {
            try {
                listener.accept(now);
            } catch (RuntimeException exception) {
                Client.logger.error("{}: a listener failed while it was turned {}", this.title, now ? "on" : "off", exception);
            }
        }
    }

    /** Safe mode, also while the game is still loading (Shift seen, or the launcher's flag). */
    private static boolean safeMode() {
        try {
            return PluginManager.safeModeAsked();
        } catch (RuntimeException | LinkageError exception) {
            return false;
        }
    }

    /** The saved switch for {@code id}, true when there is none; null before the client has read its config. */
    private static Boolean read(String id) {
        Client client = Client.getInstance();
        if (client.file == null) {
            return null;
        }
        return wantedIn(client.config, id);
    }

    /** The switch for {@code id} in a {@code config.json} object: true unless it says false. */
    static boolean wantedIn(JsonObject config, String id) {
        JsonObject features = features(config, false);
        JsonElement value = features == null ? null : features.get(id);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            return true;
        }
        return value.getAsBoolean();
    }

    static JsonObject features(JsonObject config, boolean create) {
        JsonElement element = config.get(CONFIG_KEY);
        if (element != null && element.isJsonObject()) {
            return element.getAsJsonObject();
        }
        if (!create) {
            return null;
        }
        JsonObject features = new JsonObject();
        config.add(CONFIG_KEY, features);
        return features;
    }
}
