package com.mentalfrostbyte.jello.ai.farm;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.Set;
import java.util.function.Function;

/**
 * What a Jello AI farm job ({@link JobSpec.Farm}) harvests and replants: block-state rules only, no player or world.
 * Only fully grown crops are harvested:
 * <ul>
 *   <li>wheat, carrots, potatoes and beetroot at their last age, broken and replanted on the farmland under them;</li>
 *   <li>nether wart at age 3, replanted on the soul sand; cocoa at age 2, replanted on the same side of the same log;</li>
 *   <li>sweet berries at age 3, picked with a right click (the bush stays);</li>
 *   <li>sugar cane three tall, broken one above its base (the base regrows, everything above drops);</li>
 *   <li>melons and pumpkins that an attached stem faces, broken (the stem stays).</li>
 * </ul>
 */
public final class FarmCrops {
    private FarmCrops() {
    }

    /** How a crop is harvested. */
    public enum Act {
        /** Break the block. */
        BREAK,
        /** Right click it (sweet berries). */
        USE
    }

    /**
     * A grown crop to harvest.
     *
     * @param pos     the block to break or use
     * @param replant what to plant after it breaks; null when it regrows by itself
     */
    public record Harvest(BlockPos pos, JobSpec.Crop crop, Act act, @Nullable Replant replant) {
    }

    /**
     * Planting {@code item} back where a crop was: a right click on {@code face} of {@code click}.
     *
     * @param pos the crop's own block (air until planted)
     */
    public record Replant(BlockPos pos, JobSpec.Crop crop, Item item, BlockPos click, Direction face) {
    }

    /** The crop a block is, or null (stems and unattached melons count as nothing). */
    public static JobSpec.@Nullable Crop crop(BlockState state) {
        Block b = state.getBlock();
        if (b == Blocks.WHEAT) {
            return JobSpec.Crop.WHEAT;
        }
        if (b == Blocks.CARROTS) {
            return JobSpec.Crop.CARROTS;
        }
        if (b == Blocks.POTATOES) {
            return JobSpec.Crop.POTATOES;
        }
        if (b == Blocks.BEETROOTS) {
            return JobSpec.Crop.BEETROOT;
        }
        if (b == Blocks.NETHER_WART) {
            return JobSpec.Crop.NETHER_WART;
        }
        if (b == Blocks.SUGAR_CANE) {
            return JobSpec.Crop.SUGAR_CANE;
        }
        if (b == Blocks.MELON) {
            return JobSpec.Crop.MELON;
        }
        if (b == Blocks.PUMPKIN) {
            return JobSpec.Crop.PUMPKIN;
        }
        if (b == Blocks.COCOA) {
            return JobSpec.Crop.COCOA;
        }
        if (b == Blocks.SWEET_BERRY_BUSH) {
            return JobSpec.Crop.SWEET_BERRIES;
        }
        return null;
    }

    /**
     * What to do at {@code pos}: a harvest when a wanted crop there is fully grown, else null. A crop that isn't grown,
     * a sugar cane base and a melon no stem faces are never harvested.
     */
    public static @Nullable Harvest harvest(Function<BlockPos, BlockState> at, BlockPos pos, Set<JobSpec.Crop> wanted) {
        BlockState state = at.apply(pos);
        JobSpec.Crop crop = crop(state);
        if (crop == null || !wanted.isEmpty() && !wanted.contains(crop)) {
            return null;
        }
        Block b = state.getBlock();
        return switch (crop) {
            case WHEAT, CARROTS, POTATOES, BEETROOT -> b instanceof CropBlock c && c.isMaxAge(state)
                    && at.apply(pos.below()).is(Blocks.FARMLAND)
                    ? new Harvest(pos, crop, Act.BREAK, new Replant(pos, crop, seed(crop), pos.below(), Direction.UP)) : null;
            case NETHER_WART -> state.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE
                    && at.apply(pos.below()).is(Blocks.SOUL_SAND)
                    ? new Harvest(pos, crop, Act.BREAK, new Replant(pos, crop, seed(crop), pos.below(), Direction.UP)) : null;
            case COCOA -> {
                if (state.getValue(CocoaBlock.AGE) < CocoaBlock.MAX_AGE) {
                    yield null;
                }
                Direction toLog = state.getValue(CocoaBlock.FACING);
                yield new Harvest(pos, crop, Act.BREAK,
                        new Replant(pos, crop, seed(crop), pos.relative(toLog), toLog.getOpposite()));
            }
            case SWEET_BERRIES -> state.getValue(SweetBerryBushBlock.AGE) >= SweetBerryBushBlock.MAX_AGE
                    ? new Harvest(pos, crop, Act.USE, null) : null;
            case SUGAR_CANE -> {
                // The block one above the base, once the cane is three tall.
                boolean base = at.apply(pos.below()).is(Blocks.SUGAR_CANE) && !at.apply(pos.below(2)).is(Blocks.SUGAR_CANE);
                yield base && at.apply(pos.above()).is(Blocks.SUGAR_CANE) ? new Harvest(pos, crop, Act.BREAK, null) : null;
            }
            case MELON, PUMPKIN -> attachedStem(at, pos, crop) ? new Harvest(pos, crop, Act.BREAK, null) : null;
        };
    }

