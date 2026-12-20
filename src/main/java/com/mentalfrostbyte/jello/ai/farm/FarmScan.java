package com.mentalfrostbyte.jello.ai.farm;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.world.McNavWorld;
import com.mentalfrostbyte.jello.ai.world.SeenMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * What a farm box holds, for the Farm setup screen (board f02, CR-B5-AI-FARM): one look over the loaded blocks, on the
 * calling thread. It is cheap enough to run when the screen opens (a 33 × 9 × 33 "around me" box is about 10,000 block
 * reads). In Jello Legit it counts only crops and chests the player has seen, as the job does.
 *
 * @param counts    ripe and growing counts for each crop found, in {@link JobSpec.Crop} order
 * @param farmland  farmland blocks in the box
 * @param chests    chests and barrels in the box, nearest to the player first
 * @param waitTicks about how many ticks until the soonest growing crop is grown ({@link FarmCrops#ticksToGrown}), -1
 *                  when none is growing
 * @param waitCrop  which crop that is, or null
 */
public record FarmScan(Map<JobSpec.Crop, Counts> counts, int farmland, List<BlockPos> chests, double waitTicks,
                       JobSpec.@Nullable Crop waitCrop) {
    public static final FarmScan EMPTY = new FarmScan(Map.of(), 0, List.of(), -1, null);

    /** One crop's numbers: grown (ready to harvest) and still growing. */
    public record Counts(int ripe, int growing) {
        public int total() {
            return this.ripe + this.growing;
        }
    }

    /** The nearest chest or barrel, or null when there is none. */
    public @Nullable BlockPos nearestChest() {
        return this.chests.isEmpty() ? null : this.chests.getFirst();
    }

    /** Ripe crops of every kind. */
    public int ripe() {
        return this.counts.values().stream().mapToInt(Counts::ripe).sum();
    }

    /** Growing crops of every kind. */
    public int growing() {
        return this.counts.values().stream().mapToInt(Counts::growing).sum();
    }

    /** The box between two corners, in the world the player is in now. */
    public static FarmScan of(BlockPos corner1, BlockPos corner2) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return EMPTY;
        }
        SeenMap seen = JelloAi.get().legit() ? McNavWorld.get().seen() : null;
        BlockPos from = mc.player != null ? mc.player.blockPosition() : corner1;
        return of(level::getBlockState, corner1, corner2, from, seen != null ? seen::seen : null);
    }

    /** "Around me": the box {@link JobSpec.Farm#around} would farm. */
    public static FarmScan around(BlockPos centre, int radius) {
        JobSpec.Farm box = JobSpec.Farm.around(centre, radius, List.of(), false, null, false, false, "");
        return of(box.corner1(), box.corner2());
    }

    /** A box of a given world, nearest chest to {@code from}; {@code seen} null counts everything. */
    public static FarmScan of(Function<BlockPos, BlockState> at, BlockPos corner1, BlockPos corner2, BlockPos from,
                              @Nullable Seen seen) {
        int x0 = Math.min(corner1.getX(), corner2.getX());
        int y0 = Math.min(corner1.getY(), corner2.getY());
        int z0 = Math.min(corner1.getZ(), corner2.getZ());
        int x1 = Math.max(corner1.getX(), corner2.getX());
        int y1 = Math.max(corner1.getY(), corner2.getY());
        int z1 = Math.max(corner1.getZ(), corner2.getZ());
        int[] ripe = new int[JobSpec.Crop.values().length];
        int[] growing = new int[ripe.length];
        int farmland = 0;
        List<BlockPos> chests = new ArrayList<>();
        double wait = Double.MAX_VALUE;
        JobSpec.Crop waitCrop = null;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int y = y0; y <= y1; y++) {
                    p.set(x, y, z);
                    BlockState state = at.apply(p);
                    if (state.isAir()) {
                        continue;
                    }
                    if (FarmCrops.soft(state)) {
                        farmland++;
                        continue;
                    }
                    if (seen != null && !seen.seen(x, y, z)) {
                        continue;
                    }
                    if (FarmCrops.chest(state)) {
                        chests.add(p.immutable());
                        continue;
                    }
                    JobSpec.Crop plant = FarmCrops.plantOf(state);
                    if (plant == null) {
                        continue;
                    }
                    BlockPos here = p.immutable();
                    FarmCrops.Harvest h = FarmCrops.harvest(at, here, Set.of());
                    if (h != null) {
                        ripe[h.crop().ordinal()]++;
                    } else if (FarmCrops.growing(state, Set.of()) || FarmCrops.ticksToGrown(at, here) > 0) {
                        growing[plant.ordinal()]++;
                        double t = FarmCrops.ticksToGrown(at, here);
                        if (t > 0 && t < wait) {
                            wait = t;
                            waitCrop = plant;
                        }
                    }
                }
            }
        }
        Map<JobSpec.Crop, Counts> counts = new EnumMap<>(JobSpec.Crop.class);
        for (JobSpec.Crop c : JobSpec.Crop.values()) {
            if (ripe[c.ordinal()] + growing[c.ordinal()] > 0) {
                counts.put(c, new Counts(ripe[c.ordinal()], growing[c.ordinal()]));
            }
        }
        chests.sort(Comparator.comparingDouble(c -> c.distSqr(from)));
        return new FarmScan(Collections.unmodifiableMap(counts), farmland, List.copyOf(chests),
                wait == Double.MAX_VALUE ? -1 : wait, waitCrop);
    }

    /** The ripe crops a farm job would cut, nearest to {@code from} first, at most {@code max} (its preview's marks). */
    public static List<BlockPos> ripe(JobSpec.Farm farm, BlockPos from, int max) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return List.of();
        }
        SeenMap seen = JelloAi.get().legit() ? McNavWorld.get().seen() : null;
        Set<JobSpec.Crop> wanted = Set.copyOf(farm.crops());
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(farm.corner1(), farm.corner2())) {
            if (FarmCrops.harvest(level::getBlockState, p, wanted) != null && (seen == null || seen.seen(p.getX(), p.getY(), p.getZ()))) {
                out.add(p.immutable());
            }
        }
        out.sort(Comparator.comparingDouble(p -> p.distSqr(from)));
        return List.copyOf(out.subList(0, Math.min(max, out.size())));
    }

    /** Whether the player has seen a block (Jello Legit). */
    @FunctionalInterface
    public interface Seen {
        boolean seen(int x, int y, int z);
    }
}
