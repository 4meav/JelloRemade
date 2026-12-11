package com.mentalfrostbyte.jello.module.impl.world.farming;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What AutoFarm harvests, replants and bonemeals. Pure block-state rules, no player state.
 * <ul>
 *   <li>Age crops (wheat, carrots, potatoes, beetroots), nether wart, cocoa and pitcher crops are broken at their max
 *   age. A torchflower crop turns into the torchflower block at max age, so the torchflower is harvested when it sits
 *   on farmland (a planted crop), never a wild flower.</li>
 *   <li>Sweet berry bushes are used (right click) from age 2, which picks the berries and keeps the bush.</li>
 *   <li>Melons and pumpkins are broken only when an attached stem faces them; the stem stays.</li>
 *   <li>Sugar cane, cactus, bamboo and kelp are broken one block above the base, so the base regrows and everything
 *   above drops.</li>
 * </ul>
 */
final class Crops {
    enum Harvest {
        BREAK,
        USE
    }

    /** Planted crop block → the item that plants it, in the order empty farmland is sown when nothing was remembered. */
    static final Map<Block, Item> SEEDS = new LinkedHashMap<>();

    /** Blocks the whitelist treats as one entry (the crop, its grown form, its stem or its body). */
    private static final List<Set<Block>> ALIASES = List.of(
            Set.of(Blocks.TORCHFLOWER_CROP, Blocks.TORCHFLOWER),
            Set.of(Blocks.PITCHER_CROP, Blocks.PITCHER_PLANT),
            Set.of(Blocks.KELP, Blocks.KELP_PLANT),
            Set.of(Blocks.BAMBOO, Blocks.BAMBOO_SAPLING),
            Set.of(Blocks.MELON, Blocks.MELON_STEM, Blocks.ATTACHED_MELON_STEM),
            Set.of(Blocks.PUMPKIN, Blocks.PUMPKIN_STEM, Blocks.ATTACHED_PUMPKIN_STEM));

    /** Items that crops drop, for "Collect items". */
    static final Set<Item> DROPS = Set.of(Items.WHEAT, Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO, Items.POISONOUS_POTATO,
            Items.BEETROOT, Items.BEETROOT_SEEDS, Items.NETHER_WART, Items.COCOA_BEANS, Items.SWEET_BERRIES, Items.MELON_SLICE,
            Items.MELON, Items.PUMPKIN, Items.SUGAR_CANE, Items.CACTUS, Items.BAMBOO, Items.KELP, Items.TORCHFLOWER,
            Items.TORCHFLOWER_SEEDS, Items.PITCHER_PLANT, Items.PITCHER_POD);

    static {
        SEEDS.put(Blocks.WHEAT, Items.WHEAT_SEEDS);
        SEEDS.put(Blocks.CARROTS, Items.CARROT);
        SEEDS.put(Blocks.POTATOES, Items.POTATO);
        SEEDS.put(Blocks.BEETROOTS, Items.BEETROOT_SEEDS);
        SEEDS.put(Blocks.TORCHFLOWER_CROP, Items.TORCHFLOWER_SEEDS);
        SEEDS.put(Blocks.PITCHER_CROP, Items.PITCHER_POD);
        SEEDS.put(Blocks.NETHER_WART, Items.NETHER_WART);
        SEEDS.put(Blocks.COCOA, Items.COCOA_BEANS);
    }

    private Crops() {
    }

    /** The default whitelist: every crop AutoFarm knows. */
    static Block[] defaults() {
        return new Block[]{Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES, Blocks.BEETROOTS, Blocks.NETHER_WART, Blocks.COCOA,
                Blocks.SWEET_BERRY_BUSH, Blocks.TORCHFLOWER_CROP, Blocks.PITCHER_CROP, Blocks.MELON, Blocks.PUMPKIN,
                Blocks.SUGAR_CANE, Blocks.CACTUS, Blocks.BAMBOO, Blocks.KELP};
    }

    /** The block itself and the blocks the whitelist treats as the same entry. */
    static Set<Block> aliases(Block block) {
        for (Set<Block> group : ALIASES) {
            if (group.contains(block)) {
                return group;
            }
        }
        return Set.of(block);
    }

    /** Crop block a replant should produce for a harvested block (the torchflower grows back from its crop). */
    static Block cropOf(Block harvested) {
        return harvested == Blocks.TORCHFLOWER ? Blocks.TORCHFLOWER_CROP : harvested;
    }

    /** How to harvest the block at {@code pos}, or null when it is not a mature crop. */
    static @Nullable Harvest harvest(LevelReader level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CropBlock crop) {
            // Includes the torchflower crop, which never reaches its max age (it becomes Blocks.TORCHFLOWER).
            return crop.isMaxAge(state) ? Harvest.BREAK : null;
        } else if (block == Blocks.TORCHFLOWER) {
            return level.getBlockState(pos.below()).getBlock() instanceof FarmlandBlock ? Harvest.BREAK : null;
        } else if (block instanceof PitcherCropBlock) {
            return state.getValue(PitcherCropBlock.HALF) == DoubleBlockHalf.LOWER
                    && state.getValue(PitcherCropBlock.AGE) >= PitcherCropBlock.MAX_AGE ? Harvest.BREAK : null;
        } else if (block instanceof NetherWartBlock) {
            return state.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE ? Harvest.BREAK : null;
        } else if (block instanceof CocoaBlock) {
            return state.getValue(CocoaBlock.AGE) >= CocoaBlock.MAX_AGE ? Harvest.BREAK : null;
        } else if (block instanceof SweetBerryBushBlock) {
            return state.getValue(SweetBerryBushBlock.AGE) >= 2 ? Harvest.USE : null;
        } else if (block == Blocks.MELON || block == Blocks.PUMPKIN) {
            return hasAttachedStem(level, pos, block) ? Harvest.BREAK : null;
        }

        Block column = column(state);
        if (column != null && column(level.getBlockState(pos.below())) == column && column(level.getBlockState(pos.below(2))) != column) {
            return Harvest.BREAK;
        }
        return null;
    }

    /** True when a stem of {@code fruit}'s kind next to {@code pos} is attached to it (faces it). */
    private static boolean hasAttachedStem(LevelReader level, BlockPos pos, Block fruit) {
        Block stem = fruit == Blocks.MELON ? Blocks.ATTACHED_MELON_STEM : Blocks.ATTACHED_PUMPKIN_STEM;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState neighbour = level.getBlockState(pos.relative(side));
            if (neighbour.is(stem) && neighbour.getValue(AttachedStemBlock.FACING) == side.getOpposite()) {
                return true;
            }
        }
        return false;
    }

    /** Column plant family of a state (kelp and its body count as kelp), or null. */
    static @Nullable Block column(BlockState state) {
        if (state.is(Blocks.SUGAR_CANE) || state.is(Blocks.CACTUS) || state.is(Blocks.BAMBOO)) {
            return state.getBlock();
        }
        return state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT) ? Blocks.KELP : null;
    }

    /** Growing crops worth bone meal: age crops, pitcher crops, cocoa, sweet berries and stems that can still grow. */
    static boolean bonemealTarget(LevelReader level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        boolean crop = block instanceof CropBlock || block instanceof CocoaBlock || block instanceof SweetBerryBushBlock
                || block instanceof StemBlock
                || block instanceof PitcherCropBlock && state.getValue(PitcherCropBlock.HALF) == DoubleBlockHalf.LOWER;
        return crop && block instanceof BonemealableBlock bonemealable
                && bonemealable.isValidBonemealTarget(level, pos, state, BonemealSource.INTERACTION)
                && harvest(level, pos, state) == null;
    }
}
