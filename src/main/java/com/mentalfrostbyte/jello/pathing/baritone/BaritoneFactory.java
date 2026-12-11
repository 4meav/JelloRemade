package com.mentalfrostbyte.jello.pathing.baritone;

import com.mentalfrostbyte.jello.pathing.impl.PathingBackend;
import com.mentalfrostbyte.jello.pathing.impl.PathingConfig;

/**
 * The only door into this package. {@code SigmaPathingService} calls it reflectively by name after
 * {@code BaritoneProbe.check()} passed, so no always-loaded class links against {@code baritone.*}.
 */
public final class BaritoneFactory {
    private BaritoneFactory() {
    }

    public static PathingBackend create(String version, PathingConfig config) {
        return new BaritonePathing(version, config);
    }
}
