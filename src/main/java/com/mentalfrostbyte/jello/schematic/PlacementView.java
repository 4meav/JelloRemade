package com.mentalfrostbyte.jello.schematic;

import com.mentalfrostbyte.jello.pathing.BuildSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A schematic seen through one revision of its {@link Placement}: what should be at each world position. States are
 * already swapped ({@link Swaps}), mirrored and rotated, a {@link Repeat} is folded in (the row or grid reads as one
 * bigger schematic), and cells outside the visible layers, outside the volume, in the gaps between
 * copies or structure void answer
 * {@code null} ("don't care"). Immutable; build a new one when {@link #isCurrent()} turns false. It is the
 * {@link BuildSpec} that "Build with Baritone" hands to {@code PathingService.buildSchematic} (CR-SCHEM-1).
 */
public final class PlacementView implements BuildSpec {
    private final Schematic schematic;
    private final Placement placement;
    private final int revision;
    private final PlacementTransform transform;
    /** The file's palette as it stands here; with mirrored copies the same again as they have it. */
    private final BlockState[] palette;
    private final int layerMin;
    private final int layerMax;
    private final BlockPos min;
    private final BlockPos max;
    private final Repeat repeat;
    /** The box of the placement itself, before repeating; and from one copy to the next, per axis. */
    private final BlockPos firstMin;
    private final BlockPos firstMax;
    private final Vec3i step;
    /** What a mirrored copy is flipped along, or null without any. */
    private final Direction.@Nullable Axis mirror;
    private long visibleBlocks = -1L;
    private long @Nullable [] counts;
    private @Nullable List<BoundingBox> boxes;

    public PlacementView(Schematic schematic, Placement placement) {
        this.schematic = schematic;
        this.placement = placement;
        this.revision = placement.revision();
        this.transform = placement.transform();
        int top = schematic.sizeY() - 1;
        this.layerMin = Math.min(placement.layerMin(), top);
        this.layerMax = Math.max(this.layerMin, Math.min(placement.layerMax(), top));
        BlockPos[] box = this.transform.worldBox(schematic.minX(), schematic.minY() + this.layerMin, schematic.minZ(),
                schematic.sizeX(), this.layerMax - this.layerMin + 1, schematic.sizeZ());
        this.firstMin = box[0];
        this.firstMax = box[1];
        int sizeX = this.firstMax.getX() - this.firstMin.getX() + 1;
        int sizeZ = this.firstMax.getZ() - this.firstMin.getZ() + 1;
        // The file may have grown since the row was made: one copy then, rather than a box no scan gets through.
        Repeat wanted = placement.repeat();
        this.repeat = wanted.refusal(sizeX, schematic.sizeY(), sizeZ) == null ? wanted : Repeat.NONE;
        this.mirror = this.repeat.mirrorAxis();
        int entries = schematic.palette().size();
        this.palette = new BlockState[this.mirror == null ? entries : entries * 2];
        for (int i = 0; i < entries; i++) {
            this.palette[i] = this.transform.apply(placement.swaps().apply(schematic.palette().get(i)));
            if (this.mirror != null) {
                this.palette[entries + i] = PlacementTransform.mirror(this.palette[i], this.mirror == Direction.Axis.X ? Mirror.FRONT_BACK : Mirror.LEFT_RIGHT);
            }
        }
        // Whole copies stand on each other, whatever layers show.
        this.step = new Vec3i(this.repeat.step(Direction.Axis.X, sizeX), this.repeat.step(Direction.Axis.Y, schematic.sizeY()),
                this.repeat.step(Direction.Axis.Z, sizeZ));
        BlockPos last = new BlockPos(this.step.getX() * (this.repeat.times(Direction.Axis.X) - 1), this.step.getY() * (this.repeat.times(Direction.Axis.Y) - 1),
                this.step.getZ() * (this.repeat.times(Direction.Axis.Z) - 1));
        this.min = this.firstMin.offset(Math.min(0, last.getX()), Math.min(0, last.getY()), Math.min(0, last.getZ()));
        this.max = this.firstMax.offset(Math.max(0, last.getX()), Math.max(0, last.getY()), Math.max(0, last.getZ()));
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

    /** How often it stands here ({@link Repeat#NONE} for once). */
    public Repeat repeat() {
        return this.repeat;
    }

    /** Where each copy is, as an offset from the first one: just zero without a repeat. */
    public List<Vec3i> copies() {
        if (this.repeat.isNone()) {
            return List.of(Vec3i.ZERO);
        }
        List<Vec3i> out = new ArrayList<>();
        for (int y = 0; y < this.repeat.times(Direction.Axis.Y); y++) {
            for (int z = 0; z < this.repeat.times(Direction.Axis.Z); z++) {
                for (int x = 0; x < this.repeat.times(Direction.Axis.X); x++) {
                    out.add(new Vec3i(this.step.getX() * x, this.step.getY() * y, this.step.getZ() * z));
                }
            }
        }
        return out;
    }

    /** The visible box of each copy in the order they are built, one after the other: the lowest first. Do not modify. */
    public List<BoundingBox> boxes() {
        if (this.boxes == null) {
            this.boxes = this.copies().stream().sorted(Comparator.comparingInt(Vec3i::getY))
                    .map(at -> BoundingBox.fromCorners(this.firstMin.offset(at), this.firstMax.offset(at))).toList();
        }
        return this.boxes;
    }

    /** Whether the copy {@code offset} away from the first one ({@link #copies()}) is its mirror image. */
    public boolean mirrored(Vec3i offset) {
        return this.mirror != null && odd(times(offset.getX(), this.step.getX()) + times(offset.getY(), this.step.getY())
                + times(offset.getZ(), this.step.getZ()));
    }

    private static int times(int offset, int step) {
        return step == 0 ? 0 : offset / step;
    }

    private static boolean odd(int copies) {
        return (copies & 1) != 0;
    }

    /** Minimum world corner of the first copy's visible layers. */
    public BlockPos firstMin() {
        return this.firstMin;
    }

    /** Maximum world corner of the first copy's visible layers (inclusive). */
    public BlockPos firstMax() {
        return this.firstMax;
    }

    /** Minimum world corner of the visible layers, every copy in it. */
    @Override
    public BlockPos min() {
        return this.min;
    }

    /** Maximum world corner of the visible layers (inclusive). */
    public BlockPos max() {
        return this.max;
    }

    /** Size of the visible layers' world box. */
    @Override
    public Vec3i size() {
        return new Vec3i(this.max.getX() - this.min.getX() + 1, this.max.getY() - this.min.getY() + 1, this.max.getZ() - this.min.getZ() + 1);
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
        boolean flipped = false;
        if (this.repeat != Repeat.NONE) {
            flipped = this.mirror != null && odd(copy(x, this.firstMin.getX(), this.firstMax.getX(), this.step.getX())
                    + copy(y, this.firstMin.getY(), this.firstMax.getY(), this.step.getY())
                    + copy(z, this.firstMin.getZ(), this.firstMax.getZ(), this.step.getZ()));
            x = fold(x, this.firstMin.getX(), this.firstMax.getX(), this.step.getX());
            y = fold(y, this.firstMin.getY(), this.firstMax.getY(), this.step.getY());
            z = fold(z, this.firstMin.getZ(), this.firstMax.getZ(), this.step.getZ());
            if (x > this.firstMax.getX() || y > this.firstMax.getY() || z > this.firstMax.getZ()
                    || x < this.firstMin.getX() || y < this.firstMin.getY() || z < this.firstMin.getZ()) {
                return -1; // between two copies
            }
            if (flipped && this.mirror == Direction.Axis.X) {
                x = this.firstMin.getX() + this.firstMax.getX() - x;
            } else if (flipped) {
                z = this.firstMin.getZ() + this.firstMax.getZ() - z;
            }
        }
        int lx = this.transform.localX(x, z);
        int ly = y - this.placement.origin().getY();
        int lz = this.transform.localZ(x, z);
        if (!this.schematic.contains(lx, ly, lz)) {
            return -1;
        }
        int index = this.schematic.paletteIndex(lx, ly, lz) + (flipped ? this.palette.length / 2 : 0);
        return Schematic.isIgnored(this.palette[index]) ? -1 : index;
    }

    /** A coordinate inside the row moved back by whole copies: into the first one, or into the gap after it. */
    private static int fold(int at, int min, int max, int step) {
        return step > 0 ? min + (at - min) % step : step < 0 ? max - (max - at) % -step : at;
    }

    /** Which copy along one axis {@link #fold} moves {@code at} back from. */
    private static int copy(int at, int min, int max, int step) {
        return step > 0 ? (at - min) / step : step < 0 ? (max - at) / -step : 0;
    }

    /** The wanted state at a world position (transformed), or null for "not part of the schematic". */
    @Override
    public @Nullable BlockState desiredAt(int x, int y, int z) {
        int index = this.paletteIndexAt(x, y, z);
        return index < 0 ? null : this.palette[index];
    }

    public @Nullable BlockState desiredAt(BlockPos pos) {
        return this.desiredAt(pos.getX(), pos.getY(), pos.getZ());
    }

    /** What {@link #paletteIndexAt} points at, mirrored and rotated; not the file's own palette when copies are mirrored. */
    public BlockState state(int paletteIndex) {
        return this.palette[paletteIndex];
    }

    public int paletteSize() {
        return this.palette.length;
    }

    /** Non-air, non-void cells in the visible layers of every copy (counted once, on first call). */
    public long visibleBlockCount() {
        if (this.visibleBlocks < 0L) {
            if (this.layerMin == 0 && this.layerMax == this.schematic.sizeY() - 1) {
                this.visibleBlocks = this.schematic.blockCount() * this.repeat.copies();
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

    /** How many cells of each palette entry the visible layers of every copy hold (counted once; do not modify). */
    public long[] paletteCounts() {
        if (this.counts == null) {
            long[] one = this.countPalette();
            int flipped = this.repeat.mirroredCopies();
            this.counts = new long[this.palette.length];
            for (int i = 0; i < one.length; i++) {
                this.counts[i] = one[i] * (this.repeat.copies() - flipped);
                if (flipped > 0) {
                    this.counts[one.length + i] = one[i] * flipped;
                }
            }
        }
        return this.counts;
    }

    private long[] countPalette() {
        long[] counts = new long[this.schematic.palette().size()];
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
