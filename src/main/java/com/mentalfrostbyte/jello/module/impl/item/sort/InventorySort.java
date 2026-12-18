package com.mentalfrostbyte.jello.module.impl.item.sort;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.impl.player.qol.LockSlots;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The Sort, Move matching, Take everything and Put everything in buttons of container screens. A button queues ordinary
 * slot clicks, sent a few ticks apart; closing the screen drops what is left of the queue. Locked slots stay put.
 */
public class InventorySort extends Module {
    public enum Action {
        SORT("Sort"), MATCH("Quick move"), STEAL("Steal"), DUMP("Dump");

        private final String setting;

        Action(String setting) {
            this.setting = setting;
        }

        public String tooltip() {
            return switch (this) {
                case SORT -> JelloText.t("modtext.inventorysort.sort", "Sort");
                case MATCH -> JelloText.t("modtext.inventorysort.match", "Move matching");
                case STEAL -> JelloText.t("modtext.inventorysort.steal", "Take everything");
                case DUMP -> JelloText.t("modtext.inventorysort.dump", "Put everything in");
            };
        }
    }

    private record Click(int slot, ContainerInput input) {
    }

    private final ArrayDeque<Click> queue = new ArrayDeque<>();
    private int containerId = -1;
    private int wait;

    public InventorySort() {
        super(ModuleCategory.ITEM, "InventorySort", "Sort and move buttons in chests and your inventory");
        this.addLegacyName("Inventory Sort"); // its name before beta 5 put non-HUD modules in CamelCase
        this.setAvailableOnClassic(false);
        this.registerSetting(new BooleanSetting("Sort", "The button that sorts", true));
        this.registerSetting(new BooleanSetting("Quick move", "The button that moves what the container already has", true));
        this.registerSetting(new BooleanSetting("Steal", "The button that takes everything", true));
        this.registerSetting(new BooleanSetting("Dump", "The button that puts everything in", true));
        this.registerSetting(new ModeSetting("Order", "What Sort goes by", 0, "Category", "Name", "Count"));
        this.registerSetting(new BooleanSetting("Keep hotbar", "Leaves your hotbar where it is", true));
        this.registerSetting(new NumberSetting<Float>("Click delay", "Ticks between clicks", 2.0F, 0.0F, 10.0F, 1.0F));
    }

    @Override
    public void onDisable() {
        this.queue.clear();
        super.onDisable();
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.queue.clear();
    }

    private static boolean storage(AbstractContainerMenu menu) {
        return menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu || menu instanceof HopperMenu || menu instanceof DispenserMenu;
    }

    /** The buttons for a screen, in order; none for a screen these do not fit. */
    public List<Action> actions(AbstractContainerScreen<?> screen) {
        List<Action> actions = new ArrayList<>();
        if (!this.isEnabled()) {
            return actions;
        }
        boolean inventory = screen instanceof InventoryScreen;
        if (!inventory && !storage(screen.getMenu())) {
            return actions;
        }
        for (Action action : Action.values()) {
            // your own inventory has nothing to move between
            if ((!inventory || action == Action.SORT) && this.getBooleanValueFromSettingName(action.setting)) {
                actions.add(action);
            }
        }
        return actions;
    }

    public void run(Action action, AbstractContainerScreen<?> screen) {
        AbstractContainerMenu menu = screen.getMenu();
        if (mc.player == null || !menu.getCarried().isEmpty() || !this.queue.isEmpty()) {
            return;
        }
        this.containerId = menu.containerId;
        this.wait = 0;
        LockSlots locks = Client.getInstance().moduleManager.getModuleByClass(LockSlots.class);
        boolean keepHotbar = this.getBooleanValueFromSettingName("Keep hotbar");
        List<Slot> container = new ArrayList<>();
        List<Slot> own = new ArrayList<>();
        for (Slot slot : menu.slots) {
            if (!(slot.container instanceof Inventory)) {
                container.add(slot);
            } else {
                int index = slot.getContainerSlot();
                boolean kept = keepHotbar && index < 9 || locks != null && locks.isEnabled() && locks.isLocked(index);
                if (index < 36 && !kept) {
                    own.add(slot);
                }
            }
        }
        switch (action) {
            case SORT -> {
                if (screen instanceof InventoryScreen) {
                    // the main rows before the hotbar, as they are numbered
                    own.sort(Comparator.comparingInt(slot -> slot.getContainerSlot() < 9 ? slot.getContainerSlot() + 36 : slot.getContainerSlot()));
                    this.sort(own);
                } else {
                    this.sort(container);
                }
            }
            case STEAL -> this.move(container);
            case DUMP -> this.move(own);
            case MATCH -> this.move(own.stream()
                    .filter(slot -> container.stream().anyMatch(other -> other.hasItem() && other.getItem().is(slot.getItem().getItem())))
                    .toList());
        }
    }

