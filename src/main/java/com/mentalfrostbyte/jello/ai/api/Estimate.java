package com.mentalfrostbyte.jello.ai.api;

/**
 * Quick numbers for a setup screen, without a path (board 10: "about 9 min", "≈ 1,700 uses", "Lava seen: none").
 *
 * @param blocks       blocks the job breaks (area: solid blocks in the box), -1 when unknown
 * @param etaTicks     rough time, -1 when unknown
 * @param toolUses     rough tool durability it uses, -1 when unknown
 * @param lavaSeen     lava blocks known inside or next to the job's space
 * @param throwaways   throwaway blocks it may place (seals, bridges)
 * @param exact        false when part of the space is not loaded or not seen (numbers are guesses)
 */
public record Estimate(long blocks, double etaTicks, long toolUses, int lavaSeen, int throwaways, boolean exact) {
    public static final Estimate UNKNOWN = new Estimate(-1, -1, -1, 0, 0, false);
}
