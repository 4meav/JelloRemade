package com.mentalfrostbyte.jello.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A schematic seen through one revision of its {@link Placement}: what should be at each world position. States are
 * already mirrored and rotated, and cells outside the visible layers, outside the volume or structure void answer
 * {@code null} ("don't care"). Immutable; build a new one when {@link #isCurrent()} turns false.
 */
public final class PlacementView {
    private final Schematic schematic;
    private final Placement placement;
    private final int revision;
    private final PlacementTransform transform;
    private final BlockState[] palette;
    private final int layerMin;
    private final int layerMax;
    private final BlockPos min;
    private final BlockPos max;
    private long visibleBlocks = -1L;
    private long @Nullable [] counts;

    public PlacementView(Schematic schematic, Placement placement) {
        this.schematic = schematic;
        this.placement = placement;
        this.revision = placement.revision();
        this.transform = placement.transform();
        this.palette = new BlockState[schematic.palette().size()];
        for (int i = 0; i < this.palette.length; i++) {
            this.palette[i] = this.transform.apply(schematic.palette().get(i));
        }
        int top = schematic.sizeY() - 1;
        this.layerMin = Math.min(placement.layerMin(), top);
        this.layerMax = Math.max(this.layerMin, Math.min(placement.layerMax(), top));
        BlockPos[] box = this.transform.worldBox(schematic.minX(), schematic.minY() + this.layerMin, schematic.minZ(),
                schematic.sizeX(), this.layerMax - this.layerMin + 1, schematic.sizeZ());
        this.min = box[0];
        this.max = box[1];
    }

    public Schematic schematic() {
        return this.schematic;
    }

    public Placement placement() {
        return this.placement;
    }

    public PlacementTransform transform() {
        return this.transform;
    }

    /** False once the placement changed after this view was made. */
    public boolean isCurrent() {
        return this.placement.revision() == this.revision;
    }

    /** First visible layer (0 = the schematic's bottom), clamped to the schematic. */
    public int layerMin() {
        return this.layerMin;
    }

    /** Last visible layer, inclusive, clamped to the schematic. */
    public int layerMax() {
        return this.layerMax;
    }

    /** Minimum world corner of the visible layers. */
    public BlockPos min() {
        return this.min;
    }

    /** Maximum world corner of the visible layers (inclusive). */
    public BlockPos max() {
        return this.max;
    }

    public boolean inBox(int x, int y, int z) {
        return x >= this.min.getX() && y >= this.min.getY() && z >= this.min.getZ()
                && x <= this.max.getX() && y <= this.max.getY() && z <= this.max.getZ();
    }

    /** Palette index at a world position, or -1 when the position is not part of the visible schematic. */
    public int paletteIndexAt(int x, int y, int z) {
        if (!this.inBox(x, y, z)) {
            return -1;
        }
        int lx = this.transform.localX(x, z);
        int ly = y - this.placement.origin().getY();
        int lz = this.transform.localZ(x, z);
        if (!this.schematic.contains(lx, ly, lz)) {
            return -1;
        }
        int index = this.schematic.paletteIndex(lx, ly, lz);
        return Schematic.isIgnored(this.palette[index]) ? -1 : index;
    }

    /** The wanted state at a world position (transformed), or null for "not part of the schematic". */
    public @Nullable BlockState desiredAt(int x, int y, int z) {
        int index = this.paletteIndexAt(x, y, z);
        return index < 0 ? null : this.palette[index];
    }

    public @Nullable BlockState desiredAt(BlockPos pos) {
        return this.desiredAt(pos.getX(), pos.getY(), pos.getZ());
    }

    /** A palette entry, mirrored and rotated. */
    public BlockState state(int paletteIndex) {
        return this.palette[paletteIndex];
    }

    public int paletteSize() {
        return this.palette.length;
    }

    /** Non-air, non-void cells in the visible layers (counted once, on first call). */
    public long visibleBlockCount() {
        if (this.visibleBlocks < 0L) {
            if (this.layerMin == 0 && this.layerMax == this.schematic.sizeY() - 1) {
                this.visibleBlocks = this.schematic.blockCount();
            } else {
                long[] counts = this.paletteCounts();
                long total = 0L;
                for (int i = 0; i < counts.length; i++) {
                    if (!Schematic.isAirOrIgnored(this.palette[i])) {
                        total += counts[i];
                    }
                }
                this.visibleBlocks = total;
            }
        }
        return this.visibleBlocks;
    }

    /** How many cells of each palette entry the visible layers hold (counted once; do not modify). */
    public long[] paletteCounts() {
        if (this.counts == null) {
            this.counts = this.countPalette();
        }
        return this.counts;
    }

    private long[] countPalette() {
        long[] counts = new long[this.palette.length];
        if (this.layerMin == 0 && this.layerMax == this.schematic.sizeY() - 1) {
            for (int i = 0; i < counts.length; i++) {
                counts[i] = this.schematic.paletteCount(i);
            }
            return counts;
        }
        Schematic s = this.schematic;
        for (int layer = this.layerMin; layer <= this.layerMax; layer++) {
            int y = s.minY() + layer;
            for (int z = s.minZ(); z < s.minZ() + s.sizeZ(); z++) {
                for (int x = s.minX(); x < s.minX() + s.sizeX(); x++) {
                    counts[s.paletteIndex(x, y, z)]++;
                }
            }
        }
        return counts;
    }
}
