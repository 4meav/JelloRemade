package com.mentalfrostbyte.jello.ai.storage;

import net.minecraft.core.BlockPos;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * The storage room of one dimension: a box whose chests, barrels and shulker boxes belong together. Immutable.
 *
 * @param name    what the player calls it
 * @param min     its lowest corner
 * @param max     its highest corner, inclusive
 * @param leftOut containers in it that are never opened or used (either half of a double chest)
 * @param rules   where the player wants things: an item id or a group ({@link StorageGroups}) to a container
 */
public record StorageRoom(String name, BlockPos min, BlockPos max, Set<BlockPos> leftOut, Map<String, BlockPos> rules) {
    /** The most blocks across: it has to be loaded all at once. */
    public static final int MAX_ACROSS = 97;

    public StorageRoom {
        leftOut = Set.copyOf(leftOut);
        rules = Map.copyOf(rules);
    }

    /** A new room between two corners, nothing left out and no rules. */
    public static StorageRoom of(String name, BlockPos a, BlockPos b) {
        return new StorageRoom(name, BlockPos.min(a, b), BlockPos.max(a, b), Set.of(), Map.of());
    }

    public boolean contains(BlockPos p) {
        return p.getX() >= this.min.getX() && p.getX() <= this.max.getX() && p.getY() >= this.min.getY() && p.getY() <= this.max.getY()
                && p.getZ() >= this.min.getZ() && p.getZ() <= this.max.getZ();
    }

    /** Blocks from a spot to the nearest part of the room; 0 inside it. */
    public double distance(double x, double y, double z) {
        double dx = Math.max(0.0, Math.max(this.min.getX() - x, x - this.max.getX() - 1));
        double dy = Math.max(0.0, Math.max(this.min.getY() - y, y - this.max.getY() - 1));
        double dz = Math.max(0.0, Math.max(this.min.getZ() - z, z - this.max.getZ() - 1));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public boolean tooBig() {
        return this.max.getX() - this.min.getX() >= MAX_ACROSS || this.max.getZ() - this.min.getZ() >= MAX_ACROSS;
    }

    /** Another box for the same room: what was left out and the rules stay. */
    public StorageRoom moved(String name, BlockPos a, BlockPos b) {
        return new StorageRoom(name, BlockPos.min(a, b), BlockPos.max(a, b), this.leftOut, this.rules);
    }

    public StorageRoom leaveOut(BlockPos container, boolean out) {
        Set<BlockPos> next = new LinkedHashSet<>(this.leftOut);
        if (out) {
            next.add(container.immutable());
        } else {
            next.remove(container);
        }
        return new StorageRoom(this.name, this.min, this.max, next, this.rules);
    }

    /** {@code what} (an item id or a group) goes in {@code container}; null takes the rule away. */
    public StorageRoom rule(String what, @org.jspecify.annotations.Nullable BlockPos container) {
        Map<String, BlockPos> next = new LinkedHashMap<>(this.rules);
        if (container != null) {
            next.put(what, container.immutable());
        } else {
            next.remove(what);
        }
        return new StorageRoom(this.name, this.min, this.max, this.leftOut, next);
    }
}
