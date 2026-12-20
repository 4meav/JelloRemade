package com.mentalfrostbyte.jello.ai.farm;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Watches a farm the player works by hand (board f07: "marks the ripe crops and the row to take, and you harvest",
 * CR-B5-AI-FARM-GUIDE): which crops are ripe, which row to take next, and which spots wait to be planted back. It only
 * ever looks at blocks; what changes is the player's doing.
 */
public final class FarmGuide {
    /** Blocks looked at per tick. */
    private static final int PER_TICK = 16_384;
    /** A row may miss this many crops in a line and still be one row. */
    private static final int GAP = 2;
    /** This much nearer another ripe crop must be before the row changes: the player works somewhere else. */
    private static final double ELSEWHERE = 5;
    /** Ticks without a change before crops the player hasn't seen stop keeping the round open. */
    static final int HIDDEN_WAIT = 600;

    /** A grown crop, and the block it grows on. */
    private record Ripe(FarmCrops.Harvest harvest, @Nullable Block soil) {
    }

    /** A spot to plant back, and the block it grows on. */
    private record Spot(FarmCrops.Replant replant, Block soil) {
    }

    private final Set<JobSpec.Crop> wanted;
    private final JobSpec.Farm farm;
    private final BlockPos low;
    private final BlockPos high;

    private final Map<BlockPos, Ripe> ripe = new LinkedHashMap<>();
    private final Map<BlockPos, Spot> bare = new LinkedHashMap<>();
    private final List<BlockPos> row = new ArrayList<>();
    private final Map<JobSpec.Crop, Integer> byCrop = new EnumMap<>(JobSpec.Crop.class);
    private final Set<BlockPos> found = new HashSet<>();
    private int harvested;
    private int replanted;
    private int round = 1;
    private double waitTicks = -1;
    private JobSpec.@Nullable Crop waitCrop;
    private boolean settled;
    private int quiet;

    /** The look under way. */
    private final Map<BlockPos, FarmCrops.Harvest> seenRipe = new LinkedHashMap<>();
    private int x;
    private int z;
    private double soonest;
    private JobSpec.@Nullable Crop soonestCrop;
    private boolean unchanged;
    /** Part of the farm isn't loaded. */
    private boolean away;
    /** A crop the player hasn't seen (Jello Legit). */
    private boolean hidden;

    public FarmGuide(JobSpec.Farm farm) {
        this.farm = farm;
        this.wanted = Set.copyOf(farm.crops());
        this.low = BlockPos.min(farm.corner1(), farm.corner2());
        this.high = BlockPos.max(farm.corner1(), farm.corner2());
        this.restart();
    }

    private void restart() {
        this.seenRipe.clear();
        this.x = this.low.getX();
        this.z = this.low.getZ();
        this.soonest = Double.MAX_VALUE;
        this.soonestCrop = null;
        this.unchanged = true;
        this.away = false;
        this.hidden = false;
    }

    private void changed() {
        this.unchanged = false;
        this.settled = false;
        this.quiet = 0;
    }

    /**
     * One tick: what the player did to the marked blocks, then the next slice of the farm.
     *
     * @param loaded whether a block's chunk is there (one that isn't reads as air)
     * @param seen   Jello Legit: the blocks the player has seen; null for all
     */
    public void tick(Function<BlockPos, BlockState> at, Predicate<BlockPos> loaded, FarmScan.@Nullable Seen seen) {
        this.quiet++;
        this.follow(at, loaded);
        this.look(at, loaded, seen);
    }

