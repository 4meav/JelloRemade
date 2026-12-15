package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;

import java.util.List;

/**
 * The MiniMap 2 options (Hud board). They belong to the MiniMap module, so they save with its config; they show in
 * the UI only in UI 6, where they replace the old minimap's shape, rotate, zoom, route, waypoint, north and
 * coordinate settings.
 */
public final class HudSettings {
    public final ModeSetting shape = new ModeSetting("Map shape", "The minimap's shape", 1, "Square", "Round");
    public final BooleanSetting rotate = new BooleanSetting("Rotate with view", "Turns the map with you; off keeps north up", true);
    public final NumberSetting<Float> zoom = new NumberSetting<>("Zoom level", "How close the map is", 1.5F, 1.0F, 3.0F, 0.25F);
    public final BooleanSetting route = new BooleanSetting("Route line", "The route you are following, on the map", true);
    public final BooleanSetting arrows = new BooleanSetting("Waypoint edge arrows", "Arrows on the edge for waypoints off the map", true);
    public final BooleanSetting party = new BooleanSetting("Party members", "Your party's heads on the map", true);
    public final BooleanSetting coordinates = new BooleanSetting("Show coordinates", "Your coordinates under the map", true);
    public final BooleanSetting north = new BooleanSetting("North marker", "An N on the edge pointing north", true);
    public final KeybindSetting options = new KeybindSetting("MiniMap options", "Opens the MiniMap options card");

    private final List<Setting<?>> all = List.of(this.shape, this.rotate, this.zoom, this.route, this.arrows,
            this.party, this.coordinates, this.north, this.options);

    public HudSettings() {
        this.all.forEach(setting -> setting.setHidden(() -> !AtlasHudEntry.ui6()));
    }

    public List<Setting<?>> all() {
        return this.all;
    }

    public boolean round() {
        return this.shape.getModeIndex() == 1;
    }

    /** One zoom step closer ({@code 1}) or further ({@code -1}). */
    public void zoomStep(int direction) {
        float value = this.zoom.getCurrentValue() + direction * 0.25F;
        this.zoom.setCurrentValue(Math.max(this.zoom.getMin(), Math.min(this.zoom.getMax(), value)));
    }
}
