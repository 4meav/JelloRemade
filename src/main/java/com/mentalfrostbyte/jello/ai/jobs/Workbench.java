package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Crafting and smelting for goals (CR-B5-AI-GOAL): the recipes a goal needs, what to craft first for them, and the
 * clicks in an open crafting grid or furnace. Real clicks ({@link ItemModuleUtil#click}), so they work in any recipe
 * book state and on any server. Client thread.
 */
final class Workbench {
    /** What goes in a grid cell. */
    enum Ing {
        LOG, PLANKS, STICK, COBBLE, IRON, DIAMOND, COAL;

        boolean test(ItemStack stack) {
            return !stack.isEmpty() && switch (this) {
                case LOG -> stack.is(ItemTags.LOGS);
                case PLANKS -> stack.is(ItemTags.PLANKS);
                case STICK -> stack.is(Items.STICK);
                case COBBLE -> stack.is(Items.COBBLESTONE) || stack.is(Items.COBBLED_DEEPSLATE) || stack.is(Items.BLACKSTONE);
                case IRON -> stack.is(Items.IRON_INGOT);
                case DIAMOND -> stack.is(Items.DIAMOND);
                case COAL -> stack.is(Items.COAL) || stack.is(Items.CHARCOAL);
            };
        }

        /** The ingredient a recipe makes from others, or null when it has to be found (mined, smelted). */
        @Nullable Recipe recipe() {
            return switch (this) {
                case PLANKS -> PLANKS_RECIPE;
                case STICK -> STICK_RECIPE;
                default -> null;
            };
        }
    }

    /**
     * One recipe, its cells row by row from the grid's top left; null cells stay empty.
     *
     * @param output item id made ("minecraft:stone_pickaxe"); planks: any planks
     * @param makes  items one craft makes
     */
    record Recipe(String output, int makes, int width, int height, @Nullable Ing[] cells) {
        boolean small() {
            return this.width <= 2 && this.height <= 2;
        }

        boolean made(ItemStack stack) {
            return this == PLANKS_RECIPE ? Ing.PLANKS.test(stack) : !stack.isEmpty() && Bag.id(stack).equals(this.output);
        }

        Map<Ing, Integer> uses() {
            Map<Ing, Integer> out = new EnumMap<>(Ing.class);
            for (Ing ing : this.cells) {
                if (ing != null) {
                    out.merge(ing, 1, Integer::sum);
                }
            }
            return out;
        }
    }

    private static final Ing P = Ing.PLANKS;
    private static final Ing S = Ing.STICK;
    private static final Ing C = Ing.COBBLE;
    static final Recipe PLANKS_RECIPE = new Recipe("minecraft:oak_planks", 4, 1, 1, new Ing[]{Ing.LOG});
    static final Recipe STICK_RECIPE = new Recipe("minecraft:stick", 4, 1, 2, new Ing[]{P, P});
    static final Map<String, Recipe> RECIPES = Map.of(
            "minecraft:crafting_table", new Recipe("minecraft:crafting_table", 1, 2, 2, new Ing[]{P, P, P, P}),
            "minecraft:torch", new Recipe("minecraft:torch", 4, 1, 2, new Ing[]{Ing.COAL, S}),
            "minecraft:wooden_pickaxe", pickaxe("minecraft:wooden_pickaxe", P),
            "minecraft:stone_pickaxe", pickaxe("minecraft:stone_pickaxe", C),
            "minecraft:iron_pickaxe", pickaxe("minecraft:iron_pickaxe", Ing.IRON),
            "minecraft:diamond_pickaxe", pickaxe("minecraft:diamond_pickaxe", Ing.DIAMOND),
            "minecraft:furnace", new Recipe("minecraft:furnace", 1, 3, 3, new Ing[]{C, C, C, C, null, C, C, C, C}),
            "minecraft:stick", STICK_RECIPE);

    private static Recipe pickaxe(String id, Ing head) {
        return new Recipe(id, 1, 3, 3, new Ing[]{head, head, head, null, S, null, null, S, null});
    }

    /** One craft to do {@code times} times at once. */
    record Craft(Recipe recipe, int times) {
    }

    private Workbench() {
    }

    /** Items of {@code ing} in the main inventory and hotbar. */
    static int count(Inventory inventory, Ing ing) {
        int total = 0;
        for (int i = 0; i < Bag.SLOTS; i++) {
            ItemStack stack = inventory.getItem(i);
            if (ing.test(stack)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    static int count(Inventory inventory, String id) {
        return Bag.counts(inventory).getOrDefault(id, 0);
    }

    /** Ingredient counts of the bag. */
    static Map<Ing, Integer> counts(Inventory inventory) {
        Map<Ing, Integer> out = new EnumMap<>(Ing.class);
        for (Ing ing : Ing.values()) {
            out.put(ing, count(inventory, ing));
        }
        return out;
    }

    /**
     * The crafts that make {@code wanted} (item id to how many it should have), sticks and planks first when they run
     * short, from {@code have} (the bag's ingredients) and {@code items} (the bag's item counts). The missing ingredient
     * goes into {@code missing} when something can't be made.
     */
    static List<Craft> crafts(Map<String, Integer> wanted, Map<Ing, Integer> have, Map<String, Integer> items,
                              List<Ing> missing) {
        Map<Ing, Integer> left = new EnumMap<>(have);
        List<Craft> out = new ArrayList<>();
        for (Map.Entry<String, Integer> want : wanted.entrySet()) {
            Recipe recipe = RECIPES.get(want.getKey());
            if (recipe == null) {
                continue;
            }
            int need = want.getValue() - items.getOrDefault(want.getKey(), 0);
            if (need <= 0) {
                continue;
            }
            int times = GoalPlan.ceilDiv(need, recipe.makes());
            if (!plan(recipe, times, left, out, missing)) {
                return out;
            }
        }
        return out;
    }

    private static boolean plan(Recipe recipe, int times, Map<Ing, Integer> left, List<Craft> out, List<Ing> missing) {
        for (Map.Entry<Ing, Integer> use : recipe.uses().entrySet()) {
            Ing ing = use.getKey();
            int need = use.getValue() * times;
            int short_ = need - left.getOrDefault(ing, 0);
            if (short_ > 0) {
                Recipe from = ing.recipe();
                if (from == null || !plan(from, GoalPlan.ceilDiv(short_, from.makes()), left, out, missing)) {
                    if (from == null) {
                        missing.add(ing);
                    }
                    return false;
                }
            }
            left.merge(ing, -need, Integer::sum);
        }
        if (recipe == PLANKS_RECIPE) {
            left.merge(Ing.PLANKS, recipe.makes() * times, Integer::sum);
        } else if (recipe == STICK_RECIPE) {
            left.merge(Ing.STICK, recipe.makes() * times, Integer::sum);
        }
        out.add(new Craft(recipe, times));
        return true;
    }

    // ---- clicks -----------------------------------------------------------------------------------------------

    /** The player's own slots in {@code menu} (main inventory and hotbar), in menu order. */
    static List<Slot> bagSlots(AbstractContainerMenu menu, LocalPlayer player) {
        List<Slot> out = new ArrayList<>();
        for (Slot slot : menu.slots) {
            if (slot.container == player.getInventory() && slot.getContainerSlot() < Bag.SLOTS) {
                out.add(slot);
            }
        }
        return out;
    }

    /** Puts what is on the cursor back into {@code home}, else into any free bag slot. */
    static void putBack(AbstractContainerMenu menu, LocalPlayer player, int home) {
        if (menu.getCarried().isEmpty()) {
            return;
        }
        ItemModuleUtil.click(menu.containerId, home, 0, ContainerInput.PICKUP);
        if (!menu.getCarried().isEmpty()) {
            for (Slot slot : bagSlots(menu, player)) {
                if (!slot.hasItem()) {
                    ItemModuleUtil.click(menu.containerId, slot.index, 0, ContainerInput.PICKUP);
                    return;
                }
            }
        }
    }

    /**
     * Puts {@code n} items of {@code ing} into menu slot {@code to}, from as many bag stacks as it takes. False when the
     * bag hasn't that many.
     */
    static boolean place(AbstractContainerMenu menu, LocalPlayer player, Ing ing, int n, int to) {
        int left = n;
        for (Slot slot : bagSlots(menu, player)) {
            if (left <= 0) {
                break;
            }
            ItemStack stack = slot.getItem();
            if (!ing.test(stack)) {
                continue;
            }
            ItemStack there = menu.getSlot(to).getItem();
            if (!there.isEmpty() && !ItemStack.isSameItemSameComponents(there, stack)) {
                continue;
            }
            int take = Math.min(left, stack.getCount());
            ItemModuleUtil.click(menu.containerId, slot.index, 0, ContainerInput.PICKUP);
            if (take == stack.getCount()) {
                ItemModuleUtil.click(menu.containerId, to, 0, ContainerInput.PICKUP);
            } else {
                for (int i = 0; i < take; i++) {
                    ItemModuleUtil.click(menu.containerId, to, 1, ContainerInput.PICKUP);
                }
            }
            putBack(menu, player, slot.index);
            left -= take;
        }
        return left <= 0;
    }

    /** Shift-clicks menu slots {@code from} to {@code to} (inclusive) back into the bag. */
    static void clear(AbstractContainerMenu menu, int from, int to) {
        for (int i = from; i <= to && i < menu.slots.size(); i++) {
            if (menu.getSlot(i).hasItem()) {
                ItemModuleUtil.click(menu.containerId, i, 0, ContainerInput.QUICK_MOVE);
            }
        }
    }

    /**
     * Runs crafts in an open grid: slot 0 is the result, 1 to size² the grid, row by row. One cell's clicks a tick; then
     * it waits for the server's result and shift-clicks it out.
     */
    static final class CraftRun {
        enum State {
            WORKING, DONE, FAILED
        }

        static final int RESULT_TICKS = 40;
        private final List<Craft> crafts;
        private final int size;
        private int index;
        private int cell;
        private int waited;
        private boolean took;
        private int before;
        /** Crafts of this recipe still to do, and how many go in at once (a cell holds one kind of plank). */
        private int left = -1;
        private int batch;
        private @Nullable String failed;

        CraftRun(List<Craft> crafts, int size) {
            this.crafts = List.copyOf(crafts);
            this.size = size;
        }

        @Nullable String failed() {
            return this.failed;
        }

        @Nullable Recipe current() {
            return this.index < this.crafts.size() ? this.crafts.get(this.index).recipe() : null;
        }

        State tick(AbstractContainerMenu menu, LocalPlayer player) {
            if (this.index >= this.crafts.size()) {
                return State.DONE;
            }
            if (!menu.getCarried().isEmpty()) {
                putBack(menu, player, 0);
                return State.WORKING;
            }
            Craft craft = this.crafts.get(this.index);
            Recipe r = craft.recipe();
            int cells = r.width() * r.height();
            if (this.left < 0) {
                this.left = craft.times();
            }
            if (this.cell == 0) {
                this.batch = batch(player.getInventory(), r, this.left);
            }
            if (this.cell < cells) {
                Ing ing = r.cells()[this.cell];
                int slot = 1 + (this.cell / r.width()) * this.size + this.cell % r.width();
                this.cell++;
                if (ing != null && !place(menu, player, ing, this.batch, slot)) {
                    return this.fail(menu, ing);
                }
                return State.WORKING;
            }
            if (!this.took) {
                ItemStack result = menu.getSlot(0).getItem();
                if (!r.made(result)) {
                    if (++this.waited > RESULT_TICKS) {
                        return this.fail(menu, null);
                    }
                    return State.WORKING;
                }
                this.before = countMade(player.getInventory(), r);
                ItemModuleUtil.click(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE);
                this.took = true;
                this.waited = 0;
                return State.WORKING;
            }
            if (countMade(player.getInventory(), r) <= this.before && ++this.waited < RESULT_TICKS) {
                return State.WORKING;
            }
            // Whatever is left in the grid (a craft that made fewer) goes back to the bag.
            clear(menu, 1, this.size * this.size);
            this.left -= this.batch;
            this.cell = 0;
            this.waited = 0;
            this.took = false;
            if (this.left <= 0) {
                this.index++;
                this.left = -1;
            }
            return this.index >= this.crafts.size() ? State.DONE : State.WORKING;
        }

        /** As many crafts as fit at once: each cell takes one kind of item, so the biggest kind sets it. */
        private static int batch(Inventory inventory, Recipe r, int left) {
            int most = left;
            for (Map.Entry<Ing, Integer> use : r.uses().entrySet()) {
                Map<String, Integer> kinds = new java.util.HashMap<>();
                for (int i = 0; i < Bag.SLOTS; i++) {
                    ItemStack stack = inventory.getItem(i);
                    if (use.getKey().test(stack)) {
                        kinds.merge(Bag.id(stack), stack.getCount(), Integer::sum);
                    }
                }
                int biggest = kinds.values().stream().mapToInt(Integer::intValue).max().orElse(0);
                most = Math.min(most, biggest / use.getValue());
            }
            return Math.max(1, Math.min(left, Math.min(64, most)));
        }

        private State fail(AbstractContainerMenu menu, @Nullable Ing missing) {
            clear(menu, 1, this.size * this.size);
            Recipe r = this.crafts.get(this.index).recipe();
            this.failed = GoalPlan.itemName(r.output());
            return State.FAILED;
        }

        private static int countMade(Inventory inventory, Recipe r) {
            return r == PLANKS_RECIPE ? count(inventory, Ing.PLANKS) : count(inventory, r.output());
        }
    }

    /** One thing to smelt: {@code n} of {@code input}. */
    record Smelt(String input, int n) {
    }

    /**
     * Smelts in an open furnace: slot 0 the input, 1 the fuel, 2 the result. Fuel for each load, the result taken as it
     * comes, the next input once one is through.
     */
    static final class SmeltRun {
        enum State {
            WORKING, DONE, FAILED
        }

        /** A furnace smelts an item in 10 s; this much more and it gives up on the load. */
        static final int ITEM_TICKS = 200;
        static final int SLACK_TICKS = 200;
        private final List<Smelt> loads;
        private int index;
        private boolean loaded;
        private int waited;
        private int taken;
        private @Nullable String failed;

        SmeltRun(List<Smelt> loads) {
            this.loads = List.copyOf(loads);
        }

        @Nullable String failed() {
            return this.failed;
        }

        @Nullable Smelt current() {
            return this.index < this.loads.size() ? this.loads.get(this.index) : null;
        }

        int taken() {
            return this.taken;
        }

        State tick(AbstractContainerMenu menu, LocalPlayer player) {
            if (this.index >= this.loads.size()) {
                return this.finish(menu);
            }
            if (!menu.getCarried().isEmpty()) {
                putBack(menu, player, 2);
                return State.WORKING;
            }
            Smelt load = this.loads.get(this.index);
            if (!this.loaded) {
                int n = Math.min(64, Math.min(load.n(), count(player.getInventory(), load.input())));
                if (n <= 0) {
                    this.index++;
                    return State.WORKING;
                }
                if (!placeItem(menu, player, load.input(), n, 0)) {
                    this.failed = GoalPlan.itemName(load.input());
                    return State.FAILED;
                }
                int fuel = GoalPlan.ceilDiv(n, 8) - (Ing.COAL.test(menu.getSlot(1).getItem()) ? menu.getSlot(1).getItem().getCount() : 0);
                if (fuel > 0 && !place(menu, player, Ing.COAL, fuel, 1)) {
                    // No coal left: planks burn too, one and a half items each.
                    int planks = GoalPlan.ceilDiv(fuel * 8 * 2, 3);
                    if (!place(menu, player, Ing.PLANKS, Math.min(planks, count(player.getInventory(), Ing.PLANKS)), 1)
                            && !menu.getSlot(1).hasItem()) {
                        clear(menu, 0, 0);
                        this.failed = GoalPlan.itemName("minecraft:coal");
                        return State.FAILED;
                    }
                }
                this.loaded = true;
                this.waited = 0;
                return State.WORKING;
            }
            this.waited++;
            if (this.waited % 10 == 0 && menu.getSlot(2).hasItem()) {
                this.taken += menu.getSlot(2).getItem().getCount();
                ItemModuleUtil.click(menu.containerId, 2, 0, ContainerInput.QUICK_MOVE);
            }
            boolean through = !menu.getSlot(0).hasItem() && !menu.getSlot(2).hasItem() && this.waited > 20;
            if (through || this.waited > Math.min(64, load.n()) * ITEM_TICKS + SLACK_TICKS) {
                clear(menu, 0, 0);
                clear(menu, 2, 2);
                this.index++;
                this.loaded = false;
            }
            return State.WORKING;
        }

        private State finish(AbstractContainerMenu menu) {
            // Fuel that is left comes back with it.
            clear(menu, 1, 2);
            return State.DONE;
        }

        private static boolean placeItem(AbstractContainerMenu menu, LocalPlayer player, String id, int n, int to) {
            int left = n;
            for (Slot slot : bagSlots(menu, player)) {
                if (left <= 0) {
                    break;
                }
                ItemStack stack = slot.getItem();
                if (stack.isEmpty() || !Bag.id(stack).equals(id)) {
                    continue;
                }
                int take = Math.min(left, stack.getCount());
                ItemModuleUtil.click(menu.containerId, slot.index, 0, ContainerInput.PICKUP);
                if (take == stack.getCount()) {
                    ItemModuleUtil.click(menu.containerId, to, 0, ContainerInput.PICKUP);
                } else {
                    for (int i = 0; i < take; i++) {
                        ItemModuleUtil.click(menu.containerId, to, 1, ContainerInput.PICKUP);
                    }
                }
                putBack(menu, player, slot.index);
                left -= take;
            }
            return left < n;
        }
    }
}
