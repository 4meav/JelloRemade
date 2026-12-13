package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.settings.Setting;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** One Spotlight result. Built by {@link PaletteIndex}, ranked by {@link SpotlightSearch}, run by the Spotlight. */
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
        /** The section header, drawn in capitals. */
        public final String header;
        public final UxIcons icon;

        Kind(String label, UxIcons icon) {
            this.label = label;
            this.header = label.toUpperCase(Locale.ROOT);
            this.icon = icon;
        }
    }

    /** One entry of the Alt+Return menu. {@code run} gets the Spotlight, so it can stay open or change mode. */
    public record Action(String label, UxIcons icon, Consumer<SpotlightHost> run) {
    }

    public final Kind kind;
    /** Stable id for pins and recents, e.g. {@code module:KillAura}, {@code waypoint:<uuid>}. */
    public final String key;
    public final String title;
    public final String subtitle;
    public final UxIcons icon;
    /** Extra text matched at half weight (legacy names, category, the module of a setting). */
    public String alt = "";
    /** Long text matched last, contiguous only (a module's description). */
    public String description = "";
    /** Drawn before the title with chevrons between: a setting's module, then any parent option. */
    public String[] path = new String[0];
    /** Right-hand detail (distance, value, key), or null. Read when the row is laid out and a few times a second. */
    public Supplier<String> right;
    public boolean rightTabular;
    /** Non-null for toggles: drawn as ON / OFF. */
    public BooleanSupplier state;
    /** Null for always searchable; otherwise hidden while false (a setting hidden by another, an inactive mode's). */
    public BooleanSupplier visible;
    public Consumer<SpotlightHost> run;
    /** Tab: toggles in place (a module, a boolean setting, a switch action). Null when the result has no toggle. */
    public Runnable tab;
    public final List<Action> more = new ArrayList<>();
    /** Distance used to order "Nearby waypoints". */
    public java.util.function.DoubleSupplier distance = () -> Double.MAX_VALUE;
    /** For a setting: true while its module is on, which lifts it over equal matches of modules that are off. */
    public BooleanSupplier active;
    /** For a setting: its module's key ({@code module:KillAura}); a recently used module lifts its settings a little. */
    public String parentKey;
    /** The module a module or setting result belongs to, else null. */
    public Module module;
    /** The setting of a setting result, else null. */
    public Setting<?> setting;

    // lower-cased match texts, made on first search
    String titleLower;
    String altLower;
    String descriptionLower;

    double distanceSort() {
        return this.distance.getAsDouble();
    }

    boolean isVisible() {
        return this.visible == null || this.visible.getAsBoolean();
    }

    void prepare() {
        if (this.titleLower == null) {
            this.titleLower = this.title.toLowerCase(Locale.ROOT);
            this.altLower = this.alt.toLowerCase(Locale.ROOT);
            this.descriptionLower = this.description.toLowerCase(Locale.ROOT);
        }
    }

    public PaletteItem(Kind kind, String key, String title, String subtitle, UxIcons icon) {
        this.kind = kind;
        this.key = key;
        this.title = title;
        this.subtitle = subtitle == null ? "" : subtitle;
        this.icon = icon;
    }
}
