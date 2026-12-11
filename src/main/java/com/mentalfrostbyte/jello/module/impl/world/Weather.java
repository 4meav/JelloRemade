package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Client-side weather override (upstream world.Weather, which could only remove rain). "Weather" picks clear, rain or
 * thunder and "Strength" sets how heavy it is; LevelMixin hands those levels to everything that reads the weather on
 * the client. Thunder also flashes the sky and plays distant thunder now and then, since real lightning comes from
 * the server. The server's weather is never touched, so turning the module off brings it straight back.
 *
 * <p>"Custom time"/"Time" are upstream's time changer (ClientClockInstanceMixin keeps the day number, so the moon
 * phase still advances).
 */
public class Weather extends Module {
    /** Chance per tick of a thunder flash at full strength: about one every 20 seconds. */
    private static final float THUNDER_CHANCE = 1.0F / 400.0F;

    private final RandomSource random = RandomSource.create();

    public Weather() {
        super(ModuleCategory.WORLD, "Weather", "Changes the weather and time you see");
        this.registerSetting(new ModeSetting("Weather", "Weather to show", "Clear", "Clear", "Rain", "Thunder"));
        this.registerSetting(new NumberSetting<>("Strength", "How heavy the rain or storm is", 1.0F, 0.1F, 1.0F, 0.05F)
                .setHidden(() -> "Clear".equals(this.getStringSettingValueByName("Weather"))));
        this.registerSetting(new BooleanSetting("Custom time", "Set the world time", true));
        this.registerSetting(new NumberSetting<>("Time", "Time to set the world to", 12000.0F, 0.0F, 24000.0F, 1.0F)
                .setHidden(() -> !this.getBooleanValueFromSettingName("Custom time")));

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
        VisualsHooks.customTime = -1L;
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
        VisualsHooks.customTime = this.getBooleanValueFromSettingName("Custom time")
                ? (long) this.getNumberValueBySettingName("Time") % 24000L
                : -1L;

        String weather = this.getStringSettingValueByName("Weather");
        float strength = this.getNumberValueBySettingName("Strength");
        VisualsHooks.rainOverride = "Clear".equals(weather) ? 0.0F : strength;
        VisualsHooks.thunderOverride = "Thunder".equals(weather) ? strength : 0.0F;
    }
}
