package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.ai.world.NavSection;
import com.mentalfrostbyte.jello.ai.world.NavTable;
import com.mentalfrostbyte.jello.ai.world.NavWorld;

import java.util.HashMap;
import java.util.Map;

/**
 * An ASCII world for planner tests (plan 3.8). Inside the bounds everything starts as air; outside is unknown.
 * <pre>
 * .  air          #  stone        d  dirt         w  water         L  lava
 * H  ladder       D  wooden door  F  fence        s  bottom slab   g  gravel
 * B  bedrock      C  chest        c  cactus       m  magma         o  diamond ore
 * S  scaffolding  W  cobweb       G  glass pane
 * </pre>
 */
public final class TestWorld implements NavWorld {
    static final Map<Character, Integer> PALETTE = new HashMap<>();

    static {
        PALETTE.put('.', Nav.AIR);
        PALETTE.put('#', Nav.entry(Nav.SHAPE_FULL, 0, 1.5f, Nav.TOOL_PICKAXE, true, 0));
        PALETTE.put('d', Nav.entry(Nav.SHAPE_FULL, 0, 0.5f, Nav.TOOL_SHOVEL, false, 0));
        PALETTE.put('w', Nav.entry(Nav.SHAPE_OPEN, Nav.F_WATER | Nav.F_SOURCE | Nav.F_REPLACEABLE, -1, 0, false, 0));
        PALETTE.put('L', Nav.entry(Nav.SHAPE_OPEN, Nav.F_LAVA | Nav.F_SOURCE | Nav.F_REPLACEABLE, -1, 0, false, 0));
        PALETTE.put('H', Nav.entry(Nav.SHAPE_LADDER, Nav.F_CLIMB, 0.4f, Nav.TOOL_AXE, false, 0));
        PALETTE.put('D', Nav.entry(Nav.SHAPE_DOOR, Nav.F_OPENABLE, 3.0f, Nav.TOOL_AXE, false, 0));
        PALETTE.put('F', Nav.entry(Nav.SHAPE_TALL, 0, 2.0f, Nav.TOOL_AXE, false, 0));
        PALETTE.put('s', Nav.entry(Nav.SHAPE_FULL, Nav.F_LOW_STEP, 2.0f, Nav.TOOL_PICKAXE, true, 0));
        PALETTE.put('g', Nav.entry(Nav.SHAPE_FULL, Nav.F_FALLS, 0.6f, Nav.TOOL_SHOVEL, false, 0));
        PALETTE.put('B', Nav.entry(Nav.SHAPE_FULL, Nav.F_NEVER_BREAK, -1, 0, false, 0));
        PALETTE.put('C', Nav.entry(Nav.SHAPE_FULL, Nav.F_NEVER_BREAK, 2.5f, Nav.TOOL_AXE, false, 0));
        PALETTE.put('c', Nav.entry(Nav.SHAPE_PARTIAL, Nav.F_AVOID, 0.4f, 0, false, 0));
        PALETTE.put('m', Nav.entry(Nav.SHAPE_FULL, Nav.F_AVOID, 0.5f, Nav.TOOL_PICKAXE, true, 0));
        PALETTE.put('o', Nav.entry(Nav.SHAPE_FULL, 0, 3.0f, Nav.TOOL_PICKAXE, true, 2));
        PALETTE.put('S', Nav.entry(Nav.SHAPE_SCAFFOLD, Nav.F_CLIMB, 0f, 0, false, 0));
        PALETTE.put('W', Nav.entry(Nav.SHAPE_OPEN, Nav.F_SLOW, 4.0f, Nav.TOOL_SWORD, false, 0));
        PALETTE.put('G', Nav.entry(Nav.SHAPE_PARTIAL, 0, 0.3f, 0, false, 0));
    }

    private final NavTable table = new NavTable();
    private final int minX;
    private final int minZ;
    private final int maxX;
    private final int maxZ;
    private final int minY;
    private final int maxY;
    private final Map<Long, byte[]> raw = new HashMap<>();
    private final Map<Long, NavSection> built = new HashMap<>();

