package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.Nav;

/**
 * Ticks to break a block with what the player carries (plan 3.2 "Dig"). Vanilla rules: progress per tick is
 * {@code speed / hardness / 30}, or {@code / 100} when the block needs a better tool to drop; a block breaks when
 * progress reaches 1. Hardness 0 breaks at once.
 *
 * @param speed      mining speed per tool class ({@code Nav.TOOL_*}), Efficiency included; 1 when none carried
 * @param tier       tool tier per class (0 wood/gold, 1 stone, 2 iron, 3 diamond and up); -1 when none
 */
public record BreakTime(float[] speed, int[] tier) {

    /** Bare hands. */
    public static final BreakTime HAND = new BreakTime(filled(1f), filledInt(-1));

    /** Ticks for one block, or {@link Double#POSITIVE_INFINITY} when it cannot be broken. */
    public double ticks(int entry) {
        if (!Nav.breakable(entry)) {
            return Double.POSITIVE_INFINITY;
        }
        float hardness = Nav.hardness(entry);
        if (hardness <= 0) {
            return 1;
        }
        int tool = Nav.tool(entry);
        float s = 1f;
        boolean harvest = !Nav.needsTool(entry);
        if (tool != Nav.TOOL_NONE) {
            float own = this.speed[tool];
            if (own > 1f) {
                s = own;
                if (this.tier[tool] >= Nav.tier(entry)) {
                    harvest = true;
                }
            }
        }
        double perTick = s / hardness / (harvest ? 30.0 : 100.0);
        if (perTick >= 1) {
            return 1;
        }
        return Math.ceil(1 / perTick);
    }

    /** True when a block drops its item with the tools carried (mining targets must). */
    public boolean harvests(int entry) {
        if (!Nav.needsTool(entry)) {
            return true;
        }
        int tool = Nav.tool(entry);
        return tool != Nav.TOOL_NONE && this.speed[tool] > 1f && this.tier[tool] >= Nav.tier(entry);
    }

    public static float[] filled(float v) {
        float[] out = new float[Nav.TOOL_COUNT];
        java.util.Arrays.fill(out, v);
        return out;
    }

    public static int[] filledInt(int v) {
        int[] out = new int[Nav.TOOL_COUNT];
        java.util.Arrays.fill(out, v);
        return out;
    }

    /** One tool class at a speed and tier, hands for the rest (tests, estimates). */
    public static BreakTime with(int tool, float speed, int tier) {
        float[] s = filled(1f);
        int[] t = filledInt(-1);
        s[tool] = speed;
        t[tool] = tier;
        return new BreakTime(s, t);
    }
}
