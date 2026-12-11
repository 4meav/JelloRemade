package com.mentalfrostbyte.jello.waypoint;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Optional;

/**
 * C6: Overworld ↔ Nether coordinate conversion (×8 / ÷8).
 * <p>
 * Uses {@link Math#floorDiv}: plain {@code /} truncates toward zero, so x = -1 would map to 0 instead of -1
 * (Meteor's conversion has that off-by-one). Y is never scaled.
 */
public final class WaypointCoords {
    public static final int NETHER_SCALE = 8;

    private WaypointCoords() {
    }

    /** {@code pos} (in {@code from}) as seen in {@code to}; empty when the pair has no fixed mapping (End, modded). */
    public static Optional<BlockPos> convert(BlockPos pos, ResourceKey<Level> from, ResourceKey<Level> to) {
        if (from.equals(to)) {
            return Optional.of(pos);
        }
        if (from.equals(Level.OVERWORLD) && to.equals(Level.NETHER)) {
            return Optional.of(overworldToNether(pos));
        }
        if (from.equals(Level.NETHER) && to.equals(Level.OVERWORLD)) {
            return Optional.of(netherToOverworld(pos));
        }
        return Optional.empty();
    }

    public static BlockPos overworldToNether(BlockPos pos) {
        return new BlockPos(Math.floorDiv(pos.getX(), NETHER_SCALE), pos.getY(), Math.floorDiv(pos.getZ(), NETHER_SCALE));
    }

    /** The north-west block of the 8×8 Overworld area that maps onto this Nether block. */
    public static BlockPos netherToOverworld(BlockPos pos) {
        return new BlockPos(pos.getX() * NETHER_SCALE, pos.getY(), pos.getZ() * NETHER_SCALE);
    }

    /** True for the pair this class can convert, or the same dimension. */
    public static boolean isConvertible(ResourceKey<Level> from, ResourceKey<Level> to) {
        return convert(BlockPos.ZERO, from, to).isPresent();
    }
}
