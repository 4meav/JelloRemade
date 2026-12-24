package com.mentalfrostbyte.jello.ai.world;

/**
 * How Jello AI sees one block: a packed {@code int} "nav entry" (plan 3.1). Every block state maps to one entry; the
 * {@link NavTable} gives each distinct entry an 8-bit id so a 16³ section fits in 4 KB. No Minecraft types here: the
 * planner and its tests only ever see entries.
 *
 * <pre>
 * bits  0-3   shape (SHAPE_*)
 * bits  4-15  flags (F_*)
 * bits 16-20  hardness bucket (index into HARDNESS; 31 = unbreakable)
 * bits 21-23  tool class (TOOL_*)
 * bit  24     needs the right tool to drop and to break at full speed
 * bits 25-26  tool tier needed (0 any, 1 stone, 2 iron, 3 diamond)
 * bit  27     water poured on it runs into it (leaves, grates, chests), not on top
 * </pre>
 */
public final class Nav {
    private Nav() {
    }

    // ---- shapes ----
    /** Not loaded, below the world, or not known: never planned through, stood on or broken. */
    public static final int SHAPE_UNKNOWN = 0;
    /** No collision: air, plants, torches, rails, carpets, thin snow, liquids. */
    public static final int SHAPE_OPEN = 1;
    /** Something to stand on that blocks the body: full blocks, slabs, stairs, chests (LOW_STEP marks the low ones). */
    public static final int SHAPE_FULL = 2;
    /** Taller than a block (fences, walls, closed gates): blocks, cannot be stood on or jumped over. */
    public static final int SHAPE_TALL = 3;
    /** Blocks the body but is no floor (lanterns, chains, panes, iron doors, odd shapes). */
    public static final int SHAPE_PARTIAL = 4;
    /** A door or gate a hand can open (OPENABLE). Open ones are OPEN. */
    public static final int SHAPE_DOOR = 5;
    /** Ladders and vines: climbable, no floor. */
    public static final int SHAPE_LADDER = 6;
    /** Scaffolding: climbable and a floor. */
    public static final int SHAPE_SCAFFOLD = 7;

    // ---- flags ----
    public static final int F_WATER = 1 << 4;
    public static final int F_LAVA = 1 << 5;
    public static final int F_FIRE = 1 << 6;
    /** Hurts or traps on touch: cactus, berry bush, magma (as a floor), powder snow, wither rose, campfire. */
    public static final int F_AVOID = 1 << 7;
    /** Falls when unsupported: sand, gravel, concrete powder, anvils. */
    public static final int F_FALLS = 1 << 8;
    /** Never broken: containers and other block entities, beds, spawners, signs, portals, bedrock. */
    public static final int F_NEVER_BREAK = 1 << 9;
    /** Opened by hand (doors and gates). */
    public static final int F_OPENABLE = 1 << 10;
    /** Slows: soul sand, honey, cobweb. */
    public static final int F_SLOW = 1 << 11;
    /** A full liquid source block. */
    public static final int F_SOURCE = 1 << 12;
    /** A low floor (slab, stairs, bed): walking up onto it needs no jump. */
    public static final int F_LOW_STEP = 1 << 13;
    /** Placing a block here replaces it (grass, snow layer, liquids). */
    public static final int F_REPLACEABLE = 1 << 14;
    /** Climbable while inside (ladders, vines, scaffolding). */
    public static final int F_CLIMB = 1 << 15;

    // ---- tools ----
    public static final int TOOL_NONE = 0;
    public static final int TOOL_PICKAXE = 1;
    public static final int TOOL_AXE = 2;
    public static final int TOOL_SHOVEL = 3;
    public static final int TOOL_HOE = 4;
    public static final int TOOL_SWORD = 5;
    public static final int TOOL_SHEARS = 6;
    public static final int TOOL_COUNT = 7;

    /** Hardness per bucket; the last bucket means unbreakable. */
    public static final float[] HARDNESS = {
            0f, 0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f,
            3.5f, 4.0f, 4.5f, 5.0f, 6.0f, 8.0f, 10f, 15f, 22.5f, 25f, 30f, 40f, 50f, 55f, 100f, Float.POSITIVE_INFINITY
    };
    public static final int UNBREAKABLE = 31;

