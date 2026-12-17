package com.mentalfrostbyte.jello.compat.via;

/** Versions ViaFabricPlus would report, for tests outside this package (the factories are package-private). */
public final class TestVersions {
    private TestVersions() {
    }

    public static TargetVersion autoDetect() {
        return TargetVersion.autoDetect(-2, "auto-detect");
    }

    public static TargetVersion beta173() {
        return TargetVersion.of(TargetVersion.Era.BETA_LATER, 14, "b1.7-b1.7.3");
    }
}
