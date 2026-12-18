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

    /** The crop a block is or grows into: crops as {@link #crop}, and melon and pumpkin stems as MELON and PUMPKIN. */
    public static JobSpec.@Nullable Crop plantOf(BlockState state) {
        Block b = state.getBlock();
        return b == Blocks.MELON_STEM ? JobSpec.Crop.MELON : b == Blocks.PUMPKIN_STEM ? JobSpec.Crop.PUMPKIN : crop(state);
    }

    /** Ticks between random ticks of one block at the normal random tick speed (3 a section a tick). */
    public static final double RANDOM_TICK_EVERY = 4096.0 / 3;

    /**
     * About how many ticks until the crop at {@code pos} is grown, at the normal random tick speed: the stages it has
     * left over its chance to grow one on a random tick. For field crops and stems that chance comes from the farmland
     * around and the same crop beside it, as the game works it out; light is taken as enough. 0 when grown, -1 when it
     * is not a crop that grows here (a cane that isn't the top of its stack, an attached stem, anything else).
     */
    public static double ticksToGrown(Function<BlockPos, BlockState> at, BlockPos pos) {
        BlockState state = at.apply(pos);
        Block b = state.getBlock();
        double stages;
        double chance;
        if (b instanceof CropBlock c) {
            stages = c.getMaxAge() - c.getAge(state);
            chance = fieldChance(at, pos, b) * (b == Blocks.BEETROOTS ? 2.0 / 3 : 1);
        } else if (b == Blocks.MELON_STEM || b == Blocks.PUMPKIN_STEM) {
            // Its stages, then the fruit, each on the same chance.
            stages = StemBlock.MAX_AGE - state.getValue(StemBlock.AGE) + 1;
            chance = fieldChance(at, pos, b);
        } else if (b == Blocks.NETHER_WART) {
            stages = NetherWartBlock.MAX_AGE - state.getValue(NetherWartBlock.AGE);
            chance = 1.0 / 10;
        } else if (b == Blocks.COCOA) {
            stages = CocoaBlock.MAX_AGE - state.getValue(CocoaBlock.AGE);
            chance = 1.0 / 5;
        } else if (b == Blocks.SWEET_BERRY_BUSH) {
            stages = SweetBerryBushBlock.MAX_AGE - state.getValue(SweetBerryBushBlock.AGE);
            chance = 1.0 / 5;
        } else if (b == Blocks.SUGAR_CANE) {
            // Only the top of a stack grows: a block every 16 random ticks, up to three tall.
            if (!at.apply(pos.above()).isAir()) {
                return -1;
            }
            int height = 1;
            while (height < 3 && at.apply(pos.below(height)).is(Blocks.SUGAR_CANE)) {
                height++;
            }
            if (height >= 3) {
                return 0;
            }
            stages = (3 - height) * 16 - state.getValue(net.minecraft.world.level.block.SugarCaneBlock.AGE);
            chance = 1;
        } else {
            return -1;
        }
        return stages <= 0 ? 0 : RANDOM_TICK_EVERY * stages / chance;
    }

    /**
     * A field crop's or stem's chance to grow on a random tick: one in (25 / speed) + 1, the speed one plus the
     * farmland under it and around (3 when wet, 1 when dry; a quarter for the eight around), halved when the same crop
     * stands on both axes beside it or on a corner.
     */
    private static double fieldChance(Function<BlockPos, BlockState> at, BlockPos pos, Block crop) {
        float speed = 1;
        BlockPos below = pos.below();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockState soil = at.apply(below.offset(dx, 0, dz));
                float g = 0;
                if (soil.is(Blocks.FARMLAND)) {
                    g = soil.getValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE) > 0 ? 3 : 1;
                }
                if (dx != 0 || dz != 0) {
                    g /= 4;
                }
                speed += g;
            }
        }
        boolean eastWest = at.apply(pos.west()).is(crop) || at.apply(pos.east()).is(crop);
        boolean northSouth = at.apply(pos.north()).is(crop) || at.apply(pos.south()).is(crop);
        if (eastWest && northSouth) {
            speed /= 2;
        } else if (at.apply(pos.north().west()).is(crop) || at.apply(pos.north().east()).is(crop)
                || at.apply(pos.south().east()).is(crop) || at.apply(pos.south().west()).is(crop)) {
            speed /= 2;
        }
        return 1.0 / ((int) (25.0F / speed) + 1);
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
