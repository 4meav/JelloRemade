package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
import org.jspecify.annotations.Nullable;

import java.util.function.LongPredicate;

/**
 * What to do this tick for one path step (plan 3.5): break what is in the way, open a door, place what the step
 * places, then move. Hands only act on what can really be hit from the eye ({@link Aim}); the glue checks the
 * crosshair too. No game classes: unit-tested with block entries.
 */
public final class MoveSteer {

    public enum Result {
        /** Walking, jumping, swimming or climbing toward the step's end. */
        MOVING,
        /** Standing to break, place or open something ({@link Intent#act}). */
        ACTING,
        /** At the step's end: go on with the next one. */
        ARRIVED
    }

    /** How close to the centre a step must end when the next move turns or is not a walk. */
    static final double CENTRE = 0.3;
    /** Let go of the keys this close to such a centre; the last bit is momentum. */
    static final double COAST = 0.22;

    private final boolean sprint;
    private final double reach;
    /** Floors a fall tramples (farmland): climbed onto gently out of water. */
    private @Nullable LongPredicate soft;

    /**
     * @param sprint sprint on straight walks (Settings › Movement)
     * @param reach  block reach, {@link Aim#REACH}
     */
    public MoveSteer(boolean sprint, double reach) {
        this.sprint = sprint;
        this.reach = reach;
    }

    /** Floors a fall tramples; null for none. */
    void soft(@Nullable LongPredicate soft) {
        this.soft = soft;
    }

    /**
     * @param waterAhead how many steps from this one end in water: sprint-swimming is worth starting on a long stretch
     */
    public Result steer(Body b, PathStep step, @Nullable PathStep next, Probe live, Intent out, int waterAhead) {
        out.clear();
        for (long p : step.breaks()) {
            if (!gone(live.entry(p))) {
                return this.breakAt(b, step, p, live, out);
            }
        }
        int door = closedDoor(step, live);
        if (door >= 0) {
            return this.use(b, step, Pos.offset(step.to(), 0, door, 0), live, out);
        }
        for (long p : step.places()) {
            if (!filled(live.entry(p))) {
                return step.kind() == MoveKind.TOWER ? this.tower(b, p, live, out) : this.placeAt(b, p, live, out);
            }
        }
        return this.move(b, step, next, live, out, waterAhead);
    }

    /** Fills {@code cell} with a throwaway block (sealing lava), sneaking closer when no face to click shows yet. */
    public Result placeInto(Body b, long cell, Probe live, Intent out) {
        out.clear();
        return this.placeAt(b, cell, live, out);
    }

    /** Everything {@code step} breaks is gone. */
    static boolean broken(PathStep step, Probe live) {
        for (long p : step.breaks()) {
            if (!gone(live.entry(p))) {
                return false;
            }
        }
        return true;
    }

    /** A block to break is gone: open (air, a plant, flowing liquid) or something the body passes. */
    public static boolean gone(int e) {
        return Nav.shape(e) == Nav.SHAPE_OPEN || Nav.passable(e, false);
    }

    /** A block to place is there. */
    static boolean filled(int e) {
        int shape = Nav.shape(e);
        return shape != Nav.SHAPE_OPEN && shape != Nav.SHAPE_UNKNOWN;
    }

    /** 0 or 1 when the body's lower or upper block at the step's end is a closed door or gate; -1 when none. */
    static int closedDoor(PathStep step, Probe live) {
        for (int dy = 0; dy <= 1; dy++) {
            int e = live.entry(Pos.offset(step.to(), 0, dy, 0));
            if (Nav.shape(e) == Nav.SHAPE_DOOR && Nav.has(e, Nav.F_OPENABLE)) {
                return dy;
            }
        }
        return -1;
    }

