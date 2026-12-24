package com.mentalfrostbyte.jello.ai.plan;

import java.util.function.LongPredicate;

/**
 * What one plan may do (plan 3.2, 3.3; Settings › Movement).
 *
 * @param canBreak   break blocks in the way
 * @param canPlace   place throwaway blocks (bridge, tower)
 * @param throwaways throwaway blocks carried; placing is off at 0
 * @param parkour    sprint-jump gaps of 1 to 3 (never in Jello Legit)
 * @param maxDrop    highest drop without water to land in
 * @param doors      open doors and gates
 * @param swim       swim when there is no dry way
 * @param avoidWater water costs much more ("Keep out of water")
 * @param sprint     sprint on flat ground
 * @param digDown    break straight down (Jello mode setting)
 * @param breakTime  break ticks with the tools carried
 * @param maxNodes   node budget
 * @param budgetMs   time budget
 * @param minPartial a partial path must get at least this many blocks closer
 * @param blocked    feet positions never to use (stuck blacklist, protected boxes); null for none
 * @param noBreak    positions never to break (protected boxes, the mining target's neighbours to keep); null for none
 * @param soft       floor blocks never to drop onto (a farm's farmland: a fall tramples it), and to keep from climbing
 *                   onto out of water; null for none
 * @param mobs       dangerous mobs to walk around ({@link MobField}); null for none
 * @param boat       a boat to cross water with
 * @param bucketDrop highest drop landed in water poured from a carried bucket; 0 for none
 */
