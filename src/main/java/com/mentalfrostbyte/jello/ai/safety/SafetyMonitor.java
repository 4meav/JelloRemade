package com.mentalfrostbyte.jello.ai.safety;

import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus.SafetyStop.Reason;

import java.util.EnumSet;

/**
 * Jello AI's safety rules (plan 3.6), checked every tick from {@link Senses}. Each condition fires once when it
 * starts and again only after it has cleared, so a player who answers "Resume" at low health is not stopped again
 * until health has come back and dropped again. Eating is the exception: a meal that wasn't enough is followed by the
 * next one. When several start together the most urgent goes first; the rest
 * follow on the next ticks. Death and a dimension change always cancel.
 */
public final class SafetyMonitor {
    /** Creeper distance that makes Jello AI walk away. */
    static final double CREEPER_RANGE = 5;

    /** In order of urgency. */
    private enum Condition {
        CREEPER, AIR, LOW_HEALTH, INPUT, DAMAGE, FALL, HOSTILE, EAT, NO_FOOD, SWAP_TOOL, TOOL_WORN, INVENTORY_FULL
    }

    /** What Jello AI is busy with instead of the job: some conditions wait until that is over. */
    public enum Busy {
        NO(EnumSet.noneOf(Condition.class)),
        /** Hitting a mob: the meal, the tool and the bag wait. Low health and a creeper don't. */
        FIGHTING(EnumSet.of(Condition.EAT, Condition.NO_FOOD, Condition.SWAP_TOOL, Condition.TOOL_WORN,
                Condition.INVENTORY_FULL)),
        /** Getting away from a mob: stopping beside it is worse than anything but the air running out. */
        FLEEING(EnumSet.complementOf(EnumSet.of(Condition.AIR, Condition.INPUT)));

        private final EnumSet<Condition> later;

        Busy(EnumSet<Condition> later) {
            this.later = later;
        }
    }

    private final EnumSet<Condition> latched = EnumSet.noneOf(Condition.class);
    private final EnumSet<Condition> now = EnumSet.noneOf(Condition.class);
    /** The food level when it last said to eat. */
    private int hungryAt;

    public Verdict tick(Senses s, AiSettings settings) {
        return this.tick(s, settings, Busy.NO);
    }

    public Verdict tick(Senses s, AiSettings settings, Busy busy) {
        if (s.dead() || s.dimensionChanged()) {
            this.latched.clear();
            return new Verdict(Verdict.Kind.CANCEL, null);
        }
        this.now.clear();
        if (s.creeper() <= CREEPER_RANGE) {
            this.now.add(Condition.CREEPER);
        }
        if (s.drowning()) {
            this.now.add(Condition.AIR);
        }
        if (s.health() <= settings.lowHealthHearts() * 2) {
            this.now.add(Condition.LOW_HEALTH);
        }
        if (s.input() && settings.pauseOnInput()) {
            this.now.add(Condition.INPUT);
        }
        if (s.hurt() && !s.fallDamage() && !s.mobDamage() && !s.farmBush() && settings.pauseOnDamage()) {
            this.now.add(Condition.DAMAGE);
        }
        if (s.unplannedFall()) {
            this.now.add(Condition.FALL);
        }
        if (s.hostile() <= settings.hostileRange() && settings.hostiles() == AiSettings.HostileAction.PAUSE) {
            this.now.add(Condition.HOSTILE);
        }
        if (settings.eat() && !s.autoEat() && s.food() < settings.eatBelow()) {
            this.now.add(s.hasFood() ? Condition.EAT : Condition.NO_FOOD);
        }
        if (settings.neverBreakTool() && s.toolLeft() <= settings.toolFloor()) {
            this.now.add(s.spareTool() ? Condition.SWAP_TOOL : Condition.TOOL_WORN);
        }
        if (s.inventoryFull()) {
            this.now.add(Condition.INVENTORY_FULL);
        }
        this.latched.retainAll(this.now);
        if (s.food() > this.hungryAt) {
            // Ate, and still hungry.
            this.latched.remove(Condition.EAT);
        }
        for (Condition condition : this.now) {
            if (!busy.later.contains(condition) && this.latched.add(condition)) {
                if (condition == Condition.EAT) {
                    this.hungryAt = s.food();
                }
                return verdict(condition);
            }
        }
        return Verdict.NONE;
    }

    /** Got away from a creeper: one that came along is a new reason to walk away. */
    public void fled() {
        this.latched.remove(Condition.CREEPER);
    }

    /** Forgets what already fired (a new job). */
    public void clear() {
        this.latched.clear();
    }

    /** What to do about lava next to a block about to be broken (Settings › Safety › Lava). */
    public static Verdict lava(AiSettings.LavaAction action) {
        return switch (action) {
            case SEAL -> new Verdict(Verdict.Kind.SEAL, Reason.LAVA);
            case GO_AROUND -> new Verdict(Verdict.Kind.GO_AROUND, Reason.LAVA);
            case ASK -> new Verdict(Verdict.Kind.STOP, Reason.LAVA);
        };
    }

    private static Verdict verdict(Condition condition) {
        return switch (condition) {
            case CREEPER -> new Verdict(Verdict.Kind.FLEE, Reason.CREEPER);
            case AIR -> new Verdict(Verdict.Kind.STOP, Reason.WATER);
            case LOW_HEALTH -> new Verdict(Verdict.Kind.STOP, Reason.LOW_HEALTH);
            case INPUT -> new Verdict(Verdict.Kind.PAUSE, null);
            case DAMAGE -> new Verdict(Verdict.Kind.STOP, Reason.DAMAGE);
            case FALL -> new Verdict(Verdict.Kind.STOP, Reason.FALL);
            case HOSTILE -> new Verdict(Verdict.Kind.STOP, Reason.HOSTILE);
            case EAT -> new Verdict(Verdict.Kind.EAT, null);
            case NO_FOOD -> new Verdict(Verdict.Kind.STOP, Reason.NO_FOOD);
            case SWAP_TOOL -> new Verdict(Verdict.Kind.SWAP_TOOL, null);
            case TOOL_WORN -> new Verdict(Verdict.Kind.STOP, Reason.TOOL_WORN);
            case INVENTORY_FULL -> new Verdict(Verdict.Kind.INVENTORY_FULL, Reason.INVENTORY_FULL);
        };
    }
}
