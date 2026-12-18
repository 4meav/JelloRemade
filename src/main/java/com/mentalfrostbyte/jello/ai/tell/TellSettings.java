package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.config.ConfigIO;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Tell Jello's settings, saved in {@code sigma5/ai/tell.json}: on or off, provider, model, the inventory switch, the
 * refusal fallback and whether the first-use sheet was seen. The key is never in here (see {@link TellKey}).
 */
public final class TellSettings {
    private static final Logger LOG = LoggerFactory.getLogger("Jello Tell");

    public static final String PROVIDER_ANTHROPIC = "anthropic";

    private final @Nullable Path file;
    private boolean enabled;
    private String provider = PROVIDER_ANTHROPIC;
    private String model = TellModels.DEFAULT.id();
    private boolean inventory;
    private boolean refusalFallback = true;
    private boolean firstUseSeen;

    /** @param file where to save, or null to keep the settings in memory (tests) */
    public TellSettings(@Nullable Path file) {
        this.file = file;
    }

    /** Reads {@code file}; defaults for anything missing or unreadable. */
    public static TellSettings load(Path file) {
        TellSettings settings = new TellSettings(file);
        try {
            JsonObject json = ConfigIO.read(file);
            if (json != null) {
                settings.enabled = bool(json, "enabled", false);
                settings.provider = PROVIDER_ANTHROPIC;
                settings.model = TellModels.orDefault(string(json, "model")).id();
                settings.inventory = bool(json, "inventory", false);
                settings.refusalFallback = bool(json, "refusalFallback", true);
                settings.firstUseSeen = bool(json, "firstUseSeen", false);
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("Couldn't read Tell Jello settings: {}", e.getClass().getSimpleName());
        }
        return settings;
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("enabled", this.enabled);
        json.addProperty("provider", this.provider);
        json.addProperty("model", this.model);
        json.addProperty("inventory", this.inventory);
        json.addProperty("refusalFallback", this.refusalFallback);
        json.addProperty("firstUseSeen", this.firstUseSeen);
        return json;
    }

    private void save() {
        if (this.file == null) {
            return;
        }
        try {
            ConfigIO.write(this.file, this.toJson());
        } catch (IOException e) {
            LOG.warn("Couldn't save Tell Jello settings: {}", e.getClass().getSimpleName());
        }
    }

    /** Off by default: nothing is ever sent until the player turns it on. */
    public boolean enabled() {
        return this.enabled;
    }

    public void setEnabled(boolean on) {
        this.enabled = on;
        this.save();
    }

    public String provider() {
        return this.provider;
    }

    public TellModels.Model model() {
        return TellModels.orDefault(this.model);
    }

    public void setModel(TellModels.Model model) {
        this.model = model.id();
        this.save();
    }

    /** Send the coarse inventory summary (off by default; PLAN.md question 4). */
    public boolean inventory() {
        return this.inventory;
    }

    public void setInventory(boolean on) {
        this.inventory = on;
        this.save();
    }

    /** Ask Anthropic to retry a refusal on another model (PLAN.md question 3). */
    public boolean refusalFallback() {
        return this.refusalFallback;
    }

    public void setRefusalFallback(boolean on) {
        this.refusalFallback = on;
        this.save();
    }

    public boolean firstUseSeen() {
        return this.firstUseSeen;
    }

    public void setFirstUseSeen(boolean seen) {
        this.firstUseSeen = seen;
        this.save();
    }

    private static boolean bool(JsonObject json, String name, boolean fallback) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() ? value.getAsBoolean() : fallback;
    }

    private static @Nullable String string(JsonObject json, String name) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }
}
