package com.mentalfrostbyte.jello.pathing.impl;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * A single-dimension goal for a backend (W1 internal). Baritone maps it onto its Goal classes; guide mode uses
 * {@link #isReached} and the position.
 *
 * @param pos    target block, in the player's current dimension
 * @param kind   how the goal is matched
 * @param radius NEAR radius; ignored for the other kinds
 */
public record GoalSpec(BlockPos pos, Kind kind, int radius) {

    public enum Kind {
        /** Feet on {@code pos} (Baritone GoalBlock). */
        BLOCK,
        /** Euclidean distance to {@code pos} at most {@code radius} (GoalNear). */
        NEAR,
        /** X/Z column, any height (GoalXZ). */
        XZ,
        /** A portal block: walk into it ({@code enterPortal}); reached when the dimension changes. */
        PORTAL
    }

    public static GoalSpec near(BlockPos pos, int radius) {
        return new GoalSpec(pos, Kind.NEAR, radius);
    }

    public static GoalSpec xz(BlockPos pos) {
        return new GoalSpec(pos, Kind.XZ, 0);
    }

    public GoalSpec widened(int newRadius) {
        return new GoalSpec(this.pos, this.kind == Kind.BLOCK ? Kind.NEAR : this.kind, Math.max(this.radius, newRadius));
    }

    public GoalSpec asXz() {
        return new GoalSpec(this.pos, Kind.XZ, 0);
    }

    /** Same matching rules as Baritone's goals, from the player's feet block. */
    public boolean isReached(BlockPos feet) {
        return switch (this.kind) {
            case BLOCK -> feet.equals(this.pos);
            case NEAR -> feet.distSqr(this.pos) <= (double) this.radius * this.radius;
            case XZ -> feet.getX() == this.pos.getX() && feet.getZ() == this.pos.getZ();
            case PORTAL -> false;
        };
    }

    /** Straight-line distance used for progress and the HUD: horizontal for XZ goals, 3D otherwise. */
    public double distanceFrom(Vec3 position) {
        double dx = this.pos.getX() + 0.5 - position.x;
        double dz = this.pos.getZ() + 0.5 - position.z;
        if (this.kind == Kind.XZ) {
            return Math.sqrt(dx * dx + dz * dz);
        }
        double dy = this.pos.getY() - position.y;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
