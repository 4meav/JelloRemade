package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.ElytraSettings;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;

/**
 * {@link ElytraSettings} on the module's own settings, the ones its panel shows: reading and writing them here is the
 * same as using the panel (its observers hear the change, and the module saves them as usual).
 */
final class PanelSettings implements ElytraSettings {
    private final NumberSetting<Float> cruiseHeight;
    private final BooleanSetting fireworks;
    private final NumberSetting<Float> keepSpare;
    private final BooleanSetting swapSpare;
    private final NumberSetting<Float> landBelow;
    /** Its modes are {@link Nether}'s, in order. */
    private final ModeSetting nether;

    PanelSettings(NumberSetting<Float> cruiseHeight, BooleanSetting fireworks, NumberSetting<Float> keepSpare,
                  BooleanSetting swapSpare, NumberSetting<Float> landBelow, ModeSetting nether) {
        this.cruiseHeight = cruiseHeight;
        this.fireworks = fireworks;
        this.keepSpare = keepSpare;
        this.swapSpare = swapSpare;
        this.landBelow = landBelow;
        this.nether = nether;
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public int cruiseHeight() {
        return this.cruiseHeight.getCurrentValue().intValue();
    }

    @Override
    public void setCruiseHeight(int blocks) {
        this.cruiseHeight.setCurrentValue((float) CRUISE_HEIGHT.snap(blocks));
    }

    @Override
    public boolean allowFireworks() {
        return this.fireworks.getCurrentValue();
    }

    @Override
    public void setAllowFireworks(boolean on) {
        this.fireworks.setCurrentValue(on);
    }

    @Override
    public int keepSpare() {
        return this.keepSpare.getCurrentValue().intValue();
    }

    @Override
    public void setKeepSpare(int rockets) {
        this.keepSpare.setCurrentValue((float) KEEP_SPARE.snap(rockets));
    }

    @Override
    public boolean swapSpareElytra() {
        return this.swapSpare.getCurrentValue();
    }

    @Override
    public void setSwapSpareElytra(boolean on) {
        this.swapSpare.setCurrentValue(on);
    }

    @Override
    public int landBelow() {
        return this.landBelow.getCurrentValue().intValue();
    }

    @Override
    public void setLandBelow(int seconds) {
        this.landBelow.setCurrentValue((float) LAND_BELOW.snap(seconds));
    }

    @Override
    public Nether nether() {
        return Nether.values()[Math.min(this.nether.getModeIndex(), Nether.values().length - 1)];
    }

    @Override
    public void setNether(Nether nether) {
        this.nether.setModeByIndex(nether.ordinal());
    }
}
