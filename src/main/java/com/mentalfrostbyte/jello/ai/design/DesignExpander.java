package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.ai.design.Design.Problem;
import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicFormat;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns a {@link Design} into a {@link Schematic}: roofs face their ridge, doors, beds and tall plants come out whole,
 * and stairs, fences, panes and walls join up as the game joins them ({@link DesignJoins}). Closed-in air is air in the
 * schematic; everything else around the building is structure void, so the ground and trees outside it are left alone.
 */
public final class DesignExpander {
    /** Cells written, over all operations: a repeat of big boxes stops here. */
    private static final int MAX_WRITES = 400_000;

    /**
     * @param schematic the building, its lowest corner at 0 0 0; null when there are problems
     * @param min       that corner in the design's own coordinates (y 0 is the layer on the ground)
     * @param problems  why there is no schematic
     * @param leftOut   what had nothing to hold it and was left out
     */
    public record Result(@Nullable Schematic schematic, BlockPos min, List<Problem> problems, List<Problem> leftOut) {
        public Result {
            problems = List.copyOf(problems);
            leftOut = List.copyOf(leftOut);
        }
    }

    /** Where an operation's own coordinates go: moved by repeat, flipped by mirror. */
    private interface Frame {
        BlockPos pos(BlockPos pos);

        BlockState state(BlockState state);
    }

    private static final Frame PLAIN = new Frame() {
        @Override
        public BlockPos pos(BlockPos pos) {
            return pos;
        }

        @Override
        public BlockState state(BlockState state) {
            return state;
        }
    };

    private static final class TooMuch extends RuntimeException {
        TooMuch() {
            super(null, null, false, false);
        }
    }

    private final Map<BlockPos, BlockState> cells = new HashMap<>();
    private int writes;

    private DesignExpander() {
    }

    /** @param leaveOut leave out what has nothing to hold it, instead of calling it a problem */
    public static Result expand(Design design, boolean leaveOut) {
        DesignExpander e = new DesignExpander();
        try {
            e.draw(design.ops(), PLAIN);
        } catch (TooMuch t) {
            return failed(new Problem("", Problem.Kind.TOO_MANY, "", "too many blocks: at most " + Design.MAX_BLOCKS));
        }
        return e.finish(design.name(), leaveOut);
    }

    private static Result failed(Problem... problems) {
        return new Result(null, BlockPos.ZERO, List.of(problems), List.of());
    }

    // ---- Drawing -------------------------------------------------------------------------------------------------

    private void draw(List<Design.Op> ops, Frame frame) {
        for (Design.Op op : ops) {
            switch (op) {
                case Design.Box b -> this.box(b, frame);
                case Design.Line l -> this.line(l, frame);
                case Design.Roof r -> this.roof(r, frame);
                case Design.Steps s -> this.steps(s, frame);
                case Design.Repeat r -> {
                    for (int i = 0; i < r.times(); i++) {
                        BlockPos by = r.step().multiply(i);
                        this.draw(r.ops(), new Frame() {
                            @Override
                            public BlockPos pos(BlockPos pos) {
                                return frame.pos(pos.offset(by));
                            }

                            @Override
                            public BlockState state(BlockState state) {
                                return frame.state(state);
                            }
                        });
                    }
                }
                case Design.Mirrored m -> {
                    this.draw(m.ops(), frame);
                    this.draw(m.ops(), new Frame() {
                        @Override
                        public BlockPos pos(BlockPos pos) {
                            return frame.pos(m.x() ? new BlockPos(m.twice() - pos.getX(), pos.getY(), pos.getZ())
                                    : new BlockPos(pos.getX(), pos.getY(), m.twice() - pos.getZ()));
                        }

                        @Override
                        public BlockState state(BlockState state) {
                            return frame.state(state.mirror(m.x() ? Mirror.FRONT_BACK : Mirror.LEFT_RIGHT));
                        }
                    });
                }
            }
        }
    }

    /** One block, and the other half of a door, bed or tall plant with it. */
    private void put(int x, int y, int z, BlockState state, Frame frame) {
        BlockPos pos = new BlockPos(x, y, z);
        this.set(pos, state, frame);
        BlockPos other = otherHalf(pos, state);
        if (other != null) {
            this.set(other, half(state), frame);
        }
    }

    private void set(BlockPos pos, BlockState state, Frame frame) {
        if (++this.writes > MAX_WRITES) {
            throw new TooMuch();
        }
        this.cells.put(frame.pos(pos), frame.state(state));
    }

