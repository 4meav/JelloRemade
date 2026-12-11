package com.mentalfrostbyte.jello.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Compares a placement with the world a slice at a time (a budget of cells per tick), so big schematics never stall a
 * frame. Each finished pass publishes a {@link BuildProgress} and the per-palette "still to place" counts the material
 * list uses; the next pass starts at once. Client thread only.
 */
public final class ProgressTracker {
    private @Nullable PlacementView view;
    private long cursor;
    private long total;
    private long correct;
    private long missing;
    private long wrong;
    private long extra;
    private long unloaded;
    private long[] remaining = new long[0];
    private BuildProgress published = BuildProgress.EMPTY;
    private long @Nullable [] publishedRemaining;
    private int passes;

    /** Forgets everything (placement changed or was cleared). */
    public void reset(@Nullable PlacementView view) {
        this.view = view;
        this.cursor = 0L;
        this.clearCounters();
        this.published = BuildProgress.EMPTY;
        this.publishedRemaining = null;
        this.passes = 0;
    }

    private void clearCounters() {
        this.total = 0L;
        this.correct = 0L;
        this.missing = 0L;
        this.wrong = 0L;
        this.extra = 0L;
        this.unloaded = 0L;
        this.remaining = new long[this.view == null ? 0 : this.view.paletteSize()];
    }

    public @Nullable PlacementView view() {
        return this.view;
    }

    /** Scans up to {@code budget} cells of {@code view} (resetting first if it is a different view). */
    public void tick(Level level, PlacementView view, int budget) {
        if (view != this.view) {
            this.reset(view);
        }
        BlockPos min = view.min();
        BlockPos max = view.max();
        long sizeX = max.getX() - min.getX() + 1L;
        long sizeZ = max.getZ() - min.getZ() + 1L;
        long layer = sizeX * sizeZ;
        long volume = layer * (max.getY() - min.getY() + 1L);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int n = 0; n < budget; n++) {
            if (this.cursor >= volume) {
                this.publish(true);
                this.cursor = 0L;
                this.clearCounters();
                return;
            }
            long dy = this.cursor / layer;
            long rest = this.cursor - dy * layer;
            long dz = rest / sizeX;
            long dx = rest - dz * sizeX;
            this.cursor++;
            int x = (int) (min.getX() + dx);
            int y = (int) (min.getY() + dy);
            int z = (int) (min.getZ() + dz);
            int index = view.paletteIndexAt(x, y, z);
            if (index < 0) {
                continue;
            }
            BlockState desired = view.state(index);
            boolean loaded = level.hasChunk(x >> 4, z >> 4);
            if (desired.isAir()) {
                if (loaded && !level.getBlockState(pos.set(x, y, z)).isAir()) {
                    this.extra++;
                }
                continue;
            }
            this.total++;
            if (!loaded) {
                this.unloaded++;
                this.remaining[index]++;
                continue;
            }
            BlockState world = level.getBlockState(pos.set(x, y, z));
            if (BlockMatch.matches(world, desired)) {
                this.correct++;
            } else {
                this.remaining[index]++;
                if (world.isAir() || world.canBeReplaced()) {
                    this.missing++;
                } else {
                    this.wrong++;
                }
            }
        }
        if (this.passes == 0) {
            this.publish(false);
        }
    }

    private void publish(boolean complete) {
        if (complete) {
            this.passes++;
        }
        this.published = new BuildProgress(this.total, this.correct, this.missing, this.wrong, this.extra, this.unloaded, complete || this.passes > 0);
        this.publishedRemaining = this.remaining.clone();
    }

    /** The last finished pass, or the running first pass. */
    public BuildProgress progress() {
        return this.published;
    }

    /** Cells still to place per palette index from the last pass, or null before any. */
    public long @Nullable [] remaining() {
        return this.passes > 0 ? this.publishedRemaining : null;
    }

    /** Full passes finished for the current view. */
    public int passes() {
        return this.passes;
    }
}
