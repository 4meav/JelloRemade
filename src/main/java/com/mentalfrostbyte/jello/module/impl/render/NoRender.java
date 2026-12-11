package com.mentalfrostbyte.jello.module.impl.render;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Set;

/**
 * New P0 parity module that merges upstream AntiBlind, NoHurtCam, LowFire and NoServerInfo. Every option only
 * flips a flag in {@link VisualsHooks}; the mixins in {@code mixin.visuals} read them:
 * <ul>
 *   <li>Hurt camera: CameraMixin sets the camera render state's hurtTime to -1 (GameRenderer.bobHurt returns).</li>
 *   <li>Blindness/Darkness: MobEffectFogEnvironmentMixin, CameraMixin (sky), LightmapRenderStateExtractorMixin.</li>
 *   <li>Nausea, portal, fire, water, in-wall: LevelExtractorMixin (player render state), HudMixin, ScreenEffectRendererMixin.</li>
 *   <li>Boss bar, scoreboard: HudMixin. Upstream dropped the packets instead, which also broke the boss bar for other mods.</li>
 * </ul>
 * Nothing removes effects from the player any more (upstream AntiBlind called removePotionEffect client-side).
 */
public class NoRender extends Module {
    /** Upstream LowFire's fire height, used here as the overlay's alpha (26.3 draws the fire overlay at full height). */
    private static final float LOW_FIRE_ALPHA = 0.14F;
    /** Upstream modules merged into this one. */
    private static final Set<String> MERGED = Set.of("AntiBlind", "NoHurtCam", "LowFire", "NoServerInfo");

    public NoRender() {
        super(ModuleCategory.RENDER, "NoRender", "Hides overlays and effects that get in the way");
        this.registerSetting(new BooleanSetting("Hurt camera", "Removes the camera shake when you get hurt", true));
        this.registerSetting(new BooleanSetting("Blindness", "Removes the blindness fog", true));
        this.registerSetting(new BooleanSetting("Darkness", "Removes the darkness pulse and fog", true));
        this.registerSetting(new BooleanSetting("Nausea", "Removes the nausea wobble", true));
        this.registerSetting(new ModeSetting("Fire overlay", "How to draw the fire on screen while burning", "Low", "Vanilla", "Low", "None"));
        this.registerSetting(new BooleanSetting("Portal overlay", "Removes the nether portal overlay", false));
        this.registerSetting(new BooleanSetting("Pumpkin overlay", "Removes the carved pumpkin overlay", true));
        this.registerSetting(new BooleanSetting("Powder snow overlay", "Removes the frost overlay", false));
        this.registerSetting(new BooleanSetting("Water overlay", "Removes the underwater overlay", false));
        this.registerSetting(new BooleanSetting("In-wall overlay", "Removes the block texture when your head is in a block", true));
        this.registerSetting(new BooleanSetting("Totem animation", "Removes the totem of undying animation", false));
        this.registerSetting(new BooleanSetting("Boss bar", "Hides the boss bars at the top", false));
        this.registerSetting(new BooleanSetting("Scoreboard", "Hides the server scoreboard", false));

        for (Setting<?> setting : this.getSettingMap().values()) {
            setting.addObserver(changed -> {
                if (this.isEnabled()) {
                    this.apply();
                }
            });
        }

        // CR-M5-1: once lane D unregisters the four merged stubs, each of MERGED becomes a legacy name here
        // (for (String name : MERGED) this.addLegacyName(name);) and initialize(JsonObject) maps their old entries.
        // ModuleRegistryTest rejects a legacy name that is still a registered module, so not before.
    }

    @Override
    public void onEnable() {
        this.apply();
    }

