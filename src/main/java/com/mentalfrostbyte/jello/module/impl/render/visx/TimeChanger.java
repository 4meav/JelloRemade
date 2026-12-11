package com.mentalfrostbyte.jello.module.impl.render.visx;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

/**
 * TimeChanger (lane VISX): the time of day you see, client side only. Writes {@link VisualsHooks#customTime}, which
 * lane M5's ClientClockInstanceMixin hands to the client world clocks (the server's time is untouched). "Lock moon
 * phase" also fixes the day number the clocks report, so the chosen moon phase shows every night
 * ({@code mixin.visx.ClientClockInstanceVisxMixin}). Weather (clear/rain/thunder) stays in the Weather module.
 * <p>Weather's own "Custom time" writes the same switch; the tick listener runs at the lowest priority so
 * TimeChanger's time wins while both are on.
 */
public class TimeChanger extends Module {
    static final String[] PHASES = {"Full moon", "Waning gibbous", "Third quarter", "Waning crescent", "New moon",
            "Waxing crescent", "First quarter", "Waxing gibbous"};

    private final NumberSetting<Float> time;
    private final BooleanSetting lockMoon;
    private final ModeSetting moonPhase;

    public TimeChanger() {
        super(ModuleCategory.WORLD, "TimeChanger", "Changes the time of day you see");
        this.registerSetting(this.time = new NumberSetting<>("Time", "Time of day in ticks (0 sunrise, 6000 noon, 18000 midnight)",
                18000.0F, 0.0F, 24000.0F, 100.0F));
        this.registerSetting(this.lockMoon = new BooleanSetting("Lock moon phase", "Always show the same moon phase", false));
        this.registerSetting(this.moonPhase = new ModeSetting("Moon phase", "Moon phase to show", 0, PHASES));
        this.moonPhase.setHidden(() -> !this.lockMoon.getCurrentValue());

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
        VisxHooks.moonPhase = -1;
    }

    /** After a config load, which sets the enabled flag and values without onEnable/onDisable or observers. */
    @Override
    public void initialize() {
        super.initialize();
        if (this.isEnabled()) {
            this.onEnable();
        } else {
            VisxHooks.moonPhase = -1;
        }
    }

    @EventTarget
    @LowestPriority
    public void onUpdate(EventUpdate event) {
        this.apply();
    }

    private void apply() {
        VisualsHooks.customTime = (long) (float) this.time.getCurrentValue() % 24000L;
        VisxHooks.moonPhase = this.lockMoon.getCurrentValue() ? Math.max(0, this.moonPhase.getModeIndex()) : -1;
    }
}
