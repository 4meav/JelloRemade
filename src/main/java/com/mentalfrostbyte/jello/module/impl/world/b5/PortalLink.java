package com.mentalfrostbyte.jello.module.impl.world.b5;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The game's rule for where a nether portal leads, as the server applies it: the exit point is your position scaled by
 * 8 (or 1/8), and the portal that catches you is the nearest portal block within a square of 128 blocks (16 in the
 * Nether) around it, nearest in 3D with the lowest one winning a tie. With none, the game builds a new portal near the
 * exit point. Pure, for the tests.
 */
public final class PortalLink {
    /** Half the side of the square the game searches in the Overworld. */
    public static final int OVERWORLD_RADIUS = 128;
    /** Half the side of the square the game searches in the Nether. */
    public static final int NETHER_RADIUS = 16;

    /** A portal the player knows of, by name and position. */
    public record Known(String name, BlockPos pos) {
    }

    /**
     * Where a portal leads.
     *
     * @param exit     the exit point in the other dimension
     * @param radius   half the side of the searched square
     * @param catches  the known portal that catches you, or null
     * @param outside  known portals outside the square, nearest first
     * @param inArea   known portals within three times the radius (what the mini map shows)
     */
    public record Link(BlockPos exit, int radius, Known catches, List<Known> outside, int inArea) {
        /** Blocks from the exit point to {@code portal}, rounded. */
        public int blocksOff(Known portal) {
            return (int) Math.round(Math.sqrt(portal.pos().distSqr(this.exit)));
        }
    }

    private PortalLink() {
    }

    /** The exit point for a portal entered at (x, y, z), going to the Nether or back to the Overworld. */
    public static BlockPos exit(double x, double y, double z, boolean toNether) {
        double scale = toNether ? 1.0 / 8.0 : 8.0;
        return BlockPos.containing(x * scale, y, z * scale);
    }

    public static int radius(boolean toNether) {
        return toNether ? NETHER_RADIUS : OVERWORLD_RADIUS;
    }

    /** Whether the game searches {@code pos} for an exit at {@code exit}. */
    public static boolean inSquare(BlockPos exit, int radius, BlockPos pos) {
        return Math.abs(pos.getX() - exit.getX()) <= radius && Math.abs(pos.getZ() - exit.getZ()) <= radius;
    }

    /** Works out the link from the portals known on the other side. */
    public static Link link(BlockPos exit, boolean toNether, List<Known> known) {
        int radius = radius(toNether);
        Comparator<Known> nearest = Comparator.<Known>comparingDouble(k -> k.pos().distSqr(exit)).thenComparingInt(k -> k.pos().getY());
        Known catches = null;
        List<Known> outside = new ArrayList<>();
        int inArea = 0;
        for (Known portal : known) {
            if (inSquare(exit, radius * 3, portal.pos())) {
                inArea++;
            }
            if (inSquare(exit, radius, portal.pos())) {
                if (catches == null || nearest.compare(portal, catches) < 0) {
                    catches = portal;
                }
            } else {
                outside.add(portal);
            }
        }
        outside.sort(nearest);
        return new Link(exit, radius, catches, List.copyOf(outside), inArea);
    }
}
