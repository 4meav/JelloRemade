package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.settings.Setting;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/** One Spotlight result. Built by {@link PaletteIndex}, ranked by {@link SpotlightSearch}, run by the Spotlight. */
public final class PaletteItem {
    /** Result groups, in the order they appear when scores tie. */
    public enum Kind {
        QUICK(UxIcons.RETURN),
        PLACE(UxIcons.WAYPOINT),
        PERSON(UxIcons.FRIEND),
        PARTY(UxIcons.FRIEND),
        STUDIO(UxIcons.PLAY),
        SERVER(UxIcons.LIST),
        SCREEN(UxIcons.HUD),
        ACTION(UxIcons.CHEVRON_RIGHT),
        MODULE(UxIcons.MODULE),
        SETTING(UxIcons.SETTING),
        COMMAND(UxIcons.COMMAND),
        FRIEND(UxIcons.FRIEND);

        public final UxIcons icon;

        Kind(UxIcons icon) {
            this.icon = icon;
        }

        /** The group's name in the current language. */
        public String label() {
            return switch (this) {
                case QUICK -> JelloText.t("spotlight.kind.quick", "Quick answer");
                case PLACE -> JelloText.t("spotlight.kind.place", "Places");
                case PERSON -> JelloText.t("spotlight.kind.person", "People");
                case PARTY -> JelloText.t("spotlight.kind.party", "Party");
                case STUDIO -> JelloText.t("spotlight.kind.studio", "Studio");
                case SERVER -> JelloText.t("spotlight.kind.server", "Servers");
                case SCREEN -> JelloText.t("spotlight.kind.screen", "Screens");
                case ACTION -> JelloText.t("spotlight.kind.action", "Actions");
                case MODULE -> JelloText.t("spotlight.kind.module", "Modules");
                case SETTING -> JelloText.t("spotlight.kind.setting", "Settings");
                case COMMAND -> JelloText.t("spotlight.kind.command", "Commands");
                case FRIEND -> JelloText.t("spotlight.kind.friend", "Friends");
            };
        }

        /** The section header, drawn in capitals. */
        public String header() {
            return this.label().toUpperCase(Locale.ROOT);
        }
    }

    /**
     * One entry of the Alt+Return menu. {@code run} gets the Spotlight, so it can stay open or change mode. {@code hint}
     * is shown at the right ("" for none); a {@code danger} entry is red and runs only on a second press.
     */
    public record Action(String label, UxIcons icon, Consumer<SpotlightHost> run, String hint, boolean danger) {
        public Action(String label, UxIcons icon, Consumer<SpotlightHost> run) {
            this(label, icon, run, "", false);
        }

        public Action(String label, UxIcons icon, String hint, Consumer<SpotlightHost> run) {
            this(label, icon, run, hint == null ? "" : hint, false);
        }
    }

    /** A button drawn on the row itself ("Join", "Message", "Copy"). Disabled ones are drawn faded and do nothing. */
    public record Button(String label, boolean primary, boolean enabled, Consumer<SpotlightHost> run) {
    }

    /** What a row draws in its icon column instead of its {@link #icon}. */
    public sealed interface Art {
        /** A player's face with a presence dot. */
        record Face(UUID player, Dot dot) implements Art {
        }

        /** A Studio poster; the icon is drawn while it loads and when there is none. */
        record Poster(Path file) implements Art {
        }

        /** A small picture decoded off the client thread under {@code key} (a server's icon). */
        record Picture(String key, Supplier<BufferedImage> load) implements Art {
        }

        /** An item, by its id: a crop to farm. */
        record Item(String id) implements Art {
        }

        /** A coloured square with a white glyph: a place in its colour, the record button. */
        record Tile(int color, UxIcons glyph) implements Art {
        }
    }

    /** Presence, as the dot on a face shows it. */
    public enum Dot {
        /** In game on a server: blue. */
        PLAYING,
        /** In the launcher, a menu or singleplayer: green. */
        ONLINE,
        /** A grey ring. */
        OFFLINE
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
    /** Draws {@link #right} as a key cap (module and profile hints are always key caps). */
    public boolean rightKeycap;
    /** Non-null for toggles: drawn as ON / OFF. */
    public BooleanSupplier state;
    /** Null for always searchable; otherwise hidden while false (a setting hidden by another, an inactive mode's). */
    public BooleanSupplier visible;
    public Consumer<SpotlightHost> run;
    /** Shift+Return: the row's second action (Message, Go there). */
    public Consumer<SpotlightHost> second;
    /** Tab: toggles in place (a module, a boolean setting, a switch action). Null when the result has no toggle. */
    public Runnable tab;
    public final List<Action> more = new ArrayList<>();
    public final List<Button> buttons = new ArrayList<>();
    public Art art;
    /** Faces drawn before the right hint: the friends on a server. */
    public final List<UUID> faces = new ArrayList<>();
    /** For a place in this dimension: the way there relative to where the player looks, in degrees; else NaN. */
    public DoubleSupplier heading;
    /** A quick answer's working ("From Overworld 120, -40 · divided by 8"): drawn under the large title. */
    public String working;
    /**
     * Non-null when Return must be pressed twice (leaving a server, leaving the party); shown as the subtitle after the
     * first press.
     */
    public Supplier<String> confirm;
    /** A small tag after the subtitle with a puzzle piece: the plugin the result comes from, or null. */
    public String chip;
    /** Drawn faded: cached data the service cannot be asked about now. */
    public boolean dimmed;
    /** Added to the match score: what fits where the player is now. */
    public int boost;
    /** Added when four letters or more start a word of the alias: a word people type for this one result. */
    public int keywordBoost;
    /** Listed under "Suggested" on the empty bar. */
    public boolean suggested;
    /** Overrides the kind's group header ("PARTY · 3 OF 8"). */
    public String header;
    /** Distance used to order "Nearby places". */
    public DoubleSupplier distance = () -> Double.MAX_VALUE;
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

    /** Keeps the English title searchable when the shown one is translated (an alias at half weight). */
    public PaletteItem english(String english) {
        if (!english.equals(this.title)) {
            this.alt = this.alt.isEmpty() ? english : this.alt + " " + english;
        }
        return this;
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