    // ---- well-known entries ----
    public static final int UNKNOWN = SHAPE_UNKNOWN | UNBREAKABLE << 16;
    public static final int AIR = SHAPE_OPEN | F_REPLACEABLE;
    /** What Jello Legit plans with where the player has seen nothing: plain stone. */
    public static final int HIDDEN = entry(SHAPE_FULL, 0, 1.5f, TOOL_PICKAXE, true, 0);

    public static int entry(int shape, int flags, float hardness, int tool, boolean needsTool, int tier) {
        return shape & 0xF | flags & 0xFFF0 | bucket(hardness) << 16 | (tool & 7) << 21 | (needsTool ? 1 << 24 : 0)
                | (tier & 3) << 25;
    }

    private static final int SOAKS = 1 << 27;

    /** {@code e} for a block that takes poured water into itself. */
    public static int soaking(int e) {
        return e | SOAKS;
    }

    /** Water poured onto this floor stays on top of it, a block deep: something to land a long fall in. */
    public static boolean holdsWater(int e) {
        return shape(e) == SHAPE_FULL && (e & SOAKS) == 0 && !has(e, F_LOW_STEP) && !has(e, F_AVOID) && !has(e, F_LAVA);
    }

    /** The bucket for a hardness; negative means unbreakable. */
    public static int bucket(float hardness) {
        if (hardness < 0 || Float.isInfinite(hardness) || Float.isNaN(hardness)) {
            return UNBREAKABLE;
        }
        int best = 0;
        for (int i = 0; i < UNBREAKABLE; i++) {
            if (Math.abs(HARDNESS[i] - hardness) < Math.abs(HARDNESS[best] - hardness)) {
                best = i;
            }
        }
        return best;
    }

    public static int shape(int e) {
        return e & 0xF;
    }

    public static boolean has(int e, int flag) {
        return (e & flag) != 0;
    }

    public static float hardness(int e) {
        return HARDNESS[e >>> 16 & 31];
    }

    public static int tool(int e) {
        return e >>> 21 & 7;
    }

    public static boolean needsTool(int e) {
        return (e & 1 << 24) != 0;
    }

    public static int tier(int e) {
        return e >>> 25 & 3;
    }

    public static boolean unknown(int e) {
        return shape(e) == SHAPE_UNKNOWN;
    }

    public static boolean liquid(int e) {
        return (e & (F_WATER | F_LAVA)) != 0;
    }

    /** Hurts the player: lava, fire or something to avoid touching. */
    public static boolean dangerous(int e) {
        return (e & (F_LAVA | F_FIRE | F_AVOID)) != 0;
    }

    /** The body can be in this block (walking through), given doors may be opened when {@code doors}. */
    public static boolean passable(int e, boolean doors) {
        if (dangerous(e)) {
            return false;
        }
        return switch (shape(e)) {
            case SHAPE_OPEN, SHAPE_LADDER, SHAPE_SCAFFOLD -> true;
            case SHAPE_DOOR -> doors;
            default -> false;
        };
    }

    /** Something to stand on top of. */
    public static boolean floor(int e) {
        int shape = shape(e);
        return (shape == SHAPE_FULL || shape == SHAPE_SCAFFOLD) && !has(e, F_AVOID) && !has(e, F_LAVA);
    }

    /** Can be broken at all (by Jello AI's rules). */
    public static boolean breakable(int e) {
        int shape = shape(e);
        return shape != SHAPE_UNKNOWN && !liquid(e) && !has(e, F_NEVER_BREAK) && (e >>> 16 & 31) != UNBREAKABLE
                && !(shape == SHAPE_OPEN && !has(e, F_SLOW));
    }

    /** A solid face a block can be placed against. */
    public static boolean placeAgainst(int e) {
        return shape(e) == SHAPE_FULL && !has(e, F_LOW_STEP) || shape(e) == SHAPE_SCAFFOLD;
    }

    /** A block can be placed into this space. */
    public static boolean replaceable(int e) {
        return shape(e) == SHAPE_OPEN && (has(e, F_REPLACEABLE) || e == AIR) && !has(e, F_LAVA);
    }
}
