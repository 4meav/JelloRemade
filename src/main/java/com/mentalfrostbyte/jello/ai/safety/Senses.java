package com.mentalfrostbyte.jello.ai.safety;

/**
 * What the safety monitor looks at this tick (plan 3.6), gathered cheaply by {@link McSenses}.
 *
 * @param dead             the player died
 * @param dimensionChanged the player is in another dimension than the job started in (or the world changed)
 * @param health           health points (2 a heart)
 * @param food             food level, 0 to 20
 * @param hurt             took damage this tick
 * @param fallDamage       that damage was from a fall
 * @param unplannedFall    falling further than the path drops
 * @param hostile          distance to the nearest hostile mob, {@link #NONE} when none is near
 * @param creeper          distance to the nearest creeper about to blow up, {@link #NONE} when none
 * @param input            the player holds a movement, jump or sneak key to move (not typing, not flying Freecam)
 * @param toolLeft         uses left on the tool in hand, {@link Integer#MAX_VALUE} when it does not wear
 * @param spareTool        another tool of the same kind above the floor is carried (where the job may take it from)
 * @param inventoryFull    no free slot
 * @param autoEat          the AutoEat module is on (eating is left to it)
 * @param hasFood          safe food is carried (where the job may take it from)
 * @param drowning         the head is under water and a third of the air or less is left
 * @param mobDamage        that damage was a mob's doing (a hit, its arrow, its poison)
 * @param farmBush         that damage was a prick from a sweet berry bush while farming
 */
public record Senses(boolean dead, boolean dimensionChanged, float health, int food, boolean hurt, boolean fallDamage,
                     boolean unplannedFall, double hostile, double creeper, boolean input, int toolLeft,
                     boolean spareTool, boolean inventoryFull, boolean autoEat, boolean hasFood, boolean drowning,
                     boolean mobDamage, boolean farmBush) {
    public static final double NONE = Double.POSITIVE_INFINITY;

    /** A healthy, idle player with nothing near (tests start from this). */
    public static final Senses CALM = new Senses(false, false, 20, 20, false, false, false, NONE, NONE, false,
            Integer.MAX_VALUE, false, false, false, true, false, false, false);
}
