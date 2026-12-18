package com.mentalfrostbyte.jello.module.impl.world.b5;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Keeps one portal waypoint per portal when a portal moves. The waypoints themselves are saved by the client's auto
 * waypoints on every trip (both ends, reusing one within {@link #REUSE} blocks); when you stand in a portal, a waypoint
 * Jello saved for a portal that is gone from nearby is moved onto this one (so the trip reuses it), or removed when this
 * portal already has its own. Waypoints you named are never touched. Pure, for the tests.
 */
public final class PortalMemory {
    /** The auto waypoints reuse a portal waypoint this close to the portal you go through. */
    static final int REUSE = 8;
    /** A portal Jello saved that is gone this close to the one you stand in: it moved here. */
    static final int MOVED_WITHIN = 32;
    /** The most blocks a portal can have (a 21 x 21 frame's inside). */
    static final int MAX_BLOCKS = 21 * 21;

    /** A portal: the box around its blocks and its spot (the middle of its bottom row). */
    public record Portal(BlockPos min, BlockPos max, BlockPos spot) {
        public boolean contains(BlockPos pos) {
            return this.near(pos, 0);
        }

        boolean near(BlockPos pos, int margin) {
            return pos.getX() >= this.min.getX() - margin && pos.getX() <= this.max.getX() + margin
                    && pos.getY() >= this.min.getY() - margin && pos.getY() <= this.max.getY() + margin
                    && pos.getZ() >= this.min.getZ() - margin && pos.getZ() <= this.max.getZ() + margin;
        }
    }

    /** A portal waypoint; {@code auto} when Jello saved it, not when you named it. */
    public record Saved(UUID id, BlockPos pos, boolean auto) {
    }

    /** What to change: move one waypoint onto the portal's spot, and remove others. Nothing when both are empty. */
    public record Tidy(@Nullable UUID move, List<UUID> remove) {
        public boolean nothing() {
            return this.move == null && this.remove.isEmpty();
        }
    }

    private PortalMemory() {
    }

    /**
     * @param stillAPortal whether a portal is still at a saved spot (true when that place can't be seen)
     */
    public static Tidy tidy(Portal portal, List<Saved> saved, Predicate<BlockPos> stillAPortal) {
        boolean hasOwn = saved.stream().anyMatch(s -> portal.near(s.pos(), REUSE));
        List<Saved> gone = new ArrayList<>();
        for (Saved s : saved) {
            if (s.auto() && !portal.near(s.pos(), REUSE) && portal.near(s.pos(), MOVED_WITHIN) && !stillAPortal.test(s.pos())) {
                gone.add(s);
            }
        }
        gone.sort(Comparator.comparingDouble(s -> s.pos().distSqr(portal.spot())));
        List<UUID> remove = new ArrayList<>();
        UUID move = null;
        for (Saved s : gone) {
            if (move == null && !hasOwn) {
                move = s.id();
            } else {
                remove.add(s.id());
            }
        }
        return new Tidy(move, List.copyOf(remove));
    }

    /** The portal made of the portal blocks joined to {@code start}, or null when {@code start} is not one. */
    public static @Nullable Portal shape(BlockPos start, Predicate<BlockPos> isPortal) {
        if (!isPortal.test(start)) {
            return null;
        }
        Set<BlockPos> blocks = new HashSet<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        blocks.add(start.immutable());
        open.add(start.immutable());
        while (!open.isEmpty() && blocks.size() < MAX_BLOCKS) {
            BlockPos at = open.poll();
            for (BlockPos next : List.of(at.above(), at.below(), at.north(), at.south(), at.east(), at.west())) {
                if (!blocks.contains(next) && isPortal.test(next)) {
                    blocks.add(next);
                    open.add(next);
                }
            }
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : blocks) {
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        List<BlockPos> bottom = new ArrayList<>();
        for (BlockPos pos : blocks) {
            if (pos.getY() == minY) {
                bottom.add(pos);
            }
        }
        bottom.sort(Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ));
        return new Portal(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ), bottom.get((bottom.size() - 1) / 2));
    }
}
