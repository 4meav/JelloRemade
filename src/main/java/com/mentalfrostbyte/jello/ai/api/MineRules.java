package com.mentalfrostbyte.jello.ai.api;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The "Rules" half of Mine setup and Area (boards 08 to 10), and Settings › Mining rules' defaults.
 *
 * @param whenFull        what happens when only {@code slotsLeft} free slots remain
 * @param slotsLeft       free slots that trigger {@code whenFull}
 * @param stash           where STASH takes items; null = no stash place (falls back to dropping junk, then stopping)
 * @param junk            item ids dropped by DROP_JUNK: only what the job itself picked up
 * @param fortune         use a Fortune tool on ores
 * @param silkTouch       block ids mined with Silk Touch (empty: never)
 * @param neverBreakTool  swap before a tool breaks
 * @param toolFloor       uses left at which it swaps
 * @param hotbarOnly      tools only from the hotbar (always true in Jello Legit)
 * @param torches         place a torch when the light reaches 0
 * @param eat             eat from carried food
 * @param eatBelow        hunger below which it eats
 * @param whenDone        what happens when the job ends
 */
public record MineRules(FullRule whenFull, int slotsLeft, JobSpec.@Nullable Place stash, List<String> junk,
                        boolean fortune, List<String> silkTouch, boolean neverBreakTool, int toolFloor,
                        boolean hotbarOnly, boolean torches, boolean eat, int eatBelow, WhenDone whenDone) {

    /** Board 08's defaults: stash with 2 left, Fortune on, swap at 10, torches, eat below 6, then go home. */
    public static final MineRules DEFAULTS = new MineRules(FullRule.STASH, 2, null,
            List.of("minecraft:cobblestone", "minecraft:cobbled_deepslate", "minecraft:dirt", "minecraft:gravel",
                    "minecraft:granite", "minecraft:diorite", "minecraft:andesite", "minecraft:tuff",
                    "minecraft:netherrack", "minecraft:flint"),
            true, List.of(), true, 10, false, true, true, 6, WhenDone.GO_HOME);

    public MineRules {
        junk = List.copyOf(junk);
        silkTouch = List.copyOf(silkTouch);
    }

    public enum FullRule {
        STASH, DROP_JUNK, STOP
    }

    public enum WhenDone {
        STAY, GO_HOME, NEXT_IN_QUEUE,
        /** Logs off, 10 seconds after the last block; starting or stopping anything before that keeps the player in. */
        LOG_OFF
    }

    public MineRules withStash(JobSpec.@Nullable Place place) {
        return new MineRules(this.whenFull, this.slotsLeft, place, this.junk, this.fortune, this.silkTouch,
                this.neverBreakTool, this.toolFloor, this.hotbarOnly, this.torches, this.eat, this.eatBelow, this.whenDone);
    }

    public MineRules withWhenFull(FullRule rule) {
        return new MineRules(rule, this.slotsLeft, this.stash, this.junk, this.fortune, this.silkTouch,
                this.neverBreakTool, this.toolFloor, this.hotbarOnly, this.torches, this.eat, this.eatBelow, this.whenDone);
    }

    public MineRules withWhenDone(WhenDone done) {
        return new MineRules(this.whenFull, this.slotsLeft, this.stash, this.junk, this.fortune, this.silkTouch,
                this.neverBreakTool, this.toolFloor, this.hotbarOnly, this.torches, this.eat, this.eatBelow, done);
    }
}
