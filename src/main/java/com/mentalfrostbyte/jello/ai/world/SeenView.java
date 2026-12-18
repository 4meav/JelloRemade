package com.mentalfrostbyte.jello.ai.world;

/**
 * Jello Legit's view of the world for planning (plan 4.2): blocks the player has seen are what they are; everything
 * else counts as plain stone ({@link Nav#HIDDEN}), so plans dig through unknown space at stone cost and never lean
 * on a cave or an ore nobody has seen.
 */
public final class SeenView implements NavWorld {
    private final NavWorld world;
    private final SeenMap seen;

    public SeenView(NavWorld world, SeenMap seen) {
        this.world = world;
        this.seen = seen;
    }

    @Override
    public NavTable table() {
        return this.world.table();
    }

    /** Sections are rebuilt per read here, so callers use {@link #id} (the planner's reader does). */
    @Override
    public NavSection section(int sx, int sy, int sz) {
        return this.world.section(sx, sy, sz);
    }

    @Override
    public int minY() {
        return this.world.minY();
    }

    @Override
    public int maxY() {
        return this.world.maxY();
    }

    @Override
    public boolean columnLoaded(int x, int z) {
        return this.world.columnLoaded(x, z);
    }

    @Override
    public int id(int x, int y, int z) {
        int id = this.world.id(x, y, z);
        if (id == NavTable.ID_UNKNOWN || this.seen.seen(x, y, z)) {
            return id;
        }
        return NavTable.ID_HIDDEN;
    }

    public NavWorld world() {
        return this.world;
    }

    public SeenMap seen() {
        return this.seen;
    }
}
