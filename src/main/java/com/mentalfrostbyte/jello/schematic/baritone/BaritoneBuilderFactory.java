package com.mentalfrostbyte.jello.schematic.baritone;

import com.mentalfrostbyte.jello.schematic.build.BuilderBackend;

/**
 * The only door into this package (every {@code baritone.*} import of lane SCHEM is here). {@code SchematicBuilder}
 * calls it by name after {@code BaritoneProbe.check()} passed, as W1's {@code BaritoneFactory}.
 */
public final class BaritoneBuilderFactory {
    private BaritoneBuilderFactory() {
    }

    public static BuilderBackend create(String version) {
        return new BaritoneSchematicBuilder(version);
    }
}
