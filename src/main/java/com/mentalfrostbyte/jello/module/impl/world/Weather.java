package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream world.Weather (Weather / TimeChanger). Upstream rewrote the time packet and set the world's
 * rain strength every tick. 26.3 keeps the day in world clocks: ClientClockInstanceMixin keeps the day number and
 * replaces the time of day with "Time" (so the moon phase still advances), and LevelMixin returns 0 from
 * {@code Level.getRainLevel} on the client. Server state is never modified, so turning it off restores both at once.
 */
public class Weather extends Module {
    public Weather() {
        super(ModuleCategory.WORLD, "Weather", "Removes rain and changes the world's time");
        this.registerSetting(new BooleanSetting("Custom time", "Set the world time", true));
        this.registerSetting(new NumberSetting<>("Time", "Time to set the world to", 12000.0F, 0.0F, 24000.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Disable rain", "Disable rain", true));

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
        VisualsHooks.noWeather = false;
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
    }

    private void apply() {
        VisualsHooks.customTime = this.getBooleanValueFromSettingName("Custom time")
                ? (long) this.getNumberValueBySettingName("Time") % 24000L
                : -1L;
        VisualsHooks.noWeather = this.getBooleanValueFromSettingName("Disable rain");
    }
}