    private Result breakAt(Body b, PathStep step, long p, Probe live, Intent out) {
        int x = Pos.x(p);
        int y = Pos.y(p);
        int z = Pos.z(p);
        int face = Aim.hitFace(live, b.x(), b.eyeY(), b.z(), x, y, z, this.reach);
        if (face < 0) {
            // Out of sight or reach from here: back to where the step starts, looking at it.
            toward(b, step.from(), 0.2, out);
            lookAt(b, x + 0.5, y + 0.5, z + 0.5, out);
            return Result.MOVING;
        }
        this.actOn(b, Intent.Act.BREAK, x, y, z, face, out);
        return Result.ACTING;
    }

    private Result use(Body b, PathStep step, long p, Probe live, Intent out) {
        int x = Pos.x(p);
        int y = Pos.y(p);
        int z = Pos.z(p);
        int face = Aim.hitFace(live, b.x(), b.eyeY(), b.z(), x, y, z, this.reach);
        if (face < 0) {
            toward(b, step.from(), 0.2, out);
            lookAt(b, x + 0.5, y + 0.5, z + 0.5, out);
            return Result.MOVING;
        }
        this.actOn(b, Intent.Act.USE, x, y, z, face, out);
        return Result.ACTING;
    }

    /**
     * Bridge or seal: click a solid neighbour's face toward the cell. When no face shows yet, sneak toward the cell;
     * sneaking stops at the edge, where the side of the block underfoot comes into view.
     */
    private Result placeAt(Body b, long p, Probe live, Intent out) {
        int x = Pos.x(p);
        int y = Pos.y(p);
        int z = Pos.z(p);
        out.sneak = true;
        int side = Aim.placeSide(live, b.x(), b.eyeY(), b.z(), x, y, z, this.reach);
        if (side < 0) {
            double dx = x + 0.5 - b.x();
            double dz = z + 0.5 - b.z();
            if (dx * dx + dz * dz > 0.01) {
                out.moveYaw = Aim.yaw(dx, dz);
            }
            lookAt(b, x + 0.5, y + 0.5, z + 0.5, out);
            return Result.MOVING;
        }
        this.actOn(b, Intent.Act.PLACE, x + Aim.DX[side], y + Aim.DY[side], z + Aim.DZ[side], side ^ 1, out);
        return Result.ACTING;
    }

    /** Pillar: look down, jump, and place under the feet once they are above the block. */
    private Result tower(Body b, long p, Probe live, Intent out) {
        out.lookYaw = b.yaw();
        out.lookPitch = 90f;
        toward(b, p, 0.2, out);
        int px = Pos.x(p);
        int py = Pos.y(p);
        int pz = Pos.z(p);
        if (b.onGround() && b.y() < py + 0.5) {
            out.jump = true;
        }
        if (!b.onGround() && b.y() >= py + 1.0 && Nav.placeAgainst(live.entry(px, py - 1, pz))) {
            out.act(Intent.Act.PLACE, Pos.pack(px, py - 1, pz), 1, px + 0.5, py, pz + 0.5);
        }
        return Result.ACTING;
    }

