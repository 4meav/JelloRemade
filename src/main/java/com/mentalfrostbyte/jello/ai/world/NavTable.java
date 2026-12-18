package com.mentalfrostbyte.jello.ai.world;

/**
 * Gives each distinct {@link Nav} entry an 8-bit id (plan 3.1). Ids 0, 1 and 2 are always {@link Nav#UNKNOWN},
 * {@link Nav#AIR} and {@link Nav#HIDDEN}. Interning is synchronized; {@link #entry(int)} is a plain array read that is
 * safe because an id only reaches another thread inside a section published after the id was assigned.
 * <p>When all 256 ids are taken, a new entry gets the id of a stand-in with the same shape and danger, so planning
 * stays safe (a rare odd block may cost a little wrong).
 */
public final class NavTable {
    public static final int ID_UNKNOWN = 0;
    public static final int ID_AIR = 1;
    public static final int ID_HIDDEN = 2;

    private final int[] entries = new int[256];
    private int size;
    private boolean full;

    public NavTable() {
        this.entries[ID_UNKNOWN] = Nav.UNKNOWN;
        this.entries[ID_AIR] = Nav.AIR;
        this.entries[ID_HIDDEN] = Nav.HIDDEN;
        this.size = 3;
    }

    /** The entry for an id. */
    public int entry(int id) {
        return this.entries[id & 0xFF];
    }

    public synchronized int size() {
        return this.size;
    }

    /** True once a stand-in had to be used. */
    public synchronized boolean full() {
        return this.full;
    }

    /** The id of {@code entry}, adding it when new. */
    public synchronized int intern(int entry) {
        for (int i = 0; i < this.size; i++) {
            if (this.entries[i] == entry) {
                return i;
            }
        }
        if (this.size < 256) {
            this.entries[this.size] = entry;
            return this.size++;
        }
        this.full = true;
        return this.standIn(entry);
    }

    private int standIn(int entry) {
        int shape = Nav.shape(entry);
        int danger = entry & (Nav.F_LAVA | Nav.F_FIRE | Nav.F_AVOID | Nav.F_WATER | Nav.F_NEVER_BREAK);
        int best = -1;
        for (int i = 1; i < this.size; i++) {
            int e = this.entries[i];
            if (Nav.shape(e) == shape && (e & (Nav.F_LAVA | Nav.F_FIRE | Nav.F_AVOID | Nav.F_WATER | Nav.F_NEVER_BREAK)) == danger) {
                if (best < 0 || Math.abs(Nav.hardness(e) - Nav.hardness(entry)) < Math.abs(Nav.hardness(this.entries[best]) - Nav.hardness(entry))) {
                    best = i;
                }
            }
        }
        // Nothing alike: the safe answer is "blocked, unbreakable".
        return best >= 0 ? best : this.internUnchecked(Nav.SHAPE_PARTIAL | Nav.F_NEVER_BREAK | Nav.UNBREAKABLE << 16);
    }

    private int internUnchecked(int entry) {
        for (int i = 0; i < this.size; i++) {
            if (this.entries[i] == entry) {
                return i;
            }
        }
        return ID_UNKNOWN;
    }
}