    /** Where the other half of a two-block thing is; null for everything else. */
    static @Nullable BlockPos otherHalf(BlockPos pos, BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        }
        if (state.hasProperty(BlockStateProperties.BED_PART)) {
            Direction head = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            return pos.relative(state.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT ? head : head.getOpposite());
        }
        return null;
    }

    private static BlockState half(BlockState state) {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) ? state.cycle(BlockStateProperties.DOUBLE_BLOCK_HALF)
                : state.cycle(BlockStateProperties.BED_PART);
    }

    private void box(Design.Box b, Frame frame) {
        BlockPos lo = b.min();
        BlockPos hi = b.max();
        for (int y = lo.getY(); y <= hi.getY(); y++) {
            for (int z = lo.getZ(); z <= hi.getZ(); z++) {
                for (int x = lo.getX(); x <= hi.getX(); x++) {
                    boolean side = x == lo.getX() || x == hi.getX() || z == lo.getZ() || z == hi.getZ();
                    boolean cap = y == lo.getY() || y == hi.getY();
                    if (b.part() == Design.Part.SOLID || side || cap && b.part() == Design.Part.HOLLOW) {
                        this.put(x, y, z, b.block(), frame);
                    }
                }
            }
        }
    }

    private void line(Design.Line l, Frame frame) {
        BlockPos d = l.to().subtract(l.from());
        int steps = Math.max(Math.abs(d.getX()), Math.max(Math.abs(d.getY()), Math.abs(d.getZ())));
        for (int i = 0; i <= steps; i++) {
            double t = steps == 0 ? 0 : (double) i / steps;
            this.put(l.from().getX() + (int) Math.round(d.getX() * t), l.from().getY() + (int) Math.round(d.getY() * t),
                    l.from().getZ() + (int) Math.round(d.getZ() * t), l.block(), frame);
        }
    }

    private void steps(Design.Steps s, Frame frame) {
        Direction right = s.climb().getClockWise();
        for (int i = 0; i < s.steps(); i++) {
            for (int w = 0; w < s.width(); w++) {
                BlockPos at = s.at().relative(s.climb(), i).relative(right, w);
                this.put(at.getX(), at.getY() + i, at.getZ(), facing(s.block(), s.climb()), frame);
                for (int below = 0; s.under() != null && below < i; below++) {
                    this.put(at.getX(), at.getY() + below, at.getZ(), s.under(), frame);
                }
            }
        }
    }

    /** Stairs whose high side is toward {@code up}; any other block as it is. */
    private static BlockState facing(BlockState block, Direction up) {
        return block.getBlock() instanceof StairBlock ? block.setValue(StairBlock.FACING, up) : block;
    }

    private void roof(Design.Roof r, Frame frame) {
        int over = r.overhang();
        int x0 = r.min().getX();
        int x1 = r.max().getX();
        int z0 = r.min().getZ();
        int z1 = r.max().getZ();
        int y = r.min().getY();
        if (r.style() == Design.RoofStyle.FLAT) {
            this.box(new Design.Box(Design.Part.SOLID, new BlockPos(x0 - over, y, z0 - over), new BlockPos(x1 + over, y, z1 + over), r.block()), frame);
            return;
        }
        // Layer 0 is on the walls; each layer of overhang goes one out and one down, each layer up goes one in.
        for (int i = -over; ; i++) {
            if (r.style() == Design.RoofStyle.GABLE) {
                int lo = (r.alongX() ? z0 : x0) + i;
                int hi = (r.alongX() ? z1 : x1) - i;
                if (lo > hi) {
                    return;
                }
                int from = (r.alongX() ? x0 : z0) - over;
                int to = (r.alongX() ? x1 : z1) + over;
                for (int along = from; along <= to; along++) {
                    this.slope(r, along, y + i, lo, lo == hi ? r.top() : facing(r.block(), r.alongX() ? Direction.SOUTH : Direction.EAST), frame);
                    if (lo != hi) {
                        this.slope(r, along, y + i, hi, facing(r.block(), r.alongX() ? Direction.NORTH : Direction.WEST), frame);
                    }
                }
                for (int across = lo + 1; r.gable() != null && i >= 0 && across < hi; across++) {
                    this.slope(r, from + over, y + i, across, r.gable(), frame);
                    this.slope(r, to - over, y + i, across, r.gable(), frame);
                }
            } else {
                int west = x0 + i;
                int east = x1 - i;
                int north = z0 + i;
                int south = z1 - i;
                if (west > east || north > south) {
                    return;
                }
                boolean ridge = west == east || north == south;
                for (int x = west; x <= east; x++) {
                    this.put(x, y + i, north, ridge ? r.top() : facing(r.block(), Direction.SOUTH), frame);
                    this.put(x, y + i, south, ridge ? r.top() : facing(r.block(), Direction.NORTH), frame);
                }
                for (int z = ridge ? north : north + 1; z <= (ridge ? south : south - 1); z++) {
                    this.put(west, y + i, z, ridge ? r.top() : facing(r.block(), Direction.EAST), frame);
                    this.put(east, y + i, z, ridge ? r.top() : facing(r.block(), Direction.WEST), frame);
                }
            }
        }
    }

    private void slope(Design.Roof r, int along, int y, int across, BlockState state, Frame frame) {
        this.put(r.alongX() ? along : across, y, r.alongX() ? across : along, state, frame);
    }

    // ---- The finished building -------------------------------------------------------------------------------------

    private Result finish(String name, boolean leaveOut) {
        List<Problem> problems = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> e : this.cells.entrySet()) {
            BlockPos other = otherHalf(e.getKey(), e.getValue());
            if (other != null && this.at(other) != half(e.getValue()) && problems.size() < 4) {
                problems.add(new Problem("", Problem.Kind.FORM, "", "the " + DesignBlocks.id(e.getValue()) + " at " + coords(e.getKey())
                        + " lost its other half at " + coords(other) + ": another operation put something there"));
            }
        }
        if (!problems.isEmpty()) {
            return new Result(null, BlockPos.ZERO, problems, List.of());
        }

        this.turnToWalls();
        List<Problem> leftOut = this.loose(leaveOut);
        if (!leaveOut && !leftOut.isEmpty()) {
            return new Result(null, BlockPos.ZERO, leftOut, List.of());
        }

        int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        int count = 0;
        for (Map.Entry<BlockPos, BlockState> e : this.cells.entrySet()) {
            if (e.getValue().isAir()) {
                continue;
            }
            count++;
            int[] at = {e.getKey().getX(), e.getKey().getY(), e.getKey().getZ()};
            for (int i = 0; i < 3; i++) {
                lo[i] = Math.min(lo[i], at[i]);
                hi[i] = Math.max(hi[i], at[i]);
            }
        }
        if (count == 0) {
            return failed(new Problem("", Problem.Kind.EMPTY, "", "the design has no blocks"));
        }
        int sx = hi[0] - lo[0] + 1;
        int sy = hi[1] - lo[1] + 1;
        int sz = hi[2] - lo[2] + 1;
        if (sx > Design.MAX_SIDE || sy > Design.MAX_SIDE || sz > Design.MAX_SIDE) {
            return failed(new Problem("", Problem.Kind.TOO_BIG, "", "the design is " + sx + " x " + sy + " x " + sz + " blocks (x, y, z); at most "
                    + Design.MAX_SIDE + " each"));
        }
        if (count > Design.MAX_BLOCKS) {
            return failed(new Problem("", Problem.Kind.TOO_MANY, "", "the design takes " + count + " blocks; at most " + Design.MAX_BLOCKS));
        }

        DesignJoins.join(this.cells);
        BlockPos min = new BlockPos(lo[0], lo[1], lo[2]);
        Set<BlockPos> outside = this.outside(min, new BlockPos(hi[0], hi[1], hi[2]));
        Schematic.Builder builder = new Schematic.Builder(name, SchematicFormat.SPONGE, 0, 0, 0, sx, sy, sz)
                .dataVersion(SharedConstants.getCurrentVersion().dataVersion().version());
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    BlockPos pos = min.offset(x, y, z);
                    BlockState state = this.cells.get(pos); // air here was asked for
                    builder.set(x, y, z, state != null ? state : outside.contains(pos) ? Blocks.STRUCTURE_VOID.defaultBlockState() : air);
                }
            }
        }
        return new Result(builder.build(), min, List.of(), leftOut);
    }

    private BlockState at(BlockPos pos) {
        return this.cells.getOrDefault(pos, Blocks.AIR.defaultBlockState());
    }

    private static String coords(BlockPos pos) {
        return "[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "]";
    }

    /**
     * Ladders, wall torches and lanterns that are next to a block that would hold them, but face another way, are turned to
     * it: a wrong facing must not cost the only way up. The rungs of a ladder turn together.
     */
    private void turnToWalls() {
        for (Map.Entry<BlockPos, BlockState> e : List.copyOf(this.cells.entrySet())) {
            BlockPos pos = e.getKey();
            BlockState state = this.at(pos);
            if (this.held(pos, state)) {
                continue;
            }
            if (state.getBlock() instanceof LanternBlock) {
                BlockState turned = state.cycle(LanternBlock.HANGING);
                if (this.held(pos, turned)) {
                    this.cells.put(pos, turned);
                }
            } else if (state.getBlock() instanceof LadderBlock
                    || state.getBlock() instanceof BaseTorchBlock && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                List<BlockPos> together = new ArrayList<>(List.of(pos));
                if (state.getBlock() instanceof LadderBlock) {
                    for (Direction way : new Direction[]{Direction.UP, Direction.DOWN}) {
                        for (BlockPos p = pos.relative(way); this.at(p) == state; p = p.relative(way)) {
                            together.add(p);
                        }
                    }
                }
                long most = together.stream().filter(p -> this.held(p, state)).count();
                BlockState best = state;
                for (Direction way : Direction.Plane.HORIZONTAL) {
                    BlockState turned = state.setValue(BlockStateProperties.HORIZONTAL_FACING, way);
                    long held = together.stream().filter(p -> this.held(p, turned)).count();
                    if (held > most) {
                        most = held;
                        best = turned;
                    }
                }
                for (BlockPos p : together) {
                    this.cells.put(p, best);
                }
            }
        }
    }

    /** Doors, torches, lanterns and ladders with nothing to hold them; taken out when {@code remove}. */
    private List<Problem> loose(boolean remove) {
        List<Problem> out = new ArrayList<>();
        boolean again = true;
        while (again) {
            again = false;
            for (Map.Entry<BlockPos, BlockState> e : List.copyOf(this.cells.entrySet())) {
                if (this.held(e.getKey(), e.getValue())) {
                    continue;
                }
                if (out.size() < 8) {
                    out.add(new Problem("", Problem.Kind.LOOSE, DesignBlocks.id(e.getValue()), "the " + DesignBlocks.id(e.getValue()) + " at "
                            + coords(e.getKey()) + " has nothing to hold it"));
                }
                if (remove) {
                    BlockPos other = otherHalf(e.getKey(), e.getValue());
                    this.cells.remove(e.getKey());
                    if (other != null) {
                        this.cells.remove(other);
                    }
                    again = true;
                }
            }
        }
        return out;
    }

    private boolean held(BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof DoorBlock) {
            return state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER || this.holds(pos, Direction.DOWN, SupportType.FULL);
        }
        if (state.getBlock() instanceof LadderBlock) {
            return this.holds(pos, state.getValue(LadderBlock.FACING).getOpposite(), SupportType.FULL);
        }
        if (state.getBlock() instanceof LanternBlock) {
            return this.holds(pos, state.getValue(LanternBlock.HANGING) ? Direction.UP : Direction.DOWN, SupportType.CENTER);
        }
        if (state.getBlock() instanceof BaseTorchBlock) {
            return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                    ? this.holds(pos, state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite(), SupportType.FULL)
                    : this.holds(pos, Direction.DOWN, SupportType.CENTER);
        }
        return true;
    }

    /** The block beside {@code pos} takes something on its near side; under y 0 is the ground. */
    private boolean holds(BlockPos pos, Direction toward, SupportType type) {
        return toward == Direction.DOWN && pos.getY() == 0 && !this.cells.containsKey(pos.below())
                || this.at(pos.relative(toward)).isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, toward.getOpposite(), type);
    }

    /** Air that is joined to the outside of the box, without going through a block. */
    private Set<BlockPos> outside(BlockPos min, BlockPos max) {
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> next = new ArrayDeque<>();
        BlockPos start = min.offset(-1, -1, -1);
        seen.add(start);
        next.add(start);
        while (!next.isEmpty()) {
            BlockPos at = next.poll();
            for (Direction d : Direction.values()) {
                BlockPos to = at.relative(d);
                if (to.getX() < min.getX() - 1 || to.getY() < min.getY() - 1 || to.getZ() < min.getZ() - 1
                        || to.getX() > max.getX() + 1 || to.getY() > max.getY() + 1 || to.getZ() > max.getZ() + 1
                        || !this.at(to).isAir() || !seen.add(to)) {
                    continue;
                }
                next.add(to);
            }
        }
        return seen;
    }
}
