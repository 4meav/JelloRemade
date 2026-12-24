package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.schematic.BlockMatch;
import com.mentalfrostbyte.jello.schematic.Materials;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongToIntFunction;

/**
 * A box to fill, put walls or a shell round, or swap blocks in ({@link JobSpec.Fill}, CR-B5-AI-FILL): what goes where is
 * settled once, from the blocks there when the job begins.
 */
final class FillPlan implements BuildPlan {
    /** The most blocks a box may have. */
    static final long MOST = 100_000L;
    /** Blocks looked at in a tick to see how far it is. */
    private static final int SCAN = 8_000;
    private static final short LEAVE = 0;
    private static final short AIR = 1;

    /** The world as the job begins. */
    interface Look {
        BlockState state(BlockPos pos);

        /** Not a container, bedrock or the like. */
        boolean breakable(BlockPos pos);
    }

    private final JobSpec.Fill fill;
    private final BlockPos min;
    private final BlockPos max;
    private final int sizeX;
    private final int sizeZ;
    /** For each block of the box {@link #LEAVE}, {@link #AIR}, or its place in {@link #states} from 2 on. */
    private final short[] cells;
    private final List<BlockState> states = new ArrayList<>();
    private final long total;
    private long correct;
    private long counting;
    private int next;
    private long scannedAt = Long.MIN_VALUE;

    FillPlan(JobSpec.Fill fill, Look look) {
        this.fill = fill;
        BlockPos a = fill.corner1();
        BlockPos b = fill.corner2();
        this.min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        this.max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        this.sizeX = fill.sizeX();
        this.sizeZ = fill.sizeZ();
        this.cells = new short[(int) fill.volume()];
        Block block = KnownBlocks.block(fill.block());
        Set<Block> from = new HashSet<>();
        fill.replace().forEach(id -> from.add(KnownBlocks.block(id)));
        long n = 0;
        for (BlockPos p : BlockPos.betweenClosed(this.min, this.max)) {
            BlockState want = block == null ? null : this.want(p, look.state(p), look.breakable(p), block.defaultBlockState(), from);
            this.cells[this.index(p.getX(), p.getY(), p.getZ())] = want == null ? LEAVE : want.isAir() ? AIR : this.number(want);
            n += want != null && !want.isAir() ? 1 : 0;
        }
        this.total = n;
    }

