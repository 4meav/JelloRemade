package com.mentalfrostbyte.jello.compat.via;

import java.util.List;

/**
 * The Minecraft versions this install can join, as the mode-select screen shows them (lane b5-splash): "1.8 – 26.4"
 * with the ViaFabric add-on, "1.8 – 26.3" with ViaFabricPlus, "26.3" alone without either. Worked out from
 * {@link ViaCompat#availableVersions()}, never written by hand, so it follows the add-on that is on and the game's own
 * version.
 * <p>On a client, ViaVersion is what joins older servers and ViaBackwards what joins newer ones (26.4 from 26.3);
 * ViaFabric ships with both, so its range runs from 1.8 to 26.4.
 */
public final class VersionRange {
    /** What ViaFabric reaches with the ViaVersion and ViaBackwards Jello ships: the hint for turning it on names it. */
    public static final String VIAFABRIC_LOW = "1.8";
    public static final String VIAFABRIC_HIGH = "26.4";
    /** The lowest version the screen names: older ones (ViaFabricPlus reaches classic) still read "1.8", as Jello did. */
    private static final String FLOOR = "1.8";
    private static final String DASH = " – ";

    /** A line the screen adds under the range. */
    public enum Hint {
        /** Nothing to add. */
        NONE,
        /** No multi-version add-on is on: only the game's own version joins. */
        OFF,
        /**
         * An add-on is on but set to the game's own version, so the others need a pick first (ViaFabric's default:
         * client-side off). The mode screen shows no line for it yet: that line has no approved board.
         */
        NATIVE
    }

    private final String low;
    private final String high;

    private VersionRange(String low, String high) {
        this.low = low;
        this.high = high;
    }

    /** The range the installed add-on reaches now; just the native version without one. */
    public static VersionRange current() {
        return of(ViaCompat.availableVersions());
    }

    /** The range of {@code versions} (any order; auto-detect and April Fools entries are ignored). */
    public static VersionRange of(List<TargetVersion> versions) {
        TargetVersion oldest = null;
        TargetVersion newest = null;
        for (TargetVersion version : versions) {
            if (version == null || version.isAutoDetect() || version.era() == TargetVersion.Era.SPECIAL) {
                continue;
            }
            if (oldest == null || version.compareTo(oldest) < 0) {
                oldest = version;
            }
            if (newest == null || version.compareTo(newest) > 0) {
                newest = version;
            }
        }
        if (newest == null) {
            String own = shortName(TargetVersion.NATIVE);
            return new VersionRange(own, own);
        }
        String low = oldest.olderThanOrEqualTo(TargetVersion.V1_8) ? FLOOR : shortName(oldest);
        return new VersionRange(low, shortName(newest));
    }

    /**
     * A version's short name for the range: the first name of a span ("1.16.4-1.16.5" is "1.16"), major and minor only
     * ("26.4.1" is "26.4"), without ViaVersion's ".x" ("1.8.x" is "1.8").
     */
    public static String shortName(TargetVersion version) {
        String name = version.name();
        int span = name.indexOf('-');
        if (span > 0) {
            name = name.substring(0, span);
        }
        if (name.endsWith(".x")) {
            name = name.substring(0, name.length() - 2);
        }
        int first = name.indexOf('.');
        int second = first < 0 ? -1 : name.indexOf('.', first + 1);
        return second > 0 ? name.substring(0, second) : name;
    }

    public String low() {
        return this.low;
    }

    public String high() {
        return this.high;
    }

    /** More than one version: an add-on is on and reaches others. */
    public boolean multi() {
        return !this.low.equals(this.high);
    }

    /** "1.8 – 26.4", or the one version ("26.3"). */
    public String label() {
        return this.multi() ? this.low + DASH + this.high : this.high;
    }

    /** The hint for the add-on installed now. */
    public static Hint currentHint() {
        boolean loaded = ViaCompat.isLoaded();
        boolean usable = loaded && ViaCompat.isPresent();
        return hint(loaded, usable, usable ? ViaCompat.targetVersion() : TargetVersion.NATIVE);
    }

    /**
     * @param loaded       a multi-version add-on is installed (Fabric loaded it)
     * @param usable       Jello can talk to it (it is set up and compatible)
     * @param globalChoice its version for new connections, as its menus show it
     */
    public static Hint hint(boolean loaded, boolean usable, TargetVersion globalChoice) {
        if (!loaded) {
            return Hint.OFF;
        }
        if (usable && globalChoice.isNative() && !globalChoice.isAutoDetect()) {
            return Hint.NATIVE;
        }
        return Hint.NONE;
    }

    @Override
    public String toString() {
        return this.label();
    }
}
