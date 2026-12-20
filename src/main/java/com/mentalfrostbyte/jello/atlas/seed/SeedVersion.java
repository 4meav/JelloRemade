package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The versions a world can have been made in, newest first, as the "World made in" list shows them: versions that make the
 * same land from a seed are one row. Land below 1.18 is made in another way and can't be worked out.
 */
public enum SeedVersion {
    V26_3("26.3", "26.4.1", 26_03_00, true),
    V26_2("26.2", null, 26_02_00, true),
    V1_21_5("1.21.5", "26.1", 1_21_05, true),
    V1_21_4("1.21.4", null, 1_21_04, true),
    V1_20("1.20", "1.21.3", 1_20_00, true),
    V1_19_3("1.19.3", "1.19.4", 1_19_03, true),
    V1_19("1.19", "1.19.2", 1_19_00, true),
    V1_18("1.18", "1.18.2", 1_18_00, true),
    OLDER("1.17", null, 0, false);

    /** "1.21.4" in "Paper 1.21.4"; the last one counts in "1.8 - 1.21.4". */
    private static final Pattern NUMBER = Pattern.compile("(?<![\\d.])(\\d{1,2})\\.(\\d{1,2})(?:\\.(\\d{1,2}))?(?![\\d])");

    private final String first;
    private final @Nullable String last;
    /** The first version of the row as one number: 1.21.4 is 12104, 26.3 is 260300. */
    private final int from;
    private final boolean possible;

    SeedVersion(String first, @Nullable String last, int from, boolean possible) {
        this.first = first;
        this.last = last;
        this.from = from;
        this.possible = possible;
    }

    /** "26.3 to 26.4.1", "1.21.4", "1.17 or older". */
    public String label() {
        if (this == OLDER) {
            return this.orOlder();
        }
        return this.last == null ? this.first : JelloText.t("atlas.seed.version.range", "{0} to {1}", this.first, this.last);
    }

    /** "1.21.5": the first version of the row. */
    String first() {
        return this.first;
    }

    /** This row and every older one: "1.17 or older". */
    public String orOlder() {
        return JelloText.t("atlas.seed.version.older", "{0} or older", this.last == null ? this.first : this.last);
    }

    /** Whether Jello can work out this version's land. */
    public boolean possible() {
        return this.possible;
    }

    /** Structures are only worked out for the versions whose placement was checked. */
    public boolean structures() {
        return this == V26_3;
    }

    /** "1.18": the oldest version whose land can be worked out. */
    public static String oldest() {
        SeedVersion oldest = V26_3;
        for (SeedVersion version : values()) {
            if (version.possible) {
                oldest = version;
            }
        }
        return oldest.first;
    }

    /** The row of a version name as a server gives it ("1.21.4", "Paper 1.20.6", "1.8 - 1.21.4"), or null for none. */
    public static @Nullable SeedVersion named(@Nullable String name) {
        String number = number(name);
        if (number == null) {
            return null;
        }
        String[] parts = number.split("\\.");
        int value = Integer.parseInt(parts[0]) * 10000 + Integer.parseInt(parts[1]) * 100 + (parts.length > 2 ? Integer.parseInt(parts[2]) : 0);
        for (SeedVersion version : values()) {
            if (value >= version.from) {
                return version;
            }
        }
        return OLDER;
    }

    /** "1.21.4" of "Paper 1.21.4", or null when there is no version number in it. */
    public static @Nullable String number(@Nullable String name) {
        if (name == null) {
            return null;
        }
        Matcher matcher = NUMBER.matcher(name);
        String found = null;
        while (matcher.find()) {
            int major = Integer.parseInt(matcher.group(1));
            if (major == 1 || major >= 26) {
                found = matcher.group();
            }
        }
        return found;
    }

    /** The row with this name in the settings, or null. */
    public static @Nullable SeedVersion byName(@Nullable String name) {
        for (SeedVersion version : values()) {
            if (version.name().equals(name)) {
                return version;
            }
        }
        return null;
    }
}
