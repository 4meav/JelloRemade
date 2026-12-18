package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
import org.jspecify.annotations.Nullable;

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

    /**
     * @param sprint sprint on straight walks (Settings › Movement)
     * @param reach  block reach, {@link Aim#REACH}
     */
    public MoveSteer(boolean sprint, double reach) {
        this.sprint = sprint;
        this.reach = reach;
    }

    public Result steer(Body b, PathStep step, @Nullable PathStep next, Probe live, Intent out) {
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
        return this.move(b, step, next, out);
    }

    /** Fills {@code cell} with a throwaway block (sealing lava), sneaking closer when no face to click shows yet. */
    public Result placeInto(Body b, long cell, Probe live, Intent out) {
        out.clear();
        return this.placeAt(b, cell, live, out);
    }

    /** A block to break is gone: open (air, a plant, flowing liquid) or something the body passes. */
    static boolean gone(int e) {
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

    private Result move(Body b, PathStep step, @Nullable PathStep next, Intent out) {
        long to = step.to();
        double dx = Pos.x(to) + 0.5 - b.x();
        double dz = Pos.z(to) + 0.5 - b.z();
        double hd = Math.sqrt(dx * dx + dz * dz);
        boolean centre = needsCentre(step, next);
        if (b.at(to) && b.settled() && (!centre || hd < CENTRE)) {
            return Result.ARRIVED;
        }
        MoveKind kind = step.kind();
        boolean vertical = Pos.x(step.from()) == Pos.x(to) && Pos.z(step.from()) == Pos.z(to);
        if (hd > (vertical ? 0.2 : centre ? COAST : 0.05)) {
            out.moveYaw = Aim.yaw(dx, dz);
        }
        switch (kind) {
            case WALK -> {
                out.sprint = this.sprint && !b.inWater() && !centre;
                out.jump = b.inWater();
            }
            case ASCEND -> out.jump = b.onGround() && (b.blocked() || hd < 1.0) && b.by() < Pos.y(to);
            case PARKOUR -> {
                out.sprint = true;
                out.jump = b.onGround() && along(b, step) > 0.5;
            }
            case CLIMB_UP, SWIM_UP -> out.jump = true;
            case SWIM_DOWN -> out.sneak = true;
            default -> {
            }
        }
        out.lookPitch = switch (kind) {
            case ASCEND, CLIMB_UP, SWIM_UP, TOWER -> -5f;
            case DESCEND, FALL, CLIMB_DOWN, SWIM_DOWN, DIG_DOWN -> 30f;
            default -> 12f;
        };
        return Result.MOVING;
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
