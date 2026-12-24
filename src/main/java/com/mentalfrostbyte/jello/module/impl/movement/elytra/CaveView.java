package com.mentalfrostbyte.jello.module.impl.movement.elytra;

/** The blocks {@link CavePilot} flies between: the loaded Nether in the game ({@link CaveWorld}), made-up caves in tests. */
public interface CaveView {
    /** Air the player can fly through. */
    int OPEN = 0;
    /** Safe to stand on. */
    int FLOOR = 1;
    /** In the way, and no place to land. */
    int ROCK = 2;
    /** Lava, fire, magma. */
    int HAZARD = 3;
    /** Not loaded. */
    int UNKNOWN = 4;

    int cell(int x, int y, int z);
}