    private static boolean attachedStem(Function<BlockPos, BlockState> at, BlockPos fruit, JobSpec.Crop crop) {
        Block stem = crop == JobSpec.Crop.MELON ? Blocks.ATTACHED_MELON_STEM : Blocks.ATTACHED_PUMPKIN_STEM;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState s = at.apply(fruit.relative(side));
            if (s.is(stem) && s.getValue(AttachedStemBlock.FACING) == side.getOpposite()) {
                return true;
            }
        }
        return false;
    }

    /** What a crop is planted with. Sugar cane, melons, pumpkins and sweet berries aren't replanted. */
    public static Item seed(JobSpec.Crop crop) {
        return switch (crop) {
            case WHEAT -> Items.WHEAT_SEEDS;
            case CARROTS -> Items.CARROT;
            case POTATOES -> Items.POTATO;
            case BEETROOT -> Items.BEETROOT_SEEDS;
            case NETHER_WART -> Items.NETHER_WART;
            case COCOA -> Items.COCOA_BEANS;
            case SUGAR_CANE -> Items.SUGAR_CANE;
            case MELON -> Items.MELON_SEEDS;
            case PUMPKIN -> Items.PUMPKIN_SEEDS;
            case SWEET_BERRIES -> Items.SWEET_BERRIES;
        };
    }

    /**
     * A wanted crop (or a melon or pumpkin stem) at {@code state} that isn't grown yet, where bone meal helps. Nether
     * wart and sugar cane don't take bone meal.
     */
    public static boolean growing(BlockState state, Set<JobSpec.Crop> wanted) {
        Block b = state.getBlock();
        JobSpec.Crop crop = b == Blocks.MELON_STEM ? JobSpec.Crop.MELON : b == Blocks.PUMPKIN_STEM ? JobSpec.Crop.PUMPKIN : crop(state);
        if (crop == null || !wanted.isEmpty() && !wanted.contains(crop)) {
            return false;
        }
        return switch (crop) {
            case WHEAT, CARROTS, POTATOES, BEETROOT -> b instanceof CropBlock c && !c.isMaxAge(state);
            case COCOA -> state.getValue(CocoaBlock.AGE) < CocoaBlock.MAX_AGE;
            case SWEET_BERRIES -> state.getValue(SweetBerryBushBlock.AGE) < SweetBerryBushBlock.MAX_AGE;
            case MELON, PUMPKIN -> b instanceof StemBlock && state.getValue(StemBlock.AGE) < StemBlock.MAX_AGE;
            default -> false;
        };
    }

    /** Farmland: a fall onto it tramples it, so a farm's walks never drop onto it. */
    public static boolean soft(BlockState state) {
        return state.is(Blocks.FARMLAND);
    }

    /** A chest or barrel the harvest can go into. */
    public static boolean chest(BlockState state) {
        return state.is(Blocks.CHEST) || state.is(Blocks.TRAPPED_CHEST) || state.is(Blocks.BARREL);
    }

    /** What a farm yields (what goes into the chest); the seeds among it are kept back for replanting. */
    public static boolean yield(ItemStack stack) {
        return stack.is(Items.WHEAT) || stack.is(Items.WHEAT_SEEDS) || stack.is(Items.CARROT) || stack.is(Items.POTATO)
                || stack.is(Items.POISONOUS_POTATO) || stack.is(Items.BEETROOT) || stack.is(Items.BEETROOT_SEEDS)
                || stack.is(Items.NETHER_WART) || stack.is(Items.SUGAR_CANE) || stack.is(Items.MELON_SLICE)
                || stack.is(Items.MELON) || stack.is(Items.PUMPKIN) || stack.is(Items.COCOA_BEANS)
                || stack.is(Items.SWEET_BERRIES);
    }
}
