package com.mentalfrostbyte.jello.ai.world;

/**
 * 16³ nav ids (plan 3.1): a byte per block, or one id when the whole section is the same (all air, all stone).
 * Immutable once built. Index = {@code y << 8 | z << 4 | x} with local coordinates 0..15.
 */
public final class NavSection {
    public static final NavSection AIR = new NavSection(NavTable.ID_AIR);
    public static final NavSection UNKNOWN = new NavSection(NavTable.ID_UNKNOWN);

    private final byte[] ids;
    private final byte uniform;

    private NavSection(int uniformId) {
        this.ids = null;
        this.uniform = (byte) uniformId;
    }

    private NavSection(byte[] ids) {
        this.ids = ids;
        this.uniform = 0;
    }

    public static NavSection uniform(int id) {
        return id == NavTable.ID_AIR ? AIR : id == NavTable.ID_UNKNOWN ? UNKNOWN : new NavSection(id);
    }

    /** Takes ownership of {@code ids} (4096 entries); collapses to a uniform section when all are equal. */
    public static NavSection of(byte[] ids) {
        if (ids.length != 4096) {
            throw new IllegalArgumentException("4096 ids expected");
        }
        byte first = ids[0];
        for (int i = 1; i < 4096; i++) {
            if (ids[i] != first) {
                return new NavSection(ids);
            }
        }
        return uniform(first & 0xFF);
    }

    public static int index(int lx, int ly, int lz) {
        return ly << 8 | lz << 4 | lx;
    }

    public int get(int lx, int ly, int lz) {
        return this.ids == null ? this.uniform & 0xFF : this.ids[index(lx, ly, lz)] & 0xFF;
    }

    public boolean isUniform() {
        return this.ids == null;
    }

    /** Bytes held (for the memory figure on the engine card). */
    public int bytes() {
        return this.ids == null ? 16 : 4096 + 16;
    }

    /** A copy with one block changed (block update packets between full re-copies). */
    public NavSection with(int lx, int ly, int lz, int id) {
        return this.with(1, new int[]{index(lx, ly, lz)}, new int[]{id});
    }

    /** A copy with {@code n} blocks changed at once: {@code ids[i]} at {@code indexes[i]} ({@link #index}). */
    public NavSection with(int n, int[] indexes, int[] ids) {
        byte[] copy = new byte[4096];
        if (this.ids == null) {
            java.util.Arrays.fill(copy, this.uniform);
        } else {
            System.arraycopy(this.ids, 0, copy, 0, 4096);
        }
        for (int i = 0; i < n; i++) {
            copy[indexes[i]] = (byte) ids[i];
        }
        return of(copy);
    }
}
