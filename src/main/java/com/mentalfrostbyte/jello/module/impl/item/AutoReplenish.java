package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ItemListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.system.math.counter.TimerUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New (Meteor parity, P0): keeps hotbar (and offhand) stacks topped up from the main inventory.
 * <ul>
 *   <li>A stackable stack at or below "Threshold" is topped up from a matching stack (same item and components) in
 *       the main inventory: PICKUP source, PICKUP target, PICKUP source again if anything is left on the cursor.</li>
 *   <li>A slot that ran empty is refilled with what it last held: a matching stack, or for unstackable items (tools,
 *       totems, potions) any stack of the same item when "Unstackable" is on. One SWAP.</li>
 *   <li>It only acts with no screen (or the chat) open. While a container screen is open it only re-reads the hotbar,
 *       so slots you empty by hand there stay empty.</li>
 *   <li>At most one refill per tick, paced by "Delay" and the shared click throttle. The slot of an item in use is
 *       left alone.</li>
 * </ul>
 */
@InDevelopment // clicks need lane D's InvManagerUtil.clickSlot body (still TODO(D))
public class AutoReplenish extends Module {
    private static final int OFFHAND = Inventory.getSelectionSize();

    /** Per hotbar slot (0-8) and the offhand (9): a 1-count copy of what it last held, or EMPTY. */
    private final ItemStack[] remembered = new ItemStack[OFFHAND + 1];
    private final TimerUtil timer = new TimerUtil();

    public AutoReplenish() {
        super(ModuleCategory.ITEM, "AutoReplenish", "Refills hotbar stacks from your inventory");
        this.registerSetting(new NumberSetting<Float>("Threshold", "Refills a stack at or below this many items", 8.0F, 1.0F, 63.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Delay", "Delay between refills (seconds)", 0.1F, 0.0F, 1.0F, 0.01F));
        this.registerSetting(new BooleanSetting("Offhand", "Also refills the offhand", true));
        this.registerSetting(new BooleanSetting("Unstackable", "Replaces used up tools, totems and potions", true));
        this.registerSetting(new ItemListSetting("Exclude", "Items that are never refilled"));
        this.clearMemory();
    }

    @Override
    public void onEnable() {
        this.clearMemory();
        this.timer.reset();
        this.timer.start();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null) {
            return;
        }

        boolean canAct = ItemModuleUtil.canUseInventory(ItemModuleUtil.MODE_BASIC)
                && !ItemModuleUtil.isInventoryScreenOpen()
                && player.inventoryMenu.getCarried().isEmpty();
        if (canAct && this.timer.getElapsedTime() >= (long) (this.getNumberValueBySettingName("Delay") * 1000.0F)
                && ItemModuleUtil.ticksSinceClick() > 0) {
            if (this.refillOne(player)) {
                this.timer.reset();
            }
        }

        this.remember(player, canAct);
    }

    /** Refills the first slot that needs it. True if it clicked. */
    private boolean refillOne(LocalPlayer player) {
        int threshold = (int) this.getNumberValueBySettingName("Threshold");
        boolean unstackable = this.getBooleanValueFromSettingName("Unstackable");
        int last = this.getBooleanValueFromSettingName("Offhand") ? OFFHAND : OFFHAND - 1;

        for (int slot = 0; slot <= last; slot++) {
            if (this.isInUse(player, slot)) {
                continue;
            }

            ItemStack current = this.slotItem(player, slot);
            int target = slot == OFFHAND ? InventoryMenu.SHIELD_SLOT : ItemModuleUtil.inventoryIndexToMenuSlot(slot);
            if (!current.isEmpty()) {
                if (current.isStackable() && current.getCount() <= threshold && current.getCount() < current.getMaxStackSize()
                        && !this.isExcluded(current)) {
                    int source = this.findSource(player, current, true);
                    if (source != -1) {
                        this.topUp(player, source, target);
                        return true;
                    }
                }
                continue;
            }

            ItemStack wanted = this.remembered[slot];
            if (wanted.isEmpty() || this.isExcluded(wanted) || (!wanted.isStackable() && !unstackable)) {
                continue;
            }

            int source = this.findSource(player, wanted, wanted.isStackable());
            if (source != -1) {
                ItemModuleUtil.clickInventory(source, slot == OFFHAND ? Inventory.SLOT_OFFHAND : slot, ContainerInput.SWAP);
                return true;
            }
        }
        return false;
    }

    /** PICKUP source → PICKUP target (merges up to the max) → PICKUP source if the cursor still holds the rest. */
    private void topUp(LocalPlayer player, int source, int target) {
        ItemModuleUtil.clickInventory(source, 0, ContainerInput.PICKUP);
        ItemModuleUtil.clickInventory(target, 0, ContainerInput.PICKUP);
        if (!player.inventoryMenu.getCarried().isEmpty()) {
            ItemModuleUtil.clickInventory(source, 0, ContainerInput.PICKUP);
        }
    }

    /** Main-inventory slot (9-35) holding {@code like}: the same item and components, or just the same item. -1 if none. */
    private int findSource(LocalPlayer player, ItemStack like, boolean sameComponents) {
        Inventory inventory = player.getInventory();
        for (int index = Inventory.getSelectionSize(); index < Inventory.INVENTORY_SIZE; index++) {
            ItemStack stack = inventory.getItem(index);
            if (!stack.isEmpty() && (sameComponents ? ItemStack.isSameItemSameComponents(stack, like) : stack.is(like.getItem()))) {
                return index;
            }
        }
        return -1;
    }

    private boolean isInUse(LocalPlayer player, int slot) {
        if (!player.isUsingItem()) {
            return false;
        }
        return player.getUsedItemHand() == InteractionHand.OFF_HAND
                ? slot == OFFHAND
                : slot == player.getInventory().getSelectedSlot();
    }

    private boolean isExcluded(ItemStack stack) {
        return ((ItemListSetting) this.getSettingMap().get("Exclude")).contains(stack.getItem());
    }

    private ItemStack slotItem(LocalPlayer player, int slot) {
        return slot == OFFHAND ? player.getOffhandItem() : player.getInventory().getItem(slot);
    }

    /**
     * Updates what each slot should hold. While acting, an emptied slot keeps its memory (that is what gets refilled);
     * otherwise (a screen open, creative...) the memory follows the slot exactly.
     */
    private void remember(LocalPlayer player, boolean acting) {
        for (int slot = 0; slot <= OFFHAND; slot++) {
            ItemStack current = this.slotItem(player, slot);
            if (!current.isEmpty()) {
                this.remembered[slot] = current.copyWithCount(1);
            } else if (!acting) {
                this.remembered[slot] = ItemStack.EMPTY;
            }
        }
    }

    private void clearMemory() {
        for (int slot = 0; slot <= OFFHAND; slot++) {
            this.remembered[slot] = ItemStack.EMPTY;
        }
    }
}