    /** The box as it is in the world now, or null while part of it isn't loaded. */
    static @Nullable FillPlan of(JobSpec.Fill fill, ClientLevel level, LongToIntFunction entry) {
        BlockPos a = fill.corner1();
        BlockPos b = fill.corner2();
        for (int cx = Math.min(a.getX(), b.getX()) >> 4; cx <= Math.max(a.getX(), b.getX()) >> 4; cx++) {
            for (int cz = Math.min(a.getZ(), b.getZ()) >> 4; cz <= Math.max(a.getZ(), b.getZ()) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    return null;
                }
            }
        }
        return new FillPlan(fill, new Look() {
            @Override
            public BlockState state(BlockPos pos) {
                return level.getBlockState(pos);
            }

            @Override
            public boolean breakable(BlockPos pos) {
                return Nav.breakable(entry.applyAsInt(Pos.pack(pos.getX(), pos.getY(), pos.getZ())));
            }
        });
    }

    private @Nullable BlockState want(BlockPos p, BlockState now, boolean breakable, BlockState block, Set<Block> from) {
        boolean solid = !now.isAir() && !now.canBeReplaced();
        if (this.fill.shape() == JobSpec.Fill.Shape.REPLACE) {
            return from.contains(now.getBlock()) && now.getBlock() != block.getBlock() && (breakable || !solid) ? like(now, block) : null;
        }
        boolean side = p.getX() == this.min.getX() || p.getX() == this.max.getX() || p.getZ() == this.min.getZ() || p.getZ() == this.max.getZ();
        boolean end = p.getY() == this.min.getY() || p.getY() == this.max.getY();
        if (switch (this.fill.shape()) {
            case WALLS -> !side;
            case SHELL -> !side && !end;
            default -> false;
        }) {
            return this.fill.clearInside() ? Blocks.AIR.defaultBlockState() : null;
        }
        if (solid && !BlockMatch.matches(now, block) && (!this.fill.swap() || !breakable)) {
            return now.getBlock() == block.getBlock() ? now : null; // the right block some other way round will do
        }
        return block;
    }

    /** {@code block}, facing and lying the way {@code old} did where it can. */
    static BlockState like(BlockState old, BlockState block) {
        BlockState out = block;
        for (Property<?> property : old.getProperties()) {
            out = copy(old, out, property);
        }
        return out;
    }

    private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> property) {
        return to.hasProperty(property) ? to.setValue(property, from.getValue(property)) : to;
    }

    /** {@code id} is a block an item places. */
    static boolean placeable(String id) {
        Block block = KnownBlocks.block(id);
        return block != null && Materials.itemFor(block.defaultBlockState()) instanceof BlockItem;
    }

    private short number(BlockState state) {
        int i = this.states.indexOf(state);
        if (i < 0) {
            i = this.states.size();
            this.states.add(state);
        }
        return (short) (i + 2);
    }

    private int index(int x, int y, int z) {
        return ((y - this.min.getY()) * this.sizeZ + z - this.min.getZ()) * this.sizeX + x - this.min.getX();
    }

    @Override
    public BlockPos min() {
        return this.min;
    }

    @Override
    public BlockPos max() {
        return this.max;
    }

    @Override
    public @Nullable BlockState desiredAt(int x, int y, int z) {
        if (x < this.min.getX() || y < this.min.getY() || z < this.min.getZ()
                || x > this.max.getX() || y > this.max.getY() || z > this.max.getZ()) {
            return null;
        }
        short cell = this.cells[this.index(x, y, z)];
        return cell == LEAVE ? null : cell == AIR ? Blocks.AIR.defaultBlockState() : this.states.get(cell - 2);
    }

    @Override
    public boolean clearsAir() {
        return true;
    }

    @Override
    public boolean oneByOne() {
        return this.fill.shape() == JobSpec.Fill.Shape.REPLACE;
    }

    @Override
    public boolean inside(int x, int y, int z) {
        return this.hollow() && x > this.min.getX() && x < this.max.getX() && z > this.min.getZ() && z < this.max.getZ()
                && y >= this.min.getY() && y <= this.max.getY();
    }

    @Override
    public boolean encloses(BlockPos pos) {
        return this.hollow() && (!this.inside(pos.getX(), pos.getY(), pos.getZ())
                || this.fill.shape() == JobSpec.Fill.Shape.SHELL && pos.getY() == this.max.getY());
    }

    private boolean hollow() {
        return this.fill.shape() == JobSpec.Fill.Shape.WALLS || this.fill.shape() == JobSpec.Fill.Shape.SHELL;
    }

    @Override
    public boolean chests() {
        return this.fill.chests();
    }

    @Override
    public long total() {
        return this.total;
    }

    /** Blocks already right; a big box is looked over a part each tick, and answers for the last time round. */
    @Override
    public long correct(ClientLevel level) {
        if (this.scannedAt != level.getGameTime()) {
            this.scannedAt = level.getGameTime();
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int n = Math.min(SCAN, this.cells.length); n > 0; n--) {
                int i = this.next++;
                short cell = this.cells[i];
                if (cell > AIR) {
                    at.set(this.min.getX() + i % this.sizeX, this.min.getY() + i / this.sizeX / this.sizeZ, this.min.getZ() + i / this.sizeX % this.sizeZ);
                    this.counting += BlockMatch.matches(level.getBlockState(at), this.states.get(cell - 2)) ? 1 : 0;
                }
                if (this.next == this.cells.length) {
                    this.next = 0;
                    this.correct = this.counting;
                    this.counting = 0;
                }
            }
        }
        return this.correct;
    }

    @Override
    public long need(ClientLevel level, Item item) {
        return this.states.isEmpty() || Materials.itemFor(this.states.getFirst()) != item ? 0
                : (this.total - this.correct(level)) * Math.max(1, Materials.itemCount(this.states.getFirst()));
    }

    /** Blocks still to place. */
    long toPlace(ClientLevel level) {
        long n = 0;
        for (BlockPos p : BlockPos.betweenClosed(this.min, this.max)) {
            BlockState want = this.desiredAt(p);
            n += want != null && !want.isAir() && !BlockMatch.matches(level.getBlockState(p), want) ? 1 : 0;
        }
        return n;
    }

    /** Blocks it takes out: in the way, or inside walls to be cleared. */
    long toBreak(ClientLevel level) {
        long n = 0;
        for (BlockPos p : BlockPos.betweenClosed(this.min, this.max)) {
            BlockState want = this.desiredAt(p);
            BlockState now = want == null ? null : level.getBlockState(p);
            n += now != null && !now.isAir() && !now.canBeReplaced() && !BlockMatch.matches(now, want) ? 1 : 0;
        }
        return n;
    }
}