    private void follow(Function<BlockPos, BlockState> at, Predicate<BlockPos> loaded) {
        for (var it = this.ripe.values().iterator(); it.hasNext(); ) {
            Ripe r = it.next();
            FarmCrops.Harvest h = r.harvest();
            if (!loaded.test(h.pos()) || FarmCrops.harvest(at, h.pos(), this.wanted) != null) {
                continue;
            }
            it.remove();
            this.changed();
            if (h.replant() != null && r.soil() != null) {
                if (at.apply(h.replant().click()).getBlock() != r.soil()) {
                    // Trampled, not harvested.
                    this.found.remove(h.pos());
                    continue;
                }
                this.bare.put(h.pos(), new Spot(h.replant(), r.soil()));
            }
            this.harvested++;
            this.byCrop.merge(h.crop(), 1, Integer::sum);
        }
        for (var it = this.bare.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!loaded.test(e.getKey())) {
                continue;
            }
            boolean planted = !at.apply(e.getKey()).isAir();
            if (planted || at.apply(e.getValue().replant().click()).getBlock() != e.getValue().soil()) {
                // Planted back, or nothing can grow there any more (trampled).
                it.remove();
                this.changed();
                this.replanted += planted ? 1 : 0;
            }
        }
    }

    private void look(Function<BlockPos, BlockState> at, Predicate<BlockPos> loaded, FarmScan.@Nullable Seen seen) {
        int height = this.high.getY() - this.low.getY() + 1;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int budget = Math.max(1, PER_TICK / height); budget > 0 && this.x <= this.high.getX(); budget--) {
            boolean here = loaded.test(p.set(this.x, this.low.getY(), this.z));
            this.away |= !here;
            for (int y = this.low.getY(); here && y <= this.high.getY(); y++) {
                p.set(this.x, y, this.z);
                BlockState state = at.apply(p);
                JobSpec.Crop plant = state.isAir() ? null : FarmCrops.plantOf(state);
                if (plant == null || !this.farm.farms(plant)) {
                    continue;
                }
                if (seen != null && !seen.seen(this.x, y, this.z)) {
                    this.hidden = true;
                    continue;
                }
                BlockPos crop = p.immutable();
                FarmCrops.Harvest h = FarmCrops.harvest(at, crop, this.wanted);
                if (h != null) {
                    this.seenRipe.put(crop, h);
                } else {
                    double t = FarmCrops.ticksToGrown(at, crop);
                    if (t > 0 && t < this.soonest) {
                        this.soonest = t;
                        this.soonestCrop = plant;
                    }
                }
            }
            if (++this.z > this.high.getZ()) {
                this.z = this.low.getZ();
                this.x++;
            }
        }
        if (this.x > this.high.getX()) {
            this.looked(at);
        }
    }

    /** The whole farm was looked at once more. */
    private void looked(Function<BlockPos, BlockState> at) {
        if (this.settled && !this.seenRipe.isEmpty()) {
            // Grown back since there was nothing left to do: a new round.
            this.round++;
            this.found.clear();
        }
        for (FarmCrops.Harvest h : this.seenRipe.values()) {
            if (FarmCrops.harvest(at, h.pos(), this.wanted) != null) {
                this.ripe.putIfAbsent(h.pos(), new Ripe(h, h.replant() == null ? null : at.apply(h.replant().click()).getBlock()));
                this.found.add(h.pos());
            }
        }
        this.waitTicks = this.soonest == Double.MAX_VALUE ? -1 : this.soonest;
        this.waitCrop = this.soonestCrop;
        this.settled = this.unchanged && this.ripe.isEmpty() && !this.away && (!this.hidden || this.quiet >= HIDDEN_WAIT);
        this.restart();
    }

    // ---- what to mark ----

    /** The ripe crops, at most {@code max}: the row to take first, from the end it starts at, then the nearest. */
    public List<BlockPos> ripe(BlockPos from, int max) {
        List<BlockPos> out = new ArrayList<>(this.row(from));
        List<BlockPos> rest = new ArrayList<>(this.ripe.keySet());
        rest.removeAll(new HashSet<>(out));
        rest.sort(Comparator.comparingDouble(p -> p.distSqr(from)));
        out.addAll(rest);
        return List.copyOf(out.subList(0, Math.min(max, out.size())));
    }

    /**
     * The row to take: the longest straight line of ripe crops through the one nearest to the player, from the end
     * nearer to them. It stays the same row while they work along it.
     */
    public List<BlockPos> row(BlockPos from) {
        this.row.removeIf(p -> !this.ripe.containsKey(p));
        BlockPos nearest = null;
        for (BlockPos p : this.ripe.keySet()) {
            if (nearest == null || p.distSqr(from) < nearest.distSqr(from)) {
                nearest = p;
            }
        }
        if (nearest == null) {
            return List.of();
        }
        double here = this.row.stream().mapToDouble(p -> Math.sqrt(p.distSqr(from))).min().orElse(Double.MAX_VALUE);
        if (here - Math.sqrt(nearest.distSqr(from)) > ELSEWHERE) {
            List<BlockPos> along = this.line(nearest, 1, 0);
            List<BlockPos> across = this.line(nearest, 0, 1);
            List<BlockPos> line = along.size() >= across.size() ? along : across;
            if (line.getLast().distSqr(from) < line.getFirst().distSqr(from)) {
                line = line.reversed();
            }
            this.row.clear();
            this.row.addAll(line);
        }
        return List.copyOf(this.row);
    }

    private List<BlockPos> line(BlockPos through, int dx, int dz) {
        List<BlockPos> out = new ArrayList<>(List.of(through));
        for (int dir = -1; dir <= 1; dir += 2) {
            int missed = 0;
            for (int i = 1; missed < GAP; i++) {
                BlockPos p = through.offset(dx * dir * i, 0, dz * dir * i);
                if (!this.ripe.containsKey(p)) {
                    missed++;
                    continue;
                }
                missed = 0;
                out.add(dir < 0 ? 0 : out.size(), p);
            }
        }
        return out;
    }

    /** The crop at a marked place, or null. */
    public JobSpec.@Nullable Crop cropAt(BlockPos pos) {
        Ripe r = this.ripe.get(pos);
        return r == null ? null : r.harvest().crop();
    }

    /** What waits to be planted back, in the order it was cut. */
    public List<FarmCrops.Replant> bare() {
        return this.bare.values().stream().map(Spot::replant).toList();
    }

    // ---- counts ----

    /**
     * A whole look since the last change found nothing ripe. Not while part of the farm is too far away to see, and only
     * after half a minute when it has crops the player hasn't seen.
     */
    public boolean settled() {
        return this.settled;
    }

    public boolean anyRipe() {
        return !this.ripe.isEmpty();
    }

    public int harvested() {
        return this.harvested;
    }

    public int replanted() {
        return this.replanted;
    }

    /** Ripe crops found this round. */
    public int found() {
        return this.found.size();
    }

    public int round() {
        return this.round;
    }

    public Map<JobSpec.Crop, Integer> byCrop() {
        return Map.copyOf(this.byCrop);
    }

    public double waitTicks() {
        return this.waitTicks;
    }

    public JobSpec.@Nullable Crop waitCrop() {
        return this.waitCrop;
    }
}