    private Result move(Body b, PathStep step, @Nullable PathStep next, Probe live, Intent out, int waterAhead) {
        long to = step.to();
        double dx = Pos.x(to) + 0.5 - b.x();
        double dz = Pos.z(to) + 0.5 - b.z();
        double hd = Math.sqrt(dx * dx + dz * dz);
        boolean centre = needsCentre(step, next) || prickly(live, to);
        if (reached(b, step, live) && b.settled() && (!centre || hd < CENTRE)) {
            return Result.ARRIVED;
        }
        MoveKind kind = step.kind();
        boolean vertical = Pos.x(step.from()) == Pos.x(to) && Pos.z(step.from()) == Pos.z(to);
        if (hd > (vertical ? 0.2 : centre ? COAST : 0.05)) {
            out.moveYaw = Aim.yaw(dx, dz);
        }
        out.lookPitch = switch (kind) {
            case ASCEND, CLIMB_UP, SWIM_UP, TOWER -> -5f;
            case DESCEND, FALL, BUCKET_FALL, CLIMB_DOWN, SWIM_DOWN, DIG_DOWN -> 30f;
            default -> 12f;
        };
        switch (kind) {
            // BucketFall takes it from here: never over the edge without it.
            case BUCKET_FALL -> out.sneak = true;
            case WALK -> {
                if (water(live, to)) {
                    this.swim(b, step, live, hd, centre, waterAhead, out);
                } else {
                    out.sprint = this.sprint && !b.inWater() && !centre;
                    // Afloat at the surface the feet count as a block higher, so the way onto a bank can be a walk.
                    if (!this.gently(b, to, out)) {
                        out.jump = b.inWater();
                    }
                }
            }
            // Out of the water onto a bank: vanilla lifts a swimmer that pushes against a ledge while rising.
            case ASCEND -> {
                if (!this.gently(b, to, out)) {
                    out.jump = b.inWater() ? b.y() < Pos.y(to) + 0.1
                            : b.onGround() && (b.blocked() || hd < 1.0) && b.by() < Pos.y(to);
                }
            }
            case PARKOUR -> {
                out.sprint = true;
                out.jump = b.onGround() && along(b, step) > 0.5;
            }
            case CLIMB_UP, SWIM_UP -> {
                out.jump = true;
                if (b.swimming()) {
                    out.lookPitch = -60f;
                }
            }
            case SWIM_DOWN -> {
                out.sneak = true;
                if (b.swimming()) {
                    out.lookPitch = 60f;
                }
            }
            default -> {
            }
        }
        return Result.MOVING;
    }

    /**
     * Out of the water onto a floor a fall tramples: the lift alone, held back a little. With jump held too it comes down
     * hard enough to trample. False when it isn't that: climb out as usual.
     */
    private boolean gently(Body b, long to, Intent out) {
        if (!b.inWater() || this.soft == null || !this.soft.test(Pos.offset(to, 0, -1, 0))) {
            return false;
        }
        boolean lifts = b.y() > Pos.y(to) - LIFT_FROM;
        out.jump = !lifts;
        out.sneak = lifts && b.blocked();
        return true;
    }

    /** Vanilla lifts a swimmer against a ledge from this far below its top: where the body would be free 0.6 higher. */
    static final double LIFT_FROM = 0.6;

