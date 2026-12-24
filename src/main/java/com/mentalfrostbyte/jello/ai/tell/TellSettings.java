package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.config.ConfigIO;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Tell Jello's settings, saved in {@code jello/ai/tell.json}: on or off, the provider and each provider's model and
 * address, OpenAI-compatible prices, the inventory switch, the refusal fallback, the spending cap and whether the
 * first-use sheet was seen. Keys are never in here (see {@link TellKey}).
 */
public final class TellSettings {
    private static final Logger LOG = LoggerFactory.getLogger("Jello Tell");

    public static final double DEFAULT_CAP = 1.00;
    /** The cap choices in Settings, in dollars; "No cap" is null. */
    public static final List<Double> CAP_CHOICES = List.of(0.25, 0.50, 1.00, 2.00, 5.00, 10.00, 20.00);
    static final double MIN_CAP = 0.05;
    static final double MAX_CAP = 100.00;
    static final double MAX_PRICE = 1000.00;
    public static final String DEFAULT_OPENAI_BASE = "https://api.openai.com/v1";

    private final @Nullable Path file;
    private boolean enabled;
    private TellProvider provider = TellProvider.ANTHROPIC;
    private String anthropicModel = TellModels.DEFAULT.id();
    private String openaiBase = DEFAULT_OPENAI_BASE;
    private String openaiModel = "";
    private @Nullable Double openaiPriceIn;
    private @Nullable Double openaiPriceOut;
    private String ollamaBase = OllamaModel.DEFAULT_BASE;
    private String ollamaModel = "";
    private boolean inventory = true;
    private boolean refusalFallback = true;
    private @Nullable Double spendCap = DEFAULT_CAP;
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
                settings.provider = TellProvider.byId(string(json, "provider"));
                settings.anthropicModel = TellModels.orDefault(string(json, "model")).id();
                settings.openaiBase = orElse(string(json, "openaiBase"), DEFAULT_OPENAI_BASE);
                settings.openaiModel = orElse(string(json, "openaiModel"), "");
                settings.openaiPriceIn = price(number(json, "openaiPriceIn"));
                settings.openaiPriceOut = price(number(json, "openaiPriceOut"));
                settings.ollamaBase = orElse(string(json, "ollamaBase"), OllamaModel.DEFAULT_BASE);
                settings.ollamaModel = orElse(string(json, "ollamaModel"), "");
                settings.inventory = bool(json, "inventory", true);
                settings.refusalFallback = bool(json, "refusalFallback", true);
                JsonElement cap = json.get("spendCap");
                if (cap != null && cap.isJsonPrimitive() && cap.getAsJsonPrimitive().isString()
                        && "none".equals(cap.getAsString())) {
                    settings.spendCap = null;
                } else {
                    Double value = number(json, "spendCap");
                    settings.spendCap = value == null ? DEFAULT_CAP : clampCap(value);
                }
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
        json.addProperty("provider", this.provider.id());
        json.addProperty("model", this.anthropicModel);
        json.addProperty("openaiBase", this.openaiBase);
        json.addProperty("openaiModel", this.openaiModel);
        if (this.openaiPriceIn != null) {
            json.addProperty("openaiPriceIn", this.openaiPriceIn);
        }
        if (this.openaiPriceOut != null) {
            json.addProperty("openaiPriceOut", this.openaiPriceOut);
        }
        json.addProperty("ollamaBase", this.ollamaBase);
        json.addProperty("ollamaModel", this.ollamaModel);
        json.addProperty("inventory", this.inventory);
        json.addProperty("refusalFallback", this.refusalFallback);
        if (this.spendCap == null) {
            json.addProperty("spendCap", "none");
        } else {
            json.addProperty("spendCap", this.spendCap);
        }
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

    public TellProvider provider() {
        return this.provider;
    }

    public void setProvider(TellProvider provider) {
        this.provider = provider;
        this.save();
    }