    @Override
    public void onDisable() {
        VisualsHooks.noHurtCam = false;
        VisualsHooks.noBlindness = false;
        VisualsHooks.noDarkness = false;
        VisualsHooks.noNausea = false;
        VisualsHooks.noFireOverlay = false;
        VisualsHooks.fireOverlayAlpha = -1.0F;
        VisualsHooks.noPortalOverlay = false;
        VisualsHooks.noPumpkinOverlay = false;
        VisualsHooks.noPowderSnowOverlay = false;
        VisualsHooks.noWaterOverlay = false;
        VisualsHooks.noBlockOverlay = false;
        VisualsHooks.noTotemAnimation = false;
        VisualsHooks.noBossBar = false;
        VisualsHooks.noScoreboard = false;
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

    @EventTarget
    public void onUpdate(EventUpdate event) {
        // A config load enables modules without onEnable and sets values without notifying observers.
        this.apply();
    }

    private void apply() {
        VisualsHooks.noHurtCam = this.getBooleanValueFromSettingName("Hurt camera");
        VisualsHooks.noBlindness = this.getBooleanValueFromSettingName("Blindness");
        VisualsHooks.noDarkness = this.getBooleanValueFromSettingName("Darkness");
        VisualsHooks.noNausea = this.getBooleanValueFromSettingName("Nausea");

        String fire = this.getStringSettingValueByName("Fire overlay");
        VisualsHooks.noFireOverlay = fire.equals("None");
        VisualsHooks.fireOverlayAlpha = fire.equals("Low") ? LOW_FIRE_ALPHA : -1.0F;

        VisualsHooks.noPortalOverlay = this.getBooleanValueFromSettingName("Portal overlay");
        VisualsHooks.noPumpkinOverlay = this.getBooleanValueFromSettingName("Pumpkin overlay");
        VisualsHooks.noPowderSnowOverlay = this.getBooleanValueFromSettingName("Powder snow overlay");
        VisualsHooks.noWaterOverlay = this.getBooleanValueFromSettingName("Water overlay");
        VisualsHooks.noBlockOverlay = this.getBooleanValueFromSettingName("In-wall overlay");
        VisualsHooks.noTotemAnimation = this.getBooleanValueFromSettingName("Totem animation");
        VisualsHooks.noBossBar = this.getBooleanValueFromSettingName("Boss bar");
        VisualsHooks.noScoreboard = this.getBooleanValueFromSettingName("Scoreboard");
    }

    /**
     * Config entries saved under a legacy name (F1 CR-1 routes them here once lane D unregisters the four old stubs)
     * are merged instead of loaded: the old module's enabled state turns NoRender on (never off: another merged module
     * may have been on) and sets the options it stood for, so an old config hides exactly what it did. Entries under
     * "NoRender" load normally; ModuleManager skips legacy entries when the same config has one.
     */
    @Override
    public JsonObject initialize(JsonObject config) {
        JsonElement name = config.get("name");
        String legacyName = name != null && name.isJsonPrimitive() ? name.getAsString() : this.getName();
        if (!MERGED.contains(legacyName)) {
            return super.initialize(config);
        }

        boolean wasEnabled = readBoolean(config, "enabled", false);
        switch (legacyName) {
            case "AntiBlind" -> {
                this.setBoolean("Blindness", wasEnabled);
                this.setBoolean("Nausea", wasEnabled);
            }
            case "NoHurtCam" -> this.setBoolean("Hurt camera", wasEnabled);
            case "LowFire" -> ((ModeSetting) this.getSettingMap().get("Fire overlay")).setCurrentValue(wasEnabled ? "Low" : "Vanilla");
            case "NoServerInfo" -> {
                this.setBoolean("Boss bar", wasEnabled);
                this.setBoolean("Scoreboard", wasEnabled);
            }
            default -> {
            }
        }

        if (wasEnabled) {
            // Like Module.initialize: the flag only; ModuleManager.load registers enabled modules on the bus.
            this.enabled = true;
        }
        return config;
    }

    @SuppressWarnings("unchecked")
    private void setBoolean(String name, boolean value) {
        ((Setting<Boolean>) this.getSettingMap().get(name)).setCurrentValue(value);
    }
}
