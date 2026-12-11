package com.mentalfrostbyte.jello.schematic.build;

import com.mentalfrostbyte.jello.schematic.PlacementView;

/**
 * What {@link SchematicBuilder} drives: Baritone's builder process today ({@code schematic.baritone}). Lane-internal,
 * not a contract; it maps onto the proposed {@code PathingService} build API (CR-SCHEM-1). Client thread only.
 */
public interface BuilderBackend {
    /** "Baritone 1.20.0" or similar. */
    String name();

    /**
     * Starts building the view's visible layers, replacing whatever the backend built before.
     *
     * @param clearAir also dig out blocks where the schematic has air
     */
    void build(String name, PlacementView view, boolean clearAir);

    void pause();

    void resume();

    boolean isPaused();

    /** True while the builder process still runs (also while paused). */
    boolean isActive();

    void stop();
}