public record PlanOptions(boolean canBreak, boolean canPlace, int throwaways, boolean parkour, int maxDrop,
                          boolean doors, boolean swim, boolean avoidWater, boolean sprint, boolean digDown,
                          BreakTime breakTime, int maxNodes, long budgetMs, double minPartial,
                          LongPredicate blocked, LongPredicate noBreak, LongPredicate soft, MobField mobs,
                          Boats.Use boat, int bucketDrop) {

    /** Without {@code soft}, {@code mobs} and a boat. */
    public PlanOptions(boolean canBreak, boolean canPlace, int throwaways, boolean parkour, int maxDrop, boolean doors,
                       boolean swim, boolean avoidWater, boolean sprint, boolean digDown, BreakTime breakTime, int maxNodes,
                       long budgetMs, double minPartial, LongPredicate blocked, LongPredicate noBreak) {
        this(canBreak, canPlace, throwaways, parkour, maxDrop, doors, swim, avoidWater, sprint, digDown, breakTime,
                maxNodes, budgetMs, minPartial, blocked, noBreak, null, null, Boats.Use.NO, 0);
    }

    /** Board 13's defaults with bare hands and no blocks: walk, open doors, swim, drop 3. */
    public static PlanOptions defaults() {
        return new PlanOptions(true, true, 0, false, 3, true, true, false, true, false, BreakTime.HAND,
                200_000, 50, 5, null, null);
    }

    public boolean placing() {
        return this.canPlace && this.throwaways > 0;
    }

    public PlanOptions withBreak(boolean on) {
        return new PlanOptions(on, this.canPlace, this.throwaways, this.parkour, this.maxDrop, this.doors, this.swim,
                this.avoidWater, this.sprint, this.digDown, this.breakTime, this.maxNodes, this.budgetMs, this.minPartial,
                this.blocked, this.noBreak, this.soft, this.mobs, this.boat, this.bucketDrop);
    }

    public PlanOptions withPlace(boolean on, int throwaways) {
        return new PlanOptions(this.canBreak, on, throwaways, this.parkour, this.maxDrop, this.doors, this.swim,
                this.avoidWater, this.sprint, this.digDown, this.breakTime, this.maxNodes, this.budgetMs, this.minPartial,
                this.blocked, this.noBreak, this.soft, this.mobs, this.boat, this.bucketDrop);
    }

    public PlanOptions withTools(BreakTime breakTime) {
        return new PlanOptions(this.canBreak, this.canPlace, this.throwaways, this.parkour, this.maxDrop, this.doors,
                this.swim, this.avoidWater, this.sprint, this.digDown, breakTime, this.maxNodes, this.budgetMs,
                this.minPartial, this.blocked, this.noBreak, this.soft, this.mobs, this.boat, this.bucketDrop);
    }

    public PlanOptions withBudget(int maxNodes, long budgetMs) {
        return new PlanOptions(this.canBreak, this.canPlace, this.throwaways, this.parkour, this.maxDrop, this.doors,
                this.swim, this.avoidWater, this.sprint, this.digDown, this.breakTime, maxNodes, budgetMs,
                this.minPartial, this.blocked, this.noBreak, this.soft, this.mobs, this.boat, this.bucketDrop);
    }

    public PlanOptions withMovement(boolean parkour, int maxDrop, boolean swim, boolean avoidWater, boolean digDown) {
        return new PlanOptions(this.canBreak, this.canPlace, this.throwaways, parkour, maxDrop, this.doors, swim,
                avoidWater, this.sprint, digDown, this.breakTime, this.maxNodes, this.budgetMs, this.minPartial,
                this.blocked, this.noBreak, this.soft, this.mobs, this.boat, this.bucketDrop);
    }

    public PlanOptions withBlocked(LongPredicate blocked, LongPredicate noBreak) {
        return new PlanOptions(this.canBreak, this.canPlace, this.throwaways, this.parkour, this.maxDrop, this.doors,
                this.swim, this.avoidWater, this.sprint, this.digDown, this.breakTime, this.maxNodes, this.budgetMs,
                this.minPartial, blocked, noBreak, this.soft, this.mobs, this.boat, this.bucketDrop);
    }

    /** With floors never to drop onto ({@link #soft}); parkour off, since a jump lands like a fall. */
    public PlanOptions withSoft(LongPredicate soft) {
        return new PlanOptions(this.canBreak, this.canPlace, this.throwaways, false, this.maxDrop, this.doors, this.swim,
                this.avoidWater, this.sprint, this.digDown, this.breakTime, this.maxNodes, this.budgetMs, this.minPartial,
                this.blocked, this.noBreak, soft, this.mobs, this.boat, this.bucketDrop);
    }

    /** Not through deep water at all: wading and bridges only. */
    public PlanOptions withoutSwimming() {
        return this.withMovement(this.parkour, this.maxDrop, false, this.avoidWater, this.digDown);
    }

    /** With mobs to walk around. */
    public PlanOptions withMobs(MobField mobs) {
        return new PlanOptions(this.canBreak, this.canPlace, this.throwaways, this.parkour, this.maxDrop, this.doors, this.swim,
                this.avoidWater, this.sprint, this.digDown, this.breakTime, this.maxNodes, this.budgetMs, this.minPartial,
                this.blocked, this.noBreak, this.soft, mobs == null || mobs.isEmpty() ? null : mobs, this.boat,
                this.bucketDrop);
    }

    /** With a boat to cross water with. */
    public PlanOptions withBoat(Boats.Use boat) {
        return new PlanOptions(this.canBreak, this.canPlace, this.throwaways, this.parkour, this.maxDrop, this.doors, this.swim,
                this.avoidWater, this.sprint, this.digDown, this.breakTime, this.maxNodes, this.budgetMs, this.minPartial,
                this.blocked, this.noBreak, this.soft, this.mobs, boat, this.bucketDrop);
    }

    /** With a water bucket to land drops of up to {@code drop} blocks with; 0 for none. */
    public PlanOptions withBucket(int drop) {
        return new PlanOptions(this.canBreak, this.canPlace, this.throwaways, this.parkour, this.maxDrop, this.doors, this.swim,
                this.avoidWater, this.sprint, this.digDown, this.breakTime, this.maxNodes, this.budgetMs, this.minPartial,
                this.blocked, this.noBreak, this.soft, this.mobs, this.boat, drop);
    }
}