    /** Bounds inclusive in X/Z; Y from minY (inclusive) to maxY (exclusive). */
    public TestWorld(int minX, int minZ, int maxX, int maxZ, int minY, int maxY) {
        this.minX = minX;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxZ = maxZ;
        this.minY = minY;
        this.maxY = maxY;
    }

    /** -32..32 in X/Z, Y -16..48. */
    public TestWorld() {
        this(-32, -32, 32, 32, -16, 48);
    }

    int id(char c) {
        Integer e = PALETTE.get(c);
        if (e == null) {
            throw new IllegalArgumentException("Unknown block '" + c + "'");
        }
        return this.table.intern(e);
    }

    public TestWorld set(int x, int y, int z, char c) {
        if (!this.inside(x, y, z)) {
            throw new IllegalArgumentException("Outside the test world: " + x + " " + y + " " + z);
        }
        long key = NavWorld.sectionKey(x >> 4, y >> 4, z >> 4);
        byte[] ids = this.raw.computeIfAbsent(key, k -> {
            byte[] fresh = new byte[4096];
            java.util.Arrays.fill(fresh, (byte) NavTable.ID_AIR);
            return fresh;
        });
        ids[NavSection.index(x & 15, y & 15, z & 15)] = (byte) this.id(c);
        this.built.remove(key);
        return this;
    }

    public TestWorld fill(int x1, int y1, int z1, int x2, int y2, int z2, char c) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                    this.set(x, y, z, c);
                }
            }
        }
        return this;
    }

    /** One horizontal layer: row i is z = z0 + i, character j is x = x0 + j. Spaces are skipped. */
    public TestWorld layer(int y, int x0, int z0, String... rows) {
        for (int i = 0; i < rows.length; i++) {
            String row = rows[i];
            for (int j = 0; j < row.length(); j++) {
                char c = row.charAt(j);
                if (c != ' ') {
                    this.set(x0 + j, y, z0 + i, c);
                }
            }
        }
        return this;
    }

    /** A stone floor at {@code y} over the whole world. */
    public TestWorld floor(int y) {
        return this.fill(this.minX, y, this.minZ, this.maxX, y, this.maxZ, '#');
    }

    private boolean inside(int x, int y, int z) {
        return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ && y >= this.minY && y < this.maxY;
    }

    @Override
    public NavTable table() {
        return this.table;
    }

    @Override
    public NavSection section(int sx, int sy, int sz) {
        // A section partly outside the bounds: cells outside are unknown.
        long key = NavWorld.sectionKey(sx, sy, sz);
        NavSection cached = this.built.get(key);
        if (cached != null) {
            return cached;
        }
        int bx = sx << 4;
        int by = sy << 4;
        int bz = sz << 4;
        if (bx + 15 < this.minX || bx > this.maxX || bz + 15 < this.minZ || bz > this.maxZ || by + 15 < this.minY || by >= this.maxY) {
            return null;
        }
        byte[] source = this.raw.get(key);
        byte[] ids = new byte[4096];
        for (int ly = 0; ly < 16; ly++) {
            for (int lz = 0; lz < 16; lz++) {
                for (int lx = 0; lx < 16; lx++) {
                    int i = NavSection.index(lx, ly, lz);
                    boolean in = this.inside(bx + lx, by + ly, bz + lz);
                    ids[i] = !in ? (byte) NavTable.ID_UNKNOWN : source != null ? source[i] : (byte) NavTable.ID_AIR;
                }
            }
        }
        NavSection section = NavSection.of(ids);
        this.built.put(key, section);
        return section;
    }

    @Override
    public int minY() {
        return this.minY;
    }

    @Override
    public int maxY() {
        return this.maxY;
    }

    @Override
    public boolean columnLoaded(int x, int z) {
        return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ;
    }
}
