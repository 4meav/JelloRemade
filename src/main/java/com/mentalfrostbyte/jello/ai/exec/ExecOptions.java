package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.api.AiSettings;

/**
 * How the runner moves for one job (plan 3.5, 4.2).
 *
 * @param legit     Jello Legit: plans and checks with seen blocks only, tools and blocks from the hotbar only
 * @param turning   how fast it turns (Jello Legit: always human)
 * @param sprint    sprint on straight walks
 * @param doors     open doors and gates
 * @param toolFloor never use a tool with this many uses left or fewer (0 when "Never break a tool" is off)
 * @param fortune   prefer a Fortune tool for blocks that drop with it (mining targets)
 * @param lava      what to do about lava next to a block about to be broken
 * @param sealWater fill water next to a block about to be broken (dig jobs), so tunnels don't flood
 */
public record ExecOptions(boolean legit, Turner.Mode turning, boolean sprint, boolean doors, int toolFloor,
                          boolean fortune, AiSettings.LavaAction lava, boolean sealWater) {

    /** From the saved settings for this mode. */
    public static ExecOptions of(AiSettings settings, boolean legit, boolean fortune, boolean sealWater) {
        Turner.Mode turning = settings.effectiveTurning(legit) == AiSettings.Turning.QUICK ? Turner.Mode.QUICK : Turner.Mode.HUMAN;
        return new ExecOptions(legit, turning, settings.sprint(), settings.doors(),
                settings.neverBreakTool() ? settings.toolFloor() : 0, fortune, settings.lava(), sealWater);
    }
}
