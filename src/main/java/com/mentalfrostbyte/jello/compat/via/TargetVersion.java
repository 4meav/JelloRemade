package com.mentalfrostbyte.jello.compat.via;

import net.minecraft.SharedConstants;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * A Minecraft protocol version as Sigma sees it: the version ViaFabricPlus translates to, or the native 26.4.1 version
 * when ViaFabricPlus is absent. Immutable, safe to compare from any thread.
 * <p>Ordering follows ViaVersion's: first the {@link Era} (protocol ids restarted for classic, alpha, beta and the
 * pre-netty releases), then the protocol id. April Fools and other {@link Era#SPECIAL} versions sort right after the
 * release ViaVersion places them next to. The auto-detect pseudo version ({@link #isAutoDetect()}) only shows up in
 * menus before a connection, sorts right after native, and behaves like native in every comparison helper that a
 * module would use ({@code olderThan...} is false for it).
 * <p>Equality: era and protocol id (plus the name for {@link Era#SPECIAL}), so {@link #V1_8} equals the 1.8 entry of
 * {@link ViaCompat#availableVersions()}.
 * <p>Typical module use: {@code if (ViaCompat.targetVersion().olderThanOrEqualTo(TargetVersion.V1_8)) ...}.
 */
public final class TargetVersion implements Comparable<TargetVersion> {

    /** Mirrors ViaVersion's {@code VersionType} (same names, same order). */
    public enum Era {
        CLASSIC,
        ALPHA_INITIAL,
        ALPHA_LATER,
        BETA_INITIAL,
        BETA_LATER,
        /** Pre-netty releases (1.0.0 to 1.6.4); ViaLegacy. */
        RELEASE_INITIAL,
        /** Netty releases (1.7.2 to the latest). */
        RELEASE,
        /** April Fools versions, auto-detect and anything else ViaVersion marks special. */
        SPECIAL;

        static Era fromName(@Nullable String name) {
            if (name != null) {
                for (Era era : values()) {
                    if (era.name().equals(name)) {
                        return era;
                    }
                }
            }
            return SPECIAL;
        }
    }

    // Protocol ids and names as ViaVersion registers them (ProtocolVersion.vX_Y). Only RELEASE-era constants are needed
    // by modules; legacy versions come from ViaCompat.availableVersions().
    public static final TargetVersion V1_7_2 = release(4, "1.7.2-1.7.5");
    public static final TargetVersion V1_7_6 = release(5, "1.7.6-1.7.10");
    public static final TargetVersion V1_8 = release(47, "1.8.x");
    public static final TargetVersion V1_9 = release(107, "1.9");
    public static final TargetVersion V1_9_3 = release(110, "1.9.3-1.9.4");
    public static final TargetVersion V1_10 = release(210, "1.10.x");
    public static final TargetVersion V1_11 = release(315, "1.11");
    public static final TargetVersion V1_11_1 = release(316, "1.11.1-1.11.2");
    public static final TargetVersion V1_12 = release(335, "1.12");
    public static final TargetVersion V1_12_2 = release(340, "1.12.2");
    public static final TargetVersion V1_13 = release(393, "1.13");
    public static final TargetVersion V1_13_2 = release(404, "1.13.2");
    public static final TargetVersion V1_14 = release(477, "1.14");
    public static final TargetVersion V1_14_4 = release(498, "1.14.4");
    public static final TargetVersion V1_15_2 = release(578, "1.15.2");
    public static final TargetVersion V1_16 = release(735, "1.16");
    public static final TargetVersion V1_16_1 = release(736, "1.16.1");
    public static final TargetVersion V1_16_4 = release(754, "1.16.4-1.16.5");
    public static final TargetVersion V1_17 = release(755, "1.17");
    public static final TargetVersion V1_19_3 = release(761, "1.19.3");
    public static final TargetVersion V1_20_5 = release(766, "1.20.5-1.20.6");
    public static final TargetVersion V1_21 = release(767, "1.21-1.21.1");
    public static final TargetVersion V1_21_2 = release(768, "1.21.2-1.21.3");
    public static final TargetVersion V1_21_4 = release(769, "1.21.4");
    public static final TargetVersion V1_21_5 = release(770, "1.21.5");
    public static final TargetVersion V1_21_7 = release(772, "1.21.7-1.21.8");
    public static final TargetVersion V1_21_9 = release(773, "1.21.9-1.21.10");
    public static final TargetVersion V26_1 = release(775, "26.1-26.1.2");
    public static final TargetVersion V26_2 = release(776, "26.2");
    public static final TargetVersion V26_3 = release(777, "26.3");
    public static final TargetVersion V26_4 = release(778, "26.4");
    /** The game's own version: what everything reports without ViaFabricPlus, and in singleplayer. */
    @SuppressWarnings("deprecation")
    public static final TargetVersion NATIVE = release(SharedConstants.RELEASE_NETWORK_PROTOCOL_VERSION, "26.4.1");
    public static final TargetVersion V26_4_1 = NATIVE;

    private static final int RANK_ERA_SHIFT = 40;
    private static final int RANK_PROTOCOL_SHIFT = 8;

    private final int protocol;
    private final String name;
    private final Era era;
    private final long rank;
    private final boolean autoDetect;

    private TargetVersion(int protocol, String name, Era era, long rank, boolean autoDetect) {
        this.protocol = protocol;
        this.name = Objects.requireNonNull(name, "name");
        this.era = era;
        this.rank = rank;
        this.autoDetect = autoDetect;
    }

    /** A netty-era release version (ViaVersion {@code VersionType.RELEASE}). */
    public static TargetVersion release(int protocol, String name) {
        return new TargetVersion(protocol, name, Era.RELEASE, baseRank(Era.RELEASE, protocol), false);
    }

    /** Any non-special version; the adapter uses it for ViaLegacy versions. */
    static TargetVersion of(Era era, int protocol, String name) {
        return new TargetVersion(protocol, name, era, baseRank(era, protocol), false);
    }

    /** A special version placed right after {@code after} ({@code step} 1..255 keeps several apart). */
    static TargetVersion special(int protocol, String name, @Nullable TargetVersion after, int step) {
        long base = after == null ? 0L : after.rank;
        return new TargetVersion(protocol, name, Era.SPECIAL, base + Math.max(1, Math.min(step, 255)), false);
    }

    /** ViaFabricPlus' auto-detect entry: listed after native, compares like native. */
    static TargetVersion autoDetect(int protocol, String name) {
        return new TargetVersion(protocol, name, Era.SPECIAL, NATIVE.rank + 1, true);
    }

    static long baseRank(Era era, int protocol) {
        // Snapshot ids (bit 30 set) still fit: protocol < 2^31, shifted by 8 < 2^39 < 2^40.
        return ((long) era.ordinal() << RANK_ERA_SHIFT) | ((long) (protocol & 0x7FFFFFFF) << RANK_PROTOCOL_SHIFT);
    }

    long rank() {
        return this.rank;
    }

    /** Network protocol id (ViaVersion {@code getVersion()}); ids restart per {@link #era()}. */
    public int protocol() {
        return this.protocol;
    }

    /** Display name as ViaVersion spells it ("1.8.x", "1.16.4-1.16.5", "b1.7-b1.7.3"). */
    public String name() {
        return this.name;
    }

    public Era era() {
        return this.era;
    }

    /** True for the game's own version (no translation). */
    public boolean isNative() {
        return this.equals(NATIVE);
    }

    /** ViaFabricPlus' "auto detect" choice: resolved on connect, never the version of a live connection. */
    public boolean isAutoDetect() {
        return this.autoDetect;
    }

    /** The rank used by the comparison helpers: auto-detect counts as native there. */
    private long effectiveRank() {
        return this.autoDetect ? NATIVE.rank : this.rank;
    }

    public boolean olderThan(TargetVersion other) {
        return this.effectiveRank() < other.effectiveRank();
    }

    public boolean olderThanOrEqualTo(TargetVersion other) {
        return this.effectiveRank() <= other.effectiveRank();
    }

    public boolean newerThan(TargetVersion other) {
        return this.effectiveRank() > other.effectiveRank();
    }

    public boolean newerThanOrEqualTo(TargetVersion other) {
        return this.effectiveRank() >= other.effectiveRank();
    }

    /** Same version (era and protocol id); auto-detect equals native here. */
    public boolean equalTo(TargetVersion other) {
        return this.effectiveRank() == other.effectiveRank();
    }

    /** {@code min <= this <= max}. */
    public boolean betweenInclusive(TargetVersion min, TargetVersion max) {
        return this.newerThanOrEqualTo(min) && this.olderThanOrEqualTo(max);
    }

    /** Menu order (oldest first; auto-detect after native). */
    @Override
    public int compareTo(TargetVersion other) {
        return Long.compare(this.rank, other.rank);
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }
        if (!(object instanceof TargetVersion other)) {
            return false;
        }
        return this.protocol == other.protocol && this.era == other.era && this.autoDetect == other.autoDetect
                && (this.era != Era.SPECIAL || this.name.equals(other.name));
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.protocol, this.era, this.autoDetect);
    }

    @Override
    public String toString() {
        return this.name;
    }
}