    /** Something that hurts on touch is right beside {@code to}: walk its middle, and don't rush past. */
    static boolean prickly(Probe live, long to) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if ((dx != 0 || dz != 0) && (Nav.has(live.entry(Pos.offset(to, dx, 0, dz)), Nav.F_AVOID)
                        || Nav.has(live.entry(Pos.offset(to, dx, 1, dz)), Nav.F_AVOID))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Water steps ahead worth sinking under the surface for, to sprint-swim (vanilla swims only once the eyes are under). */
    static final int SPRINT_SWIM_AHEAD = 4;

    /**
     * A level step that ends in water. At the surface: paddle with jump held, or sprint-swim (flat, faster, steered up
     * and down by the look) on a long stretch when sprinting is on and the player can. Under water (the step's head
     * block is water too): keep low in the block, so a wall that reaches into the water passes over the head.
     */
    private void swim(Body b, PathStep step, Probe live, double hd, boolean centre, int waterAhead, Intent out) {
        long to = step.to();
        boolean under = water(live, Pos.offset(to, 0, 1, 0));
        // Swimming flat (0.6 high): just under the surface, where looking up still lifts and the swim can't pop out of
        // the water and end (the runner comes up for air when the bar needs it); under water, low in the block.
        double target = Pos.y(to) + (under ? 0.15 : -0.1);
        // Wading (a floor right under the step) is walking: vanilla sprints in water only with the eyes under.
        boolean deep = under || !Nav.floor(live.entry(Pos.offset(to, 0, -1, 0)));
        boolean sprint = this.sprint && b.canSprint() && deep && !(centre && hd < 1.0)
                && (b.swimming() || waterAhead >= SPRINT_SWIM_AHEAD);
        if (sprint) {
            out.sprint = true;
            if (!b.swimming()) {
                // Vanilla starts the swim only with the eyes under: sink first.
                out.sneak = !b.underWater();
                out.lookPitch = 35f;
                return;
            }
            out.lookPitch = (float) Math.max(-30, Math.min(30, (b.y() - target) * 40));
            return;
        }
        if (under) {
            out.jump = b.y() < Pos.y(to) - 0.2;
            out.sneak = b.y() > Pos.y(to) + 0.5;
        } else {
            out.jump = true;
        }
    }

    /**
     * At the end of {@code step}: the feet in its block, or a block off it in the same column of water.
     */
    static boolean reached(Body b, PathStep step, Probe live) {
        long to = step.to();
        if (b.at(to)) {
            return true;
        }
        // Afloat in the step's column of water, above or below it with water all the way: swimmers bob, sink when
        // they dive in and swim flat. Diving in from a bank sinks two blocks; turning back for the planned height
        // would drop the sprint and the swimming pose.
        int ty = Pos.y(to);
        if (!b.inWater() || b.onGround() || b.bx() != Pos.x(to) || b.bz() != Pos.z(to)
                || Math.abs(b.by() - ty) > SWIM_SLACK) {
            return false;
        }
        for (int y = Math.min(b.by(), ty); y <= Math.max(b.by(), ty); y++) {
            // The body's own block may be the air above the water while it bobs.
            if (!(y == b.by() && y > ty) && !water(live, Pos.pack(Pos.x(to), y, Pos.z(to)))) {
                return false;
            }
        }
        return true;
    }

    /** Blocks above or below a step a swimmer in its column of water still counts as there. */
    static final int SWIM_SLACK = 3;

    static boolean water(Probe live, long pos) {
        return Nav.has(live.entry(pos), Nav.F_WATER);
    }

    /** End a step on its centre unless the next one is a walk straight on. */
    static boolean needsCentre(PathStep step, @Nullable PathStep next) {
        if (next == null || step.kind() != MoveKind.WALK || next.kind() != MoveKind.WALK) {
            return true;
        }
        return Pos.x(step.to()) - Pos.x(step.from()) != Pos.x(next.to()) - Pos.x(next.from())
                || Pos.z(step.to()) - Pos.z(step.from()) != Pos.z(next.to()) - Pos.z(next.from());
    }

    /** How far past the start's centre the body is, along the step. */
    static double along(Body b, PathStep step) {
        double ux = Pos.x(step.to()) - Pos.x(step.from());
        double uz = Pos.z(step.to()) - Pos.z(step.from());
        double length = Math.sqrt(ux * ux + uz * uz);
        if (length == 0) {
            return 0;
        }
        return ((b.x() - Pos.x(step.from()) - 0.5) * ux + (b.z() - Pos.z(step.from()) - 0.5) * uz) / length;
    }

    private void actOn(Body b, Intent.Act act, int x, int y, int z, int face, Intent out) {
        double px = Aim.faceX(x, face);
        double py = Aim.faceY(y, face);
        double pz = Aim.faceZ(z, face);
        out.act(act, Pos.pack(x, y, z), face, px, py, pz);
        // Placing against a crafting table or a furnace opens it unless sneaking.
        out.sneak |= act == Intent.Act.PLACE;
        lookAt(b, px, py, pz, out);
    }

    private static void toward(Body b, long pos, double within, Intent out) {
        double dx = Pos.x(pos) + 0.5 - b.x();
        double dz = Pos.z(pos) + 0.5 - b.z();
        if (dx * dx + dz * dz > within * within) {
            out.moveYaw = Aim.yaw(dx, dz);
        }
    }

    private static void lookAt(Body b, double x, double y, double z, Intent out) {
        double dx = x - b.x();
        double dz = z - b.z();
        out.lookYaw = Aim.yaw(dx, dz);
        out.lookPitch = Aim.pitch(dx, y - b.eyeY(), dz);
    }
}