    private void move(List<Slot> slots) {
        for (Slot slot : slots) {
            if (slot.hasItem() && slot.mayPickup(mc.player)) {
                this.queue.add(new Click(slot.index, ContainerInput.QUICK_MOVE));
            }
        }
    }

    private void sort(List<Slot> slots) {
        List<Slot> movable = new ArrayList<>();
        List<ItemStack> kinds = new ArrayList<>();
        List<Integer> totals = new ArrayList<>();
        List<int[]> content = new ArrayList<>();
        for (Slot slot : slots) {
            ItemStack stack = slot.getItem();
            // a bundle on the cursor swallows what it is clicked on, so bundles stay where they are
            if (!stack.isEmpty() && (!slot.mayPickup(mc.player) || !slot.mayPlace(stack) || stack.has(DataComponents.BUNDLE_CONTENTS)
                    || stack.getCount() > stack.getMaxStackSize())) {
                continue;
            }
            movable.add(slot);
            int kind = -1;
            if (!stack.isEmpty()) {
                for (int i = 0; i < kinds.size() && kind < 0; i++) {
                    if (ItemStack.isSameItemSameComponents(kinds.get(i), stack)) {
                        kind = i;
                    }
                }
                if (kind < 0) {
                    kind = kinds.size();
                    kinds.add(stack.copy());
                    totals.add(0);
                }
                totals.set(kind, totals.get(kind) + stack.getCount());
            }
            content.add(new int[]{kind, stack.getCount()});
        }
        int[] kind = content.stream().mapToInt(c -> c[0]).toArray();
        int[] count = content.stream().mapToInt(c -> c[1]).toArray();
        int[] max = kinds.stream().mapToInt(ItemStack::getMaxStackSize).toArray();
        for (int index : SortPlanner.plan(kind, count, max, this.ranks(kinds, totals))) {
            this.queue.add(new Click(movable.get(index).index, ContainerInput.PICKUP));
        }
    }

    private long[] ranks(List<ItemStack> kinds, List<Integer> totals) {
        String order = this.getStringSettingValueByName("Order");
        long[] ranks = new long[kinds.size()];
        List<String> names = kinds.stream().map(stack -> stack.getHoverName().getString()).sorted().toList();
        for (int i = 0; i < ranks.length; i++) {
            ItemStack stack = kinds.get(i);
            ranks[i] = switch (order) {
                case "Name" -> names.indexOf(stack.getHoverName().getString());
                case "Count" -> -totals.get(i);
                default -> category(stack) * 100_000L + BuiltInRegistries.ITEM.getId(stack.getItem());
            };
        }
        return ranks;
    }

    /** Weapons, tools, armour, food, potions, blocks, then the rest. */
    private static int category(ItemStack stack) {
        Item item = stack.getItem();
        if (stack.is(ItemTags.SWORDS) || item == Items.BOW || item == Items.CROSSBOW || item == Items.TRIDENT || item == Items.MACE) {
            return 0;
        }
        if (stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)
                || item == Items.SHEARS || item == Items.FISHING_ROD || item == Items.FLINT_AND_STEEL) {
            return 1;
        }
        if (stack.has(DataComponents.EQUIPPABLE) && !(item instanceof BlockItem)) {
            return 2;
        }
        if (stack.has(DataComponents.FOOD)) {
            return 3;
        }
        if (stack.has(DataComponents.POTION_CONTENTS)) {
            return 4;
        }
        return item instanceof BlockItem ? 5 : 6;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (this.queue.isEmpty()) {
            return;
        }
        if (mc.player == null || mc.player.containerMenu.containerId != this.containerId
                || !(mc.gui.screen() instanceof AbstractContainerScreen<?>)) {
            this.queue.clear();
            return;
        }
        if (this.wait > 0) {
            this.wait--;
            return;
        }
        int delay = (int) this.getNumberValueBySettingName("Click delay");
        do {
            Click click = this.queue.poll();
            ItemModuleUtil.click(this.containerId, click.slot(), 0, click.input());
        } while (delay == 0 && !this.queue.isEmpty());
        this.wait = delay - 1;
    }
}
