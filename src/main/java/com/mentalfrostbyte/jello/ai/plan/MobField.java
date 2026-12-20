package com.mentalfrostbyte.jello.ai.plan;

import java.util.List;

/**
 * Where dangerous mobs stand, as extra cost around each (CR-B5-AI-MOBS): the planner walks around them when the detour
 * is shorter than the danger is dear, and past them when there is no other way. A snapshot: plans run on another thread.
 */
public final class MobField {
    /** A zombie or the like: about four blocks of room where there is room. */
    public static final double RANGE = 5;
    public static final double COST = 25;
    /** A creeper: more room, so it never gets close enough to swell. */
    public static final double CREEPER_RANGE = 7;
    public static final double CREEPER_COST = 50;
    /** A mob nobody should be near (a warden, a ravager, an angry iron golem). */
    public static final double STRONG_RANGE = 10;
    public static final double STRONG_COST = 60;

    /** How far up or down a mob counts: one on another floor doesn't. */
    private static final double HEIGHT = 4;
    /** Extra danger on the way ahead, in ticks, that is worth a new plan. */
    static final double WORSE = 20;
    /** Steps looked at for that. */
    static final int AHEAD = 12;

    public static final MobField NONE = new MobField(List.of());

    /** One mob: its feet, how far around it costs extra, and how much in its own spot (ticks a step). */
    public record Mob(double x, double y, double z, double range, double cost) {
    }

    private final List<Mob> mobs;

    public MobField(List<Mob> mobs) {
        this.mobs = List.copyOf(mobs);
    }

    public boolean isEmpty() {
        return this.mobs.isEmpty();
    }

    /** Extra ticks for a step that ends with the feet in block (x, y, z). */
    public double cost(int x, int y, int z) {
        double sum = 0;
        for (Mob m : this.mobs) {
            double dy = Math.abs(y - m.y());
            if (dy > HEIGHT) {
                continue;
            }
            double dx = x + 0.5 - m.x();
            double dz = z + 0.5 - m.z();
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < m.range()) {
                sum += m.cost() * (1 - d / m.range());
            }
        }
        return sum;
    }

    /** The extra ticks of the next {@link #AHEAD} steps from {@code from}. */
    double along(List<PathStep> steps, int from) {
        double sum = 0;
        for (int i = Math.max(0, from); i < Math.min(steps.size(), from + AHEAD); i++) {
            long to = steps.get(i).to();
            sum += this.cost(Pos.x(to), Pos.y(to), Pos.z(to));
        }
        return sum;
    }

    /** The way ahead got clearly more dangerous than when it was planned with {@code planned}: plan again. */
    public boolean worse(MobField planned, List<PathStep> steps, int from) {
        return !this.isEmpty() && this.along(steps, from) > planned.along(steps, from) + WORSE;
    }

    /** A mob of this snapshot stood within {@code within} blocks of here: the plan already took it into account. */
    public boolean knows(double x, double y, double z, double within) {
        for (Mob m : this.mobs) {
            double dx = x - m.x();
            double dy = y - m.y();
            double dz = z - m.z();
            if (dx * dx + dy * dy + dz * dz <= within * within) {
                return true;
            }
        }
        return false;
    }
}
