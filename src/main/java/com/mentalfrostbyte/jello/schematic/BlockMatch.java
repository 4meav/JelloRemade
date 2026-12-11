package com.mentalfrostbyte.jello.schematic;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * When a block in the world counts as "built": the same block, with the same value for every property the player
 * decides when placing (facing, axis, half, slab type, hinge, attach face, rotation, counts ...). Properties the world
 * keeps updating (fence and wall connections, stair shape, power, waterlogging, leaf distance) are ignored, so a
 * finished build never looks wrong because a neighbour changed them.
 */
public final class BlockMatch {
    /** Set by the placement itself (player rotation, clicked face, click height, repeated clicks). */
    public static final Set<Property<?>> PLACEMENT_PROPERTIES = identitySet(
            BlockStateProperties.FACING, BlockStateProperties.FACING_HOPPER, BlockStateProperties.HORIZONTAL_FACING,
            BlockStateProperties.AXIS, BlockStateProperties.HORIZONTAL_AXIS, BlockStateProperties.HALF,
            BlockStateProperties.DOUBLE_BLOCK_HALF, BlockStateProperties.SLAB_TYPE, BlockStateProperties.DOOR_HINGE,
            BlockStateProperties.ATTACH_FACE, BlockStateProperties.BELL_ATTACHMENT, BlockStateProperties.BED_PART,
            BlockStateProperties.ORIENTATION, BlockStateProperties.HANGING, BlockStateProperties.VERTICAL_DIRECTION,
            BlockStateProperties.ROTATION_16, BlockStateProperties.LAYERS, BlockStateProperties.CANDLES,
            BlockStateProperties.PICKLES, BlockStateProperties.EGGS, BlockStateProperties.FLOWER_AMOUNT,
            BlockStateProperties.SEGMENT_AMOUNT);

    private BlockMatch() {
    }

    private static Set<Property<?>> identitySet(Property<?>... properties) {
        Set<Property<?>> set = Collections.newSetFromMap(new IdentityHashMap<>());
        Collections.addAll(set, properties);
        return Collections.unmodifiableSet(set);
    }

    /** True when {@code world} counts as {@code desired} built. Desired air matches only air. */
    public static boolean matches(BlockState world, BlockState desired) {
        if (world == desired) {
            return true;
        }
        if (desired.isAir()) {
            return world.isAir();
        }
        if (world.getBlock() != desired.getBlock()) {
            return false;
        }
        for (Property<?> property : desired.getProperties()) {
            if (PLACEMENT_PROPERTIES.contains(property) && !world.getValue(property).equals(desired.getValue(property))) {
                return false;
            }
        }
        return true;
    }

    /**
     * True when clicking {@code world} again moves it toward {@code desired}: a single slab that should be double, or
     * fewer candles, pickles, layers, eggs or petals than wanted.
     */
    public static boolean grows(BlockState world, BlockState desired) {
        if (world.getBlock() != desired.getBlock()) {
            return false;
        }
        if (desired.hasProperty(BlockStateProperties.SLAB_TYPE)) {
            return desired.getValue(BlockStateProperties.SLAB_TYPE) == net.minecraft.world.level.block.state.properties.SlabType.DOUBLE
                    && world.getValue(BlockStateProperties.SLAB_TYPE) != net.minecraft.world.level.block.state.properties.SlabType.DOUBLE;
        }
        IntegerProperty count = countProperty(desired);
        return count != null && world.getValue(count) < desired.getValue(count);
    }

    /** The count property ({@link Materials#COUNT_PROPERTIES}) of a block, or null. */
    public static IntegerProperty countProperty(BlockState state) {
        for (IntegerProperty property : Materials.COUNT_PROPERTIES) {
            if (state.hasProperty(property)) {
                return property;
            }
        }
        return null;
    }
}
