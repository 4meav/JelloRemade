package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.ai.world.NavSection;
import com.mentalfrostbyte.jello.ai.world.NavTable;
import com.mentalfrostbyte.jello.ai.world.NavWorld;
import com.mentalfrostbyte.jello.ai.world.SeenMap;
import com.mentalfrostbyte.jello.ai.world.SeenView;

/**
 * The planner's reader: nav entries by block with a small direct-mapped cache of sections (and of Jello Legit's seen
 * bits), so the hot path neither boxes keys nor touches a map. One per planning run, one thread. Sections read once
 * stay as read for the run, which is the snapshot the plan is made on.
 */
public final class NavReader {
    private static final int SLOTS = 128;

    private final NavWorld world;
    private final NavTable table;
    private final SeenMap seen;
    private final int minY;
    private final int maxY;
    private final long[] keys = new long[SLOTS];
    private final NavSection[] sections = new NavSection[SLOTS];
    private final long[][] seenWords = new long[SLOTS][];
    private final short[][] skies = new short[SLOTS][];

    public NavReader(NavWorld world) {
        if (world instanceof SeenView view) {
            this.world = view.world();
            this.seen = view.seen();
        } else {
            this.world = world;
            this.seen = null;
        }
        this.table = world.table();
        this.minY = world.minY();
        this.maxY = world.maxY();
        java.util.Arrays.fill(this.keys, Long.MIN_VALUE);
    }

    public int entry(int x, int y, int z) {
        if (y < this.minY) {
            return Nav.UNKNOWN;
        }
        if (y >= this.maxY) {
            return this.world.columnLoaded(x, z) ? Nav.AIR : Nav.UNKNOWN;
        }
        int sx = x >> 4;
        int sy = y >> 4;
        int sz = z >> 4;
        long key = NavWorld.sectionKey(sx, sy, sz);
        int slot = (int) (key ^ key >>> 21 ^ key >>> 42) * 0x9E3779B9 >>> 25;
        if (this.keys[slot] != key) {
            this.keys[slot] = key;
            this.sections[slot] = this.world.section(sx, sy, sz);
            if (this.seen != null) {
                this.seenWords[slot] = this.seen.words(key);
                this.skies[slot] = this.seen.sky(sx, sz);
            }
        }
        NavSection section = this.sections[slot];
        if (section == null) {
            return Nav.UNKNOWN;
        }
        int id = section.get(x & 15, y & 15, z & 15);
        if (this.seen != null && id != NavTable.ID_UNKNOWN) {
            long[] words = this.seenWords[slot];
            int i = NavSection.index(x & 15, y & 15, z & 15);
            if (words == null || (words[i >> 6] & 1L << (i & 63)) == 0) {
                short[] sky = this.skies[slot];
                if (sky == null || y < sky[(z & 15) << 4 | x & 15]) {
                    return Nav.HIDDEN;
                }
            }
        }
        return this.table.entry(id);
    }

    public int entry(long pos) {
        return this.entry(Pos.x(pos), Pos.y(pos), Pos.z(pos));
    }
}
