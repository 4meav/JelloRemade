package com.mentalfrostbyte.jello.waypoint.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Optional;

/**
 * Overworld ↔ Nether coordinates (×8 / ÷8), MIGRATION_PLAN §8 item 3.
 * <p>
 * {@link Math#floorDiv}, never {@code /}: integer division truncates toward zero, so Overworld x = -1 would land on
 * Nether 0 instead of -1 (Meteor's conversion has this off-by-one). Y is never scaled.
 */
public final class DimensionMath {
    public static final int NETHER_SCALE = 8;

    private DimensionMath() {
    }

    /** {@code pos} in {@code from}, as seen in {@code to}; empty when the pair has no fixed mapping (End, modded). */
    public static Optional<BlockPos> convert(BlockPos pos, ResourceKey<Level> from, ResourceKey<Level> to) {
        if (from.equals(to)) {
            return Optional.of(pos);
        }
        if (from.equals(Level.OVERWORLD) && to.equals(Level.NETHER)) {
            return Optional.of(toNether(pos));
        }
        if (from.equals(Level.NETHER) && to.equals(Level.OVERWORLD)) {
            return Optional.of(toOverworld(pos));
        }
        return Optional.empty();
    }

    public static BlockPos toNether(BlockPos overworld) {
        return new BlockPos(Math.floorDiv(overworld.getX(), NETHER_SCALE), overworld.getY(), Math.floorDiv(overworld.getZ(), NETHER_SCALE));
    }

    /** The north-west block of the 8×8 Overworld area that maps onto this Nether block. */
    public static BlockPos toOverworld(BlockPos nether) {
        return new BlockPos(nether.getX() * NETHER_SCALE, nether.getY(), nether.getZ() * NETHER_SCALE);
    }

    /** Overworld and Nether are linked by portals Sigma can route through. */
    public static boolean isPortalLinked(ResourceKey<Level> a, ResourceKey<Level> b) {
        return (a.equals(Level.OVERWORLD) && b.equals(Level.NETHER)) || (a.equals(Level.NETHER) && b.equals(Level.OVERWORLD));
    }

    public static String displayName(ResourceKey<Level> dimension) {
        if (dimension.equals(Level.OVERWORLD)) {
            return JelloText.t("waypoints.dimension.overworld", "Overworld");
        }
        if (dimension.equals(Level.NETHER)) {
            return JelloText.t("waypoints.dimension.nether", "Nether");
        }
        if (dimension.equals(Level.END)) {
            return JelloText.t("waypoints.dimension.end", "End");
        }
        return dimension.identifier().getPath();
    }

    /** {@link #displayName} in English, for names that are saved (waypoint names). */
    public static String englishName(ResourceKey<Level> dimension) {
        if (dimension.equals(Level.OVERWORLD)) {
            return "Overworld";
        }
        if (dimension.equals(Level.NETHER)) {
            return "Nether";
        }
        if (dimension.equals(Level.END)) {
            return "End";
        }
        return dimension.identifier().getPath();
    }
}
