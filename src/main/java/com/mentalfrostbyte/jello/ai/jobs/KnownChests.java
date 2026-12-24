package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.LookTarget;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.schematic.build.KnownStock;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * The chests a job may fetch from and store in: ones the player opened (or an earlier job did) and stash waypoints, in
 * this dimension and within {@link KnownStock#RANGE} blocks. Never one nobody has looked into. Client thread only.
 */
public final class KnownChests {
    private KnownChests() {
    }

    /** The nearest one that had a stack {@code want} matches when it was last open; null when none did. */
    static ContainerCache.@Nullable Entry holding(Player player, Predicate<ItemStack> want, Predicate<BlockPos> skip) {
        return nearest(player, skip, e -> e.items().stream().anyMatch(want));
    }

    /** Stash waypoints near here whose chest nobody has opened yet, nearest first: what is in them isn't known. */
    static List<JobSpec.Place> unopened(Player player, Predicate<BlockPos> skip) {
        BlockPos at = player.blockPosition();
        return WaypointStore.current().all().stream()
                .filter(w -> w.type() == Waypoint.Type.STASH && w.yKnown() && w.dim().equals(player.level().dimension()) && !skip.test(w.pos())
                        && w.pos().closerThan(at, KnownStock.RANGE) && ContainerCache.at(w.pos()) == null)
                .sorted(java.util.Comparator.comparingDouble((Waypoint w) -> w.pos().distSqr(at)))
                .map(w -> new JobSpec.Place(w.name(), w.pos(), w.dim())).toList();
    }

    /** Where to put things: a stash waypoint's chest first, else the nearest chest, barrel or shulker box with a free slot. */
    static JobSpec.@Nullable Place withRoom(Player player, Predicate<BlockPos> skip) {
        Waypoint best = null;
        BlockPos at = player.blockPosition();
        for (Waypoint w : WaypointStore.current().all()) {
            if (w.type() != Waypoint.Type.STASH || !w.yKnown() || !w.dim().equals(player.level().dimension()) || skip.test(w.pos())
                    || !w.pos().closerThan(at, KnownStock.RANGE)) {
                continue;
            }
            ContainerCache.Entry known = ContainerCache.at(w.pos());
            if ((known == null || room(known)) && (best == null || w.pos().distSqr(at) < best.pos().distSqr(at))) {
                best = w;
            }
        }
        if (best != null) {
            return new JobSpec.Place(best.name(), best.pos(), best.dim());
        }
        ContainerCache.Entry e = nearest(player, skip, k -> room(k) && !player.level().getBlockState(k.pos()).is(Blocks.TRAPPED_CHEST));
        return e == null ? null : place(e);
    }

    /** Blocks around the player searched for a chest nobody has opened yet, when "the chest" is all that was said. */
    private static final int NEAR = 32;

    /**
     * What "the chest" means for a put or take: the one looked at, else one known to hold {@code items} (or have room),
     * else the nearest in sight of the game. Jello Legit only uses chests the player has opened or looks at. Null: none.
     */
    public static JobSpec.@Nullable Place pick(boolean take, List<String> items) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return null;
        }
        LookTarget look = JelloAi.get().lookTarget(NEAR);
        if (look != null && look.block() != null && chest(mc.level.getBlockState(look.block()))) {
            return at(player, look.block());
        }
        Predicate<ItemStack> want = s -> items.isEmpty() || items.contains(Bag.id(s));
        boolean legit = JelloAi.get().legit();
        // Putting away: the chest beside the player before a remembered one far off. Taking: one known to have it first.
        BlockPos near = legit ? null : unopened(player, !take);
        if (take) {
            ContainerCache.Entry e = holding(player, want, p -> false);
            return e != null ? place(e) : near == null ? null : at(player, near);
        }
        return near != null ? at(player, near) : withRoom(player, p -> false);
    }

    /** The nearest loaded chest, barrel or shulker box that isn't known; {@code room}: or known to have a slot free. */
    private static @Nullable BlockPos unopened(LocalPlayer player, boolean room) {
        BlockPos at = player.blockPosition();
        BlockPos best = null;
        for (int cx = at.getX() - NEAR >> 4; cx <= at.getX() + NEAR >> 4; cx++) {
            for (int cz = at.getZ() - NEAR >> 4; cz <= at.getZ() + NEAR >> 4; cz++) {
                if (!player.level().hasChunk(cx, cz)) {
                    continue;
                }
                for (BlockPos p : player.level().getChunk(cx, cz).getBlockEntities().keySet()) {
                    BlockState state = player.level().getBlockState(p);
                    if (!p.closerThan(at, NEAR) || !chest(state) || state.is(Blocks.TRAPPED_CHEST)
                            || best != null && best.distSqr(at) <= p.distSqr(at)) {
                        continue;
                    }
                    ContainerCache.Entry known = ContainerCache.at(p);
                    if (known == null || room && room(known)) {
                        best = p;
                    }
                }
            }
        }
        return best;
    }

    private static boolean chest(BlockState state) {
        return state.getBlock() instanceof ChestBlock || state.getBlock() instanceof BarrelBlock || state.getBlock() instanceof ShulkerBoxBlock;
    }

    private static JobSpec.Place at(Player player, BlockPos pos) {
        ContainerCache.Entry known = ContainerCache.at(pos);
        return known != null ? place(known) : new JobSpec.Place(player.level().getBlockState(pos).getBlock().getName().getString(),
                pos.immutable(), player.level().dimension());
    }

    static JobSpec.Place place(ContainerCache.Entry e) {
        return new JobSpec.Place(KnownStock.name(e), e.pos(), e.dimension());
    }

    /** Storage (not a hopper or a furnace) with a slot free. */
    private static boolean room(ContainerCache.Entry e) {
        return e.size() >= 27 && e.items().size() < e.size();
    }

    private static ContainerCache.@Nullable Entry nearest(Player player, Predicate<BlockPos> skip, Predicate<ContainerCache.Entry> fits) {
        BlockPos at = player.blockPosition();
        ContainerCache.Entry best = null;
        for (ContainerCache.Entry e : ContainerCache.all()) {
            if (e.dimension().equals(player.level().dimension()) && e.pos().closerThan(at, KnownStock.RANGE) && !skip.test(e.pos())
                    && (best == null || e.pos().distSqr(at) < best.pos().distSqr(at)) && fits.test(e)) {
                best = e;
            }
        }
        return best;
    }
}
