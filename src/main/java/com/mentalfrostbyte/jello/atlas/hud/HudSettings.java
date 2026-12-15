package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;

import java.util.List;

/**
 * The MiniMap 2 options (Hud board). They are the MiniMap module's own settings: the ones it already had keep their
 * names, so saved configs apply to MiniMap 2 as they are, and {@link #party} and {@link #options} are new. The old
 * "Waypoints" switch is the card's "Waypoint edge arrows" (waypoints themselves always show on MiniMap 2).
 */
public final class HudSettings {
    public final ModeSetting shape;
    public final BooleanSetting rotate;
    public final NumberSetting<Float> zoom;
    public final BooleanSetting route;
    public final BooleanSetting arrows;
    public final BooleanSetting coordinates;
    public final BooleanSetting north;
    public final BooleanSetting party = new BooleanSetting("Party members", "Your party's heads on the map", true);
    public final KeybindSetting options = new KeybindSetting("MiniMap options", "Opens the MiniMap options card");

    public HudSettings(ModeSetting shape, BooleanSetting rotate, NumberSetting<Float> zoom, BooleanSetting route,
                       BooleanSetting arrows, BooleanSetting coordinates, BooleanSetting north) {
        this.shape = shape;
        this.rotate = rotate;
        this.zoom = zoom;
        this.route = route;
        this.arrows = arrows;
        this.coordinates = coordinates;
        this.north = north;
    }

    /** The settings the module did not have before, to register after its own. */
    public List<Setting<?>> added() {
        return List.of(this.party, this.options);
    }

    public boolean round() {
        return this.shape.getModeIndex() == 1;
    }

    /** Zooms closer (positive) or further, within the slider's ends. */
    public void zoomBy(float amount) {
        float value = this.zoom.getCurrentValue() + amount;
        this.zoom.setCurrentValue(Math.max(this.zoom.getMin(), Math.min(this.zoom.getMax(), value)));
    }
}
