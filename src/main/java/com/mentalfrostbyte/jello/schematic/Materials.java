package com.mentalfrostbyte.jello.schematic;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The material list: which items a placement needs, how many are still missing in the world and how many the player
 * carries. Item counts follow the block: a double slab is two slabs, the upper half of a door or tall plant and the
 * head of a bed are free (placed with the other half), snow layers, candles, sea pickles, turtle eggs and petals count
 * their amount.
 */
public final class Materials {
    /** Count properties that one item adds to (clicked again to grow). */
    public static final IntegerProperty[] COUNT_PROPERTIES = {
            BlockStateProperties.LAYERS, BlockStateProperties.CANDLES, BlockStateProperties.PICKLES,
            BlockStateProperties.EGGS, BlockStateProperties.FLOWER_AMOUNT, BlockStateProperties.SEGMENT_AMOUNT
    };

    public enum Status { ENOUGH, SOME, NONE }

    /**
     * @param need  items still needed for blocks that are missing or wrong in the world (all of them when unknown)
     * @param total items the visible layers need in all
     * @param have  items in the player's inventory (main, hotbar, offhand)
     */
    public record Entry(Item item, long need, long total, int have) {
        public Status status(boolean infinite) {
            if (infinite || this.have >= this.need) {
                return Status.ENOUGH;
            }
            return this.have > 0 ? Status.SOME : Status.NONE;
        }
    }

    private Materials() {
    }

    /** The item that places this state, or null for states no item places (air, fire, portals, piston heads). */
    public static @Nullable Item itemFor(BlockState state) {
        if (Schematic.isAirOrIgnored(state)) {
            return null;
        }
        if (state.is(Blocks.WATER)) {
            return Items.WATER_BUCKET;
        }
        if (state.is(Blocks.LAVA)) {
            return Items.LAVA_BUCKET;
        }
        Item item = state.getBlock().asItem();
        return item == Items.AIR ? null : item;
    }

    /** How many {@link #itemFor} items this state takes (0 for halves placed by the other half). */
    public static int itemCount(BlockState state) {
        if (itemFor(state) == null) {
            return 0;
        }
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return 0;
        }
        if (state.hasProperty(BlockStateProperties.BED_PART) && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
            return 0;
        }
        if (state.hasProperty(BlockStateProperties.SLAB_TYPE) && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) {
            return 2;
        }
        for (IntegerProperty property : COUNT_PROPERTIES) {
            if (state.hasProperty(property)) {
                return state.getValue(property);
            }
        }
        return 1;
    }

    /**
     * Material list for a view, biggest need first.
     *
     * @param remaining missing-or-wrong cells per palette index from a progress scan, or null to use the totals
     */
    public static List<Entry> compute(PlacementView view, long @Nullable [] remaining, @Nullable Player player) {
        long[] totals = view.paletteCounts();
        Map<Item, long[]> byItem = new LinkedHashMap<>();
        for (int i = 0; i < totals.length; i++) {
            BlockState state = view.state(i);
            Item item = itemFor(state);
            int per = itemCount(state);
            if (item == null || per == 0 || totals[i] == 0L) {
                continue;
            }
            long[] sums = byItem.computeIfAbsent(item, key -> new long[2]);
            sums[0] += (remaining != null && i < remaining.length ? remaining[i] : totals[i]) * per;
            sums[1] += totals[i] * per;
        }
        List<Entry> entries = new ArrayList<>(byItem.size());
        for (Map.Entry<Item, long[]> e : byItem.entrySet()) {
            entries.add(new Entry(e.getKey(), e.getValue()[0], e.getValue()[1], player == null ? 0 : countInInventory(player, e.getKey())));
        }
        entries.sort(Comparator.comparingLong(Entry::need).reversed().thenComparing(Comparator.comparingLong(Entry::total).reversed()));
        return entries;
    }

    /** Items of this kind in the main inventory, hotbar and offhand. */
    public static int countInInventory(Player player, Item item) {
        int count = 0;
        for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }
        ItemStack offhand = player.getOffhandItem();
        if (offhand.is(item)) {
            count += offhand.getCount();
        }
        return count;
    }
}
