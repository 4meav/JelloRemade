package com.mentalfrostbyte.jello.module.impl.movement.elytra;

/**
 * The ground the pilot can see: the client's loaded chunks in the game ({@link WorldTerrain}), made-up terrain in the
 * tests. Nothing here loads or guesses terrain.
 */
public interface TerrainView {
    /** The column's chunk isn't loaded. */
    int UNKNOWN = Integer.MIN_VALUE;
    /** Loaded, but nothing to stand on (the End's void). */
    int VOID = Integer.MIN_VALUE + 1;

    /** What a column offers to land on. */
    enum Surface {
        /** A solid block with a full top. */
        SOLID,
        /** Still water: a landing in it is free. */
        WATER,
        /** Leaves: safe to touch, but a poor place to end a trip; only a last resort. */
        LEAVES,
        /** Lava, fire, magma, cactus, berry bushes, campfires, dripstone, powder snow, or a block you can't stand on. */
        HAZARD,
        /** Not loaded, or the void. */
        NONE
    }

    /**
     * Where feet stand on top of the column: one above the highest block that blocks motion or holds a fluid (trees and
     * builds count). {@link #UNKNOWN} when the chunk isn't loaded, {@link #VOID} when there is no ground.
     */
    int ground(int x, int z);

    /** What the top of the column is. */
    Surface surface(int x, int z);

    /** True when the top of the column is slippery (ice): a touchdown slides far on it, into any water nearby. */
    default boolean slippery(int x, int z) {
        return false;
    }

    static boolean known(int ground) {
        return ground > VOID;
    }
}
