package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.BreakTime;
import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Set;

/**
 * Which slot to use (plan 3.5 ToolPicker): the best tool by break speed (Fortune first on ores when asked, never one
 * at the durability floor), throwaway blocks for bridges, pillars and seals, and food. Jello Legit looks in the hotbar
 * only; Jello mode in the whole inventory (moving an item from there needs {@link InvOps}). Indexes are inventory
 * indexes: 0-8 hotbar, 9-35 main. Client thread only.
 */
public final class ToolPicker {
    /** Cheap full blocks Jello AI may place and leave behind. */
    static final Set<String> THROWAWAY = Set.of("cobblestone", "cobbled_deepslate", "dirt", "coarse_dirt",
            "netherrack", "stone", "deepslate", "andesite", "diorite", "granite", "tuff", "blackstone", "end_stone");
    /** Food that hurts, poisons or teleports. */
    static final Set<String> BAD_FOOD = Set.of("rotten_flesh", "spider_eye", "poisonous_potato", "pufferfish",
            "chorus_fruit", "suspicious_stew");

    private ToolPicker() {
    }

    public static int slots(boolean hotbarOnly) {
        return hotbarOnly ? Inventory.getSelectionSize() : Inventory.INVENTORY_SIZE;
    }

    /** A water bucket, the hotbar first; or -1. */
    public static int waterBucket(Inventory inventory, boolean hotbarOnly) {
        for (int slot = 0; slot < slots(hotbarOnly); slot++) {
            if (inventory.getItem(slot).is(Items.WATER_BUCKET)) {
                return slot;
            }
        }
        return -1;
    }

    /** A boat or raft, the hotbar first; or -1. One with a chest stays: it would spill. */
    public static int boat(Inventory inventory, boolean hotbarOnly) {
        for (int slot = 0; slot < slots(hotbarOnly); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(ItemTags.BOATS) && !stack.is(ItemTags.CHEST_BOATS)) {
                return slot;
            }
        }
        return -1;
    }

    /** True when {@code stack} has more than {@code floor} uses left (or does not wear). */
    public static boolean usable(ItemStack stack, int floor) {
        return !stack.isDamageableItem() || ItemModuleUtil.remainingDurability(stack) > floor;
    }

    /** Stone, ore and the like: without a pickaxe it takes forever and drops nothing. */
    public static boolean needsPickaxe(BlockState state) {
        return state.requiresCorrectToolForDrops() && state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE);
    }

    /** Safe to eat: fills, and does nothing bad. */
    public static boolean eatable(ItemStack stack) {
        return !stack.isEmpty() && stack.get(DataComponents.FOOD) != null && !BAD_FOOD.contains(ItemModuleUtil.itemPath(stack))
                && !ItemModuleUtil.hasNegativeEffects(stack);
    }

    /** Break speeds per tool class for the planner, from what is carried and above the floor. */
    public static BreakTime breakTime(Inventory inventory, boolean hotbarOnly, int floor) {
        float[] speed = BreakTime.filled(1f);
        int[] tier = BreakTime.filledInt(-1);
        BlockState[] sample = {null, Blocks.STONE.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.DIRT.defaultBlockState(), Blocks.HAY_BLOCK.defaultBlockState(), Blocks.COBWEB.defaultBlockState()};
        for (int slot = 0; slot < slots(hotbarOnly); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || !usable(stack, floor)) {
                continue;
            }
            for (int tool = Nav.TOOL_PICKAXE; tool <= Nav.TOOL_SWORD; tool++) {
                float s = ItemModuleUtil.miningSpeed(stack, sample[tool]);
                if (s <= 1f) {
                    continue;
                }
                int t = tool == Nav.TOOL_PICKAXE ? pickaxeTier(stack) : 0;
                if (t > tier[tool] || t == tier[tool] && s > speed[tool]) {
                    speed[tool] = s;
                    tier[tool] = t;
                }
            }
        }
        return new BreakTime(speed, tier);
    }

    /** 0 wood or gold, 1 stone, 2 iron, 3 diamond and up; -1 when it is no pickaxe. */
    public static int pickaxeTier(ItemStack stack) {
        if (stack.isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState())) {
            return 3;
        }
        if (stack.isCorrectToolForDrops(Blocks.DIAMOND_ORE.defaultBlockState())) {
            return 2;
        }
        if (stack.isCorrectToolForDrops(Blocks.IRON_ORE.defaultBlockState())) {
            return 1;
        }
        return stack.isCorrectToolForDrops(Blocks.STONE.defaultBlockState()) ? 0 : -1;
    }

    /**
     * The best slot for breaking {@code state}: drops the block first, then Fortune when {@code fortune}, then speed;
     * the held item wins ties, then the hotbar. -1 when nothing beats bare hands.
     */
    public static int best(Inventory inventory, BlockState state, boolean hotbarOnly, int floor, boolean fortune) {
        int selected = inventory.getSelectedSlot();
        int best = -1;
        double bestScore = 1.0;
        for (int slot = 0; slot < slots(hotbarOnly); slot++) {
            double score = score(inventory.getItem(slot), state, floor, fortune);
            if (score < 0) {
                continue;
            }
            score += slot == selected ? 0.002 : slot < Inventory.getSelectionSize() ? 0.001 : 0;
            if (score > bestScore) {
                best = slot;
                bestScore = score;
            }
        }
        return best;
    }

    private static double score(ItemStack stack, BlockState state, int floor, boolean fortune) {
        if (stack.isEmpty() || !usable(stack, floor)) {
            return -1;
        }
        float speed = ItemModuleUtil.miningSpeed(stack, state);
        if (speed <= 1f) {
            return -1;
        }
        boolean harvests = !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state);
        double score = speed;
        if (harvests && state.requiresCorrectToolForDrops()) {
            score += 10_000;
        }
        if (harvests && fortune && ItemModuleUtil.enchantLevel(stack, Enchantments.FORTUNE) > 0) {
            score += 1_000;
        }
        return score;
    }

    /** A hotbar slot that is safe to break with by hand (nothing that wears), or -1. */
    public static int hands(Inventory inventory) {
        int selected = inventory.getSelectedSlot();
        if (!inventory.getItem(selected).isDamageableItem()) {
            return selected;
        }
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (!inventory.getItem(slot).isDamageableItem()) {
                return slot;
            }
        }
        return -1;
    }

    public static boolean throwaway(ItemStack stack) {
        return !stack.isEmpty() && THROWAWAY.contains(ItemModuleUtil.itemPath(stack));
    }

    /** The throwaway slot with the most blocks, or -1. */
    public static int throwaway(Inventory inventory, boolean hotbarOnly) {
        int best = -1;
        int most = 0;
        for (int slot = 0; slot < slots(hotbarOnly); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (throwaway(stack) && stack.getCount() > most) {
                best = slot;
                most = stack.getCount();
            }
        }
        return best;
    }

    /** Throwaway blocks carried (what the planner may place). */
    public static int throwaways(Inventory inventory, boolean hotbarOnly) {
        int total = 0;
        for (int slot = 0; slot < slots(hotbarOnly); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (throwaway(stack)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** The most filling safe food, or -1. */
    public static int food(Inventory inventory, boolean hotbarOnly) {
        int best = -1;
        int most = 0;
        for (int slot = 0; slot < slots(hotbarOnly); slot++) {
            ItemStack stack = inventory.getItem(slot);
            FoodProperties food = eatable(stack) ? stack.get(DataComponents.FOOD) : null;
            if (food == null) {
                continue;
            }
            if (food.nutrition() > most) {
                best = slot;
                most = food.nutrition();
            }
        }
        return best;
    }
}
