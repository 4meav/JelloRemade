package com.mentalfrostbyte.jello.compat.via;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.data.JelloData;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The Minecraft versions this install can join, as the mode-select screen shows them (lane b5-splash): "1.8 – 26.4"
 * with the ViaFabric add-on, "1.8 – 26.3" with ViaFabricPlus, the game's own version ("26.4.1") alone without either. Worked out from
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
    /** The add-ons this release ships, as the launcher's Mods page lists them (written by the build; absent in dev runs). */
    private static final String SHIPPED = "/META-INF/jello/bundled-mods.json";
    private static volatile Boolean viaFabricShips;
    /** {@link JelloData#version()} when {@link #viaFabricShips} was worked out. */
    private static volatile int shipsFor = -1;

    /** A line the screen adds under the range. */
    public enum Hint {
        /** Nothing to add. */
        NONE,
        /** No multi-version add-on is on, and this release ships ViaFabric: the line says how to turn it on. */
        OFF,
        /**
         * An add-on is on but set to the game's own version, so the others need a pick first (ViaFabric's default:
         * client-side off). The mode screen's second line says so and points to Auto-detect.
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
        if (newest == null || (oldest.compareTo(newest) == 0 && newest.isNative())) {
            // nothing but the game's own version
            String own = ownVersion();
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

    /**
     * The game's own version in full ("26.4.1"): alone, it is exactly what joins, and a patch release can speak a protocol
     * of its own (26.4 and 26.4.1 do).
     */
    public static String ownVersion() {
        return TargetVersion.NATIVE.name();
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

    /** "1.8 – 26.4", or the one version ("26.4.1"). */
    public String label() {
        return this.multi() ? this.low + DASH + this.high : this.high;
    }

    /** The hint for the add-on installed now. */
    public static Hint currentHint() {
        boolean loaded = ViaCompat.isLoaded();
        boolean usable = loaded && ViaCompat.isPresent();
        return hint(loaded, usable, usable ? ViaCompat.targetVersion() : TargetVersion.NATIVE, viaFabricShips());
    }

    /**
     * @param loaded         a multi-version add-on is installed (Fabric loaded it)
     * @param usable         Jello can talk to it (it is set up and compatible)
     * @param globalChoice   its version for new connections, as its menus show it
     * @param viaFabricShips this release ships ViaFabric, so the launcher's Mods page can turn it on (not on 26.4.1 yet)
     */
    public static Hint hint(boolean loaded, boolean usable, TargetVersion globalChoice, boolean viaFabricShips) {
        if (!loaded) {
            return viaFabricShips ? Hint.OFF : Hint.NONE;
        }
        if (usable && globalChoice.isNative() && !globalChoice.isAutoDetect()) {
            return Hint.NATIVE;
        }
        return Hint.NONE;
    }

    /**
     * True when the add-on list for this client has ViaFabric: the Jello data's list for this Minecraft version when this
     * client is new enough for it (the launcher installs from that one), else the list built into the jar. False in dev
     * runs, which have neither.
     */
    static boolean viaFabricShips() {
        Boolean ships = viaFabricShips;
        int data = JelloData.version();
        if (ships == null || shipsFor != data) {
            ships = false;
            String minecraft = JelloData.minecraft();
            JelloData.Part online = minecraft == null ? null : JelloData.addonsFor(minecraft);
            byte[] bytes = online == null ? null : JelloData.cached(online);
            try (InputStream in = bytes != null ? new java.io.ByteArrayInputStream(bytes) : VersionRange.class.getResourceAsStream(SHIPPED)) {
                if (in != null) {
                    ships = lists(in, "viafabric");
                }
            } catch (IOException | RuntimeException ignored) {
                // no list, or one that cannot be read: say nothing about ViaFabric
            }
            viaFabricShips = ships;
            shipsFor = data;
        }
        return ships;
    }

    /** True when the add-on list {@code manifest} has a mod with id {@code modId}. */
    static boolean lists(InputStream manifest, String modId) throws IOException {
        try (InputStreamReader reader = new InputStreamReader(manifest, StandardCharsets.UTF_8)) {
            for (JsonElement mod : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("mods")) {
                if (modId.equals(mod.getAsJsonObject().get("id").getAsString())) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return this.label();
    }
}
