package com.mentalfrostbyte.jello.schematic.build;

import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/** What the remembered chests near the player hold: what a build can fetch, and what the Schematics screen says about it. */
public final class KnownStock {
    /** How far a chest may be for a build to fetch from it, in blocks. */
    public static final int RANGE = 256;

    /**
     * @param count  how many in all of them
     * @param chests how many chests hold some
     * @param name   the nearest one's: its waypoint's when it has one, else its title
     */
    public record Held(int count, int chests, BlockPos nearest, String name, double distance) {
    }

    private KnownStock() {
    }

    public static Map<Item, Held> near(Player player) {
        return near(player, pos -> false);
    }

    /** The same, but for the chests {@code skip} names. */
    public static Map<Item, Held> near(Player player, java.util.function.Predicate<BlockPos> skip) {
        Map<Item, Held> out = new HashMap<>();
        BlockPos at = player.blockPosition();
        for (ContainerCache.Entry e : ContainerCache.all()) {
            if (!e.dimension().equals(player.level().dimension()) || !e.pos().closerThan(at, RANGE) || skip.test(e.pos())) {
                continue;
            }
            double distance = Math.sqrt(e.pos().distSqr(at));
            Map<Item, Integer> counts = new HashMap<>();
            for (ItemStack stack : e.items()) {
                if (!stack.isEmpty()) {
                    counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
                }
            }
            String name = counts.isEmpty() ? "" : name(e);
            counts.forEach((item, n) -> out.merge(item, new Held(n, 1, e.pos(), name, distance), (a, b) -> {
                Held near = a.distance() <= b.distance() ? a : b;
                return new Held(a.count() + b.count(), a.chests() + b.chests(), near.nearest(), near.name(), near.distance());
            }));
        }
        return out;
    }

    /** Its waypoint's name when it has one, else its title. */
    public static String name(ContainerCache.Entry chest) {
        for (Waypoint w : WaypointStore.current().all()) {
            if (w.yKnown() && w.dim().equals(chest.dimension()) && chest.covers(w.pos()) && !w.name().isBlank()) {
                return w.name();
            }
        }
        return chest.title();
    }
}
