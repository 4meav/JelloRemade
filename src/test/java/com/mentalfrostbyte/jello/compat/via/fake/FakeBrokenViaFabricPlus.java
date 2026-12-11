package com.mentalfrostbyte.jello.compat.via.fake;

/** A ViaFabricPlus whose entry point was renamed: neither {@code api()} nor {@code getImpl()}. */
public final class FakeBrokenViaFabricPlus {
    public static int lookups;

    private FakeBrokenViaFabricPlus() {
    }

    public static Object instance() {
        lookups++;
        return new Object();
    }
}
