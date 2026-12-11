package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** One Spotlight result. Built by {@link PaletteIndex}; run by {@link CommandPalette}. */
public final class PaletteItem {
    /** Result groups, in the order they appear when scores tie. */
    public enum Kind {
        ACTION("Actions", UxIcons.CHEVRON_RIGHT),
        MODULE("Modules", UxIcons.MODULE),
        SETTING("Settings", UxIcons.SETTING),
        WAYPOINT("Waypoints", UxIcons.WAYPOINT),
        COMMAND("Commands", UxIcons.COMMAND),
        FRIEND("Friends", UxIcons.FRIEND);

        public final String label;
        public final UxIcons icon;

        Kind(String label, UxIcons icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    /** One entry of the Alt+Return menu. {@code run} gets the palette, so it can stay open or change mode. */
    public record Action(String label, UxIcons icon, Consumer<CommandPalette> run) {
    }

    public final Kind kind;
    /** Stable id for pins, e.g. {@code module:KillAura}, {@code waypoint:<uuid>}. */
    public final String key;
    public final String title;
    public final String subtitle;
    public final UxIcons icon;
    /** Extra text matched at half weight (legacy names, the module of a setting). */
    public String alt = "";
    /** Right-hand detail (distance, value, key), or null. Evaluated every frame. */
    public Supplier<String> right;
    public boolean rightTabular;
    /** Non-null for toggles: drawn as a switch. */
    public BooleanSupplier state;
    public Consumer<CommandPalette> run;
    /** Tab: toggles a module in place. Null when the result has no toggle. */
    public Runnable tab;
    public final List<Action> more = new ArrayList<>();
    /** Distance used to order "Nearby waypoints". */
    public java.util.function.DoubleSupplier distance = () -> Double.MAX_VALUE;

    // filled by the search
    int score;
    int[] matches = new int[0];

    double distanceSort() {
        return this.distance.getAsDouble();
    }

    public PaletteItem(Kind kind, String key, String title, String subtitle, UxIcons icon) {
        this.kind = kind;
        this.key = key;
        this.title = title;
        this.subtitle = subtitle == null ? "" : subtitle;
        this.icon = icon;
    }
}
