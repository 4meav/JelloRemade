package com.mentalfrostbyte.jello.module.impl.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.visx.TimeChanger;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Client-side weather override (upstream world.Weather, which could only remove rain). "Weather" picks clear, rain or
 * thunder and "Strength" sets how heavy it is; LevelMixin hands those levels to everything that reads the weather on
 * the client. Thunder also flashes the sky and plays distant thunder now and then, since real lightning comes from
 * the server. The server's weather is never touched, so turning the module off brings it straight back.
 *
 * <p>Upstream's "Custom time"/"Time" moved to {@link TimeChanger}; {@link #initialize(JsonObject)} carries them over
 * from old config entries.
 */
public class Weather extends Module {
    /** Chance per tick of a thunder flash at full strength: about one every 20 seconds. */
    private static final float THUNDER_CHANCE = 1.0F / 400.0F;

    private final RandomSource random = RandomSource.create();

    public Weather() {
        super(ModuleCategory.WORLD, "Weather", "Changes the weather you see");
        this.registerSetting(new ModeSetting("Weather", "Weather to show", "Clear", "Clear", "Rain", "Thunder"));
        this.registerSetting(new NumberSetting<>("Strength", "How heavy the rain or storm is", 1.0F, 0.1F, 1.0F, 0.05F)
                .setHidden(() -> "Clear".equals(this.getStringSettingValueByName("Weather"))));

        for (Setting<?> setting : this.getSettingMap().values()) {
            setting.addObserver(changed -> {
                if (this.isEnabled()) {
                    this.apply();
                }
            });
        }
    }

    @Override
    public void onEnable() {
        this.apply();
    }

    @Override
    public void onDisable() {
        VisualsHooks.rainOverride = -1.0F;
        VisualsHooks.thunderOverride = 0.0F;
    }

    /** After a config load, which sets the enabled flag and values without onEnable/onDisable or observers. */
    @Override
    public void initialize() {
        super.initialize();
        if (this.isEnabled()) {
            this.onEnable();
        } else {
            this.onDisable();
        }
    }

    /**
     * Old entries (upstream's, and ours before TimeChanger) also hold "Custom time", "Time" and "Disable rain":
     * <ul>
     *   <li>Weather on with "Custom time" on turns TimeChanger on at "Time", unless TimeChanger's own entry in the same
     *       config already turned it on (a later TimeChanger entry overrides this anyway).
     *   <li>"Disable rain" off meant Weather only changed the time. Weather now always sets the weather, so it stays off.
     * </ul>
     */
    @Override
    public JsonObject initialize(JsonObject config) {
        JsonObject result = super.initialize(config);
        boolean wasEnabled = readBoolean(config, "enabled", false);

        JsonObject customTime = option(config, "Custom time");
        if (wasEnabled && customTime != null && readBoolean(customTime, "value", false)) {
            TimeChanger timeChanger = Client.getInstance().getModule(TimeChanger.class);
            if (timeChanger != null && !timeChanger.isEnabled()) {
                JsonObject entry = new JsonObject();
                entry.addProperty("name", timeChanger.getName());
                entry.addProperty("enabled", true);
                JsonArray options = new JsonArray();
                JsonObject time = option(config, "Time");
                if (time != null) {
                    options.add(time.deepCopy());
                }
                entry.add("options", options);
                timeChanger.initialize(entry);
            }
        }

        JsonObject disableRain = option(config, "Disable rain");
        if (disableRain != null && !readBoolean(disableRain, "value", true)) {
            this.enabled = false;
        }
        return result;
    }

    private static @Nullable JsonObject option(JsonObject config, String name) {
        JsonElement options = config.get("options");
        if (options == null || !options.isJsonArray()) {
            return null;
        }

        for (JsonElement element : options.getAsJsonArray()) {
            if (element != null && element.isJsonObject()) {
                JsonElement optionName = element.getAsJsonObject().get("name");
                if (optionName != null && optionName.isJsonPrimitive() && name.equals(optionName.getAsString())) {
                    return element.getAsJsonObject();
                }
            }
        }
        return null;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        this.apply();

        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !"Thunder".equals(this.getStringSettingValueByName("Weather"))) {
            return;
        }

        if (this.random.nextFloat() < THUNDER_CHANCE * this.getNumberValueBySettingName("Strength")) {
            // What a client-side LightningBolt does, at a random spot 64-160 blocks away.
            level.setSkyFlashTime(2);
            double angle = this.random.nextDouble() * Math.PI * 2.0;
            double distance = 64.0 + this.random.nextDouble() * 96.0;
            level.playLocalSound(
                    player.getX() + Math.cos(angle) * distance, player.getY(), player.getZ() + Math.sin(angle) * distance,
                    SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER,
                    10000.0F, 0.8F + this.random.nextFloat() * 0.2F, false);
        }
    }

    private void apply() {
        String weather = this.getStringSettingValueByName("Weather");
        float strength = this.getNumberValueBySettingName("Strength");
        VisualsHooks.rainOverride = "Clear".equals(weather) ? 0.0F : strength;
        VisualsHooks.thunderOverride = "Thunder".equals(weather) ? strength : 0.0F;
    }
}