    /** The model id for the current provider ("" when none is picked). */
    public String modelId() {
        return switch (this.provider) {
            case ANTHROPIC -> this.anthropicModel;
            case OPENAI -> this.openaiModel;
            case OLLAMA -> this.ollamaModel;
            case BUILT_IN -> TellProvider.BUILT_IN.id();
        };
    }

    /** Anthropic's model (default Haiku 5.5). */
    public TellModels.Model anthropicModel() {
        return TellModels.orDefault(this.anthropicModel);
    }

    public void setAnthropicModel(TellModels.Model model) {
        this.anthropicModel = model.id();
        this.save();
    }

    public String openaiBase() {
        return this.openaiBase;
    }

    /** False when the address isn't allowed (HTTPS, or HTTP to this computer only); nothing is saved then. */
    public boolean setOpenaiBase(String typed) {
        String clean = TellAddress.clean(typed);
        if (clean == null) {
            return false;
        }
        this.openaiBase = clean;
        this.save();
        return true;
    }

    public String openaiModel() {
        return this.openaiModel;
    }

    public void setOpenaiModel(String model) {
        this.openaiModel = TellText.cut(model, 120);
        this.save();
    }

    /** Dollars per million input tokens the player entered, or null (cost unknown). */
    public @Nullable Double openaiPriceIn() {
        return this.openaiPriceIn;
    }

    public @Nullable Double openaiPriceOut() {
        return this.openaiPriceOut;
    }

    /** Both prices, or null for "unknown"; negative or absurd prices are refused. */
    public boolean setOpenaiPrices(@Nullable Double in, @Nullable Double out) {
        if ((in != null && price(in) == null) || (out != null && price(out) == null)) {
            return false;
        }
        this.openaiPriceIn = in;
        this.openaiPriceOut = out;
        this.save();
        return true;
    }

    public String ollamaBase() {
        return this.ollamaBase;
    }

    public boolean setOllamaBase(String typed) {
        String clean = TellAddress.clean(typed);
        if (clean == null) {
            return false;
        }
        this.ollamaBase = clean;
        this.save();
        return true;
    }

    public String ollamaModel() {
        return this.ollamaModel;
    }

    public void setOllamaModel(String model) {
        this.ollamaModel = TellText.cut(model, 120);
        this.save();
    }

    /** Send the coarse inventory summary (on by default; PLAN.md section 15.3). */
    public boolean inventory() {
        return this.inventory;
    }

    public void setInventory(boolean on) {
        this.inventory = on;
        this.save();
    }

    /** Ask Anthropic to retry a refusal on another model (Opus 5.5 and Sonnet 5.5 only). */
    public boolean refusalFallback() {
        return this.refusalFallback;
    }

    public void setRefusalFallback(boolean on) {
        this.refusalFallback = on;
        this.save();
    }

    /** Dollars per game session, or null for "No cap" (PLAN.md section 15.4). */
    public @Nullable Double spendCap() {
        return this.spendCap;
    }

    /** Null = no cap; otherwise kept between $0.05 and $100. */
    public void setSpendCap(@Nullable Double dollars) {
        this.spendCap = dollars == null ? null : clampCap(dollars);
        this.save();
    }

    public boolean firstUseSeen() {
        return this.firstUseSeen;
    }

    public void setFirstUseSeen(boolean seen) {
        this.firstUseSeen = seen;
        this.save();
    }

    private static double clampCap(double dollars) {
        if (Double.isNaN(dollars)) {
            return DEFAULT_CAP;
        }
        return Math.max(MIN_CAP, Math.min(MAX_CAP, dollars));
    }

    private static @Nullable Double price(@Nullable Double dollars) {
        return dollars == null || dollars.isNaN() || dollars < 0 || dollars > MAX_PRICE ? null : dollars;
    }

    private static String orElse(@Nullable String value, String fallback) {
        return value == null ? fallback : value;
    }

    private static boolean bool(JsonObject json, String name, boolean fallback) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() ? value.getAsBoolean() : fallback;
    }

    private static @Nullable String string(JsonObject json, String name) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    private static @Nullable Double number(JsonObject json, String name) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsDouble() : null;
    }
}
