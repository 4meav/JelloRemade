package com.mentalfrostbyte.jello.ai.world;

import java.util.concurrent.atomic.AtomicIntegerArray;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EndGatewayBlock;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.HoneyBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.SoulSandBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.WitherRoseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Block states to nav entries (plan 3.1). Each state is classified once, lazily, and cached by its state id; the
 * cache maps straight to the id in the one global {@link #TABLE}. Safe from any thread: classifying reads only the
 * state itself (collision shape against an empty world), never a live level.
 */
public final class NavBlocks {
    /** The one nav table every cache and dimension shares. */
    public static final NavTable TABLE = new NavTable();

    /** Nav id + 1 per state id; 0 = not classified yet. Volatile reads publish the table entry with the id. */
    private static volatile AtomicIntegerArray ids = new AtomicIntegerArray(0);

    private NavBlocks() {
    }

    /** Forgets every classification: tags come from the server, so a new world may classify differently. */
    public static synchronized void reset() {
        ids = new AtomicIntegerArray(0);
    }

    /** The nav id of a state in {@link #TABLE}. */
    public static int id(BlockState state) {
        int stateId = Block.getId(state);
        AtomicIntegerArray cache = ids;
        if (stateId >= cache.length()) {
            cache = grow(stateId);
        }
        int cached = cache.get(stateId);
        if (cached != 0) {
            return cached - 1;
        }
        int id = TABLE.intern(entry(state));
        cache.set(stateId, id + 1);
        return id;
    }

    private static synchronized AtomicIntegerArray grow(int stateId) {
        AtomicIntegerArray old = ids;
        if (stateId < old.length()) {
            return old;
        }
        AtomicIntegerArray grown = new AtomicIntegerArray(Math.max(stateId + 1, Block.BLOCK_STATE_REGISTRY.size()));
        for (int i = 0; i < old.length(); i++) {
            grown.set(i, old.get(i));
        }
        ids = grown;
        return grown;
    }

    /** A section's states as nav ids. Runs on the cache's worker, on a copy taken on the client thread. */
    public static NavSection section(PalettedContainer<BlockState> states) {
        byte[] out = new byte[4096];
        BlockState last = null;
        int lastId = 0;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = states.get(x, y, z);
                    if (state != last) {
                        last = state;
                        lastId = id(state);
                    }
                    out[NavSection.index(x, y, z)] = (byte) lastId;
                }
            }
        }
        return NavSection.of(out);
    }

    /** Classifies one state. */
    public static int entry(BlockState state) {
        int entry = classify(state);
        // Only for whole floors, where a fall could be landed in poured water: few distinct entries more.
        return Nav.shape(entry) == Nav.SHAPE_FULL && !Nav.has(entry, Nav.F_LOW_STEP)
                && state.getBlock() instanceof LiquidBlockContainer ? Nav.soaking(entry) : entry;
    }

    private static int classify(BlockState state) {
        if (state.isAir()) {
            return Nav.AIR;
        }
        Block block = state.getBlock();
        int flags = 0;
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            // Anything that is not lava swims like water (tags first, for modded fluids).
            if (fluid.is(FluidTags.LAVA) || fluid.getType() == Fluids.LAVA) {
                flags |= Nav.F_LAVA;
            } else {
                flags |= Nav.F_WATER;
            }
            if (fluid.isSource()) {
                flags |= Nav.F_SOURCE;
            }
        }
        if (state.canBeReplaced()) {
            flags |= Nav.F_REPLACEABLE;
        }
        if (block instanceof BaseFireBlock) {
            flags |= Nav.F_FIRE;
        }
        if (block instanceof CactusBlock || block instanceof SweetBerryBushBlock || block instanceof MagmaBlock
                || block instanceof PowderSnowBlock || block instanceof WitherRoseBlock || block instanceof CampfireBlock) {
            flags |= Nav.F_AVOID;
        }
        if (block instanceof FallingBlock) {
            flags |= Nav.F_FALLS;
        }
        if (block instanceof SoulSandBlock || block instanceof HoneyBlock || block instanceof WebBlock
                || block == Blocks.BUBBLE_COLUMN) {
            flags |= Nav.F_SLOW;
        }
        float hardness = state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (state.hasBlockEntity() || hardness < 0 || block instanceof BedBlock || block instanceof NetherPortalBlock
                || block instanceof EndPortalBlock || block instanceof EndGatewayBlock) {
            flags |= Nav.F_NEVER_BREAK;
        }

        int shape;
        if (block == Blocks.SCAFFOLDING) {
            shape = Nav.SHAPE_SCAFFOLD;
            flags |= Nav.F_CLIMB;
        } else if (state.is(BlockTags.CLIMBABLE) || block instanceof LadderBlock || block instanceof VineBlock) {
            shape = Nav.SHAPE_LADDER;
            flags |= Nav.F_CLIMB;
        } else if (block instanceof DoorBlock door && door.type().canOpenByHand()) {
            shape = door.isOpen(state) ? Nav.SHAPE_OPEN : Nav.SHAPE_DOOR;
            flags |= Nav.F_OPENABLE;
        } else if (block instanceof FenceGateBlock) {
            shape = state.getValue(FenceGateBlock.OPEN) ? Nav.SHAPE_OPEN : Nav.SHAPE_DOOR;
            flags |= Nav.F_OPENABLE;
        } else {
            shape = shapeOf(state);
            if (shape == Nav.SHAPE_FULL && state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                    .max(Direction.Axis.Y) <= 0.6) {
                flags |= Nav.F_LOW_STEP;
            }
        }

        // What is never broken (or walked through) needs no break data: fewer distinct entries, room in the table.
        if ((flags & (Nav.F_NEVER_BREAK | Nav.F_WATER | Nav.F_LAVA)) != 0
                || shape == Nav.SHAPE_OPEN && (flags & Nav.F_SLOW) == 0) {
            return Nav.entry(shape, flags, -1, Nav.TOOL_NONE, false, 0);
        }
        if (Nav.bucket(hardness) == 0) {
            return Nav.entry(shape, flags, 0, Nav.TOOL_NONE, false, 0);
        }
        int tool = Nav.TOOL_NONE;
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
            tool = Nav.TOOL_PICKAXE;
        } else if (state.is(BlockTags.MINEABLE_WITH_AXE)) {
            tool = Nav.TOOL_AXE;
        } else if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
            tool = Nav.TOOL_SHOVEL;
        } else if (state.is(BlockTags.MINEABLE_WITH_HOE)) {
            tool = Nav.TOOL_HOE;
        } else if (block == Blocks.COBWEB) {
            tool = Nav.TOOL_SWORD;
        }
        int tier = state.is(BlockTags.NEEDS_DIAMOND_TOOL) ? 3
                : state.is(BlockTags.NEEDS_IRON_TOOL) ? 2
                : state.is(BlockTags.NEEDS_STONE_TOOL) ? 1 : 0;
        return Nav.entry(shape, flags, hardness, tool, state.requiresCorrectToolForDrops(), tier);
    }

    /** Shape from the collision box: none is open, above a block is tall, a full footprint is a floor. */
    private static int shapeOf(BlockState state) {
        VoxelShape collision = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (collision.isEmpty()) {
            return Nav.SHAPE_OPEN;
        }
        AABB box = collision.bounds();
        if (box.maxY > 1.0) {
            return Nav.SHAPE_TALL;
        }
        boolean footprint = box.minX <= 0.0625 && box.maxX >= 0.9375 && box.minZ <= 0.0625 && box.maxZ >= 0.9375;
        if (!footprint) {
            return Nav.SHAPE_PARTIAL;
        }
        if (box.maxY <= 0.2 && box.minY <= 0.0) {
            // Carpets, low snow, closed bottom trapdoors: walked through like air, the floor is the block below.
            return Nav.SHAPE_OPEN;
        }
        return Nav.SHAPE_FULL;
    }
}
