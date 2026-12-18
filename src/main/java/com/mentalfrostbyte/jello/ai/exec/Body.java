package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.Pos;

/**
 * The player as the runner sees it this tick.
 *
 * @param x           feet position
 * @param y           feet position
 * @param z           feet position
 * @param yaw         look, Minecraft degrees (0 = south, 90 = west), not wrapped
 * @param pitch       look, degrees (90 = straight down)
 * @param eyeHeight   eyes above the feet (lower while sneaking)
 * @param onGround    standing on something
 * @param inWater     touching water
 * @param onClimbable in a ladder, vine or scaffolding
 * @param blocked     walked into a wall this tick
 * @param underWater  the eyes are in water
 * @param swimming    in vanilla's swimming pose (sprinting in water)
 * @param canSprint   fed enough to sprint, nothing stopping it
 * @param air         air left, ticks
 * @param maxAir      a full air bar, ticks
 */
public record Body(double x, double y, double z, float yaw, float pitch, double eyeHeight, boolean onGround,
                   boolean inWater, boolean onClimbable, boolean blocked, boolean underWater, boolean swimming,
                   boolean canSprint, int air, int maxAir) {

    /** Out of the water, with a full air bar. */
    public Body(double x, double y, double z, float yaw, float pitch, double eyeHeight, boolean onGround,
                boolean inWater, boolean onClimbable, boolean blocked) {
        this(x, y, z, yaw, pitch, eyeHeight, onGround, inWater, onClimbable, blocked, false, false, true, 300, 300);
    }

    public int bx() {
        return (int) Math.floor(this.x);
    }

    /**
     * The feet block as the planner counts it: standing on a slab or a snow layer puts the feet half a block into the
     * cell the planner calls the floor's top, so standing rounds up from just below a whole number.
     */
    public int by() {
        return (int) Math.floor(this.y + (this.onGround ? 0.51 : 0.2));
    }

    public int bz() {
        return (int) Math.floor(this.z);
    }

    public long feet() {
        return Pos.pack(this.bx(), this.by(), this.bz());
    }

    public double eyeY() {
        return this.y + this.eyeHeight;
    }

    /** Not in the middle of a jump or a fall. */
    public boolean settled() {
        return this.onGround || this.inWater || this.onClimbable;
    }

    public boolean at(long pos) {
        return this.bx() == Pos.x(pos) && this.by() == Pos.y(pos) && this.bz() == Pos.z(pos);
    }

    /** Horizontal distance from the centre of {@code pos}'s column. */
    public double flatDistance(long pos) {
        double dx = Pos.x(pos) + 0.5 - this.x;
        double dz = Pos.z(pos) + 0.5 - this.z;
        return Math.sqrt(dx * dx + dz * dz);
    }
}
