package com.mentalfrostbyte.jello.pathing;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * C5: the pathfinder's own settings, for the Baritone Settings screen (07 §D.1 screen 7). 254 settings on Baritone 1.20.0.
 * Function-valued (Java-only) settings are left out.
 */
public interface PathingSettings {

    /** Topic groups from research 07 §C.3, in display order. */
    enum Group {
        MOVEMENT("Movement"),
        PATHFINDING("Pathfinding"),
        RENDER("Render & colours"),
        BUILDER("Builder"),
        ELYTRA("Elytra"),
        CHAT("Chat & notifications"),
        MINING("Mining"),
        EXPLORE_FARM_FOLLOW("Explore, farm & follow"),
        CACHE("Cache & waypoints");

        public final String displayName;

        Group(String displayName) {
            this.displayName = displayName;
        }
    }

    /** Which widget to show. OTHER (maps, Vec3i, rotation, mirror, string lists) uses a validated text field. */
    enum Kind {
        BOOLEAN, INT, LONG, FLOAT, DOUBLE, STRING, COLOR, BLOCK_LIST, ITEM_LIST, OTHER
    }

    interface Setting {
        String name();

        Group group();

        Kind kind();

        /** Baritone's javadoc text when available (P1: generated at build time), else null. */
        @Nullable String description();

        /**
         * Current value, typed by kind: Boolean, Integer, Long, Float, Double, String, {@code java.awt.Color},
         * {@code List<Block>}, {@code List<Item>}; OTHER returns {@link #valueString()}.
         */
        Object value();

        Object defaultValue();

        /** Sets a typed value (same types as {@link #value()}). Throws IllegalArgumentException on a wrong type. */
        void set(Object value);

        /** Value in Baritone's own text syntax (what {@code #set} accepts). */
        String valueString();

        String defaultValueString();

        /** Parses Baritone's text syntax and applies it. Returns false (value unchanged) when it does not parse. */
        boolean parseAndSet(String text);

        boolean isModified();

        void reset();
    }

    List<Setting> all();

    @Nullable Setting byName(String name);

    /** Writes modified settings to Baritone's settings file. Call when the screen closes. */
    void save();

    /** Re-applies Sigma's first-run defaults (§8 item 6) and saves. */
    void resetToSigmaDefaults();
}
