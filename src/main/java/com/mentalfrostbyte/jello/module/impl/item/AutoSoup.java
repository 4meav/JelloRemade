package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.action.EventStopUseItem;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.*;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Eats mushroom stew from the hotbar at or below "Health" (health points, not hearts) and refills the hotbar with stew
 * from the main inventory once the hotbar has none left.
 * <p>Soup modes:
 * <ul>
 *   <li>Legit: selects the stew and uses it; when it is gone (soup servers empty it on use; vanilla eats it, which this
 *       keeps doing) it drops the bowl ("Bowls" Drop) and selects the previous slot.</li>
 *   <li>Instant: select, use, drop and select back in one tick. Only for soup-PvP servers that empty the stew on use:
 *       on vanilla it drops the stew itself.</li>
 * </ul>
 * <p>Refill: first moves hotbar bowls out (Stack: shift-click into the main inventory; Drop: throw them), then
 * shift-clicks stews into the hotbar, one per "Refill delay" ticks (0: all at once).
 * <p>Port notes (upstream {@code item.AutoSoup}): upstream's refill compared against {@code MUSHROOM_STEM} (a block,
 * not the stew) and clicked only when {@code random * 100 > accuracy}, so it never refilled. Here "Refill accuracy" is
 * the chance (percent) that a refill tick clicks rather than "misses". Upstream's FakeInv packet existed only for
 * 1.11 and older servers; here FakeInv closes the inventory after refilling, like the other M3 modules.
 */
public class AutoSoup extends Module {
    private static final int NONE = -1;
    private static final int SOUP_GAP_TICKS = 3;
    private static final int REFUSED_COOLDOWN_TICKS = 20;
    private static final long FRESH_SLOT_MS = 100L;

    private int ticksSinceSoup;
    private int ticksSinceRefillClick;
    private boolean refilling;
    private boolean legitPending;
    private int eatSlot = NONE;
    private int previousSlot = NONE;

    public AutoSoup() {
        super(ModuleCategory.ITEM, "AutoSoup", "Automatically eats soup when low life");
        this.registerSetting(new NumberSetting<Float>("Health", "Minimum health before eating soup", 13.0F, 1.0F, 19.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Refill delay", "Refill delay", 4.0F, 0.0F, 8.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Refill accuracy", "Refill accuracy", 100.0F, 30.0F, 100.0F, 1.0F));
        this.registerSetting(new ModeSetting("Refill mode", "Refill mode", 0, "Basic", "FakeInv", "OpenInv"));
        this.registerSetting(new ModeSetting("Soup mode", "Soup Mode", 0, "Instant", "Legit"));
        this.registerSetting(new ModeSetting("Bowls", "Bowls managing", 0, "Drop", "Stack"));
    }

    @Override
    public void onEnable() {
        this.ticksSinceSoup = SOUP_GAP_TICKS + 1;
        this.ticksSinceRefillClick = (int) this.getNumberValueBySettingName("Refill delay");
        this.refilling = false;
        this.legitPending = false;
        this.eatSlot = NONE;
        this.previousSlot = NONE;
    }

    @Override
    public void onDisable() {
        if (this.legitPending) {
            this.finishLegit(false);
        }
        this.stopRefill();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || mc.gameMode == null) {
            return;
        }
        this.ticksSinceSoup++;
        this.ticksSinceRefillClick++;

        if (this.legitPending) {
            this.updateLegit(player);
            return;
        }

        String refillMode = this.getStringSettingValueByName("Refill mode");
        boolean canClick = ItemModuleUtil.canUseInventory(refillMode) && player.inventoryMenu.getCarried().isEmpty();
        if (!this.refilling && this.countHotbar(Items.MUSHROOM_STEW) == 0) {
            if (!canClick || this.countMain(Items.MUSHROOM_STEW) == 0 || this.ticksSinceSoup <= SOUP_GAP_TICKS) {
                return;
            }
            this.refilling = true;
            this.clearHotbarBowls();
        }
        if (this.refilling) {
            this.refill(canClick);
        }

        this.eat(player);
    }

    /** Vanilla eats stew over 32 ticks; keep eating instead of releasing the use key. */
    @EventTarget
    public void onStopUseItem(EventStopUseItem event) {
        if (this.isEnabled() && this.legitPending && mc.player != null && mc.player.isUsingItem()) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Eating

    private void eat(LocalPlayer player) {
        if (this.ticksSinceSoup <= SOUP_GAP_TICKS || !player.isAlive() || player.isCreative() || player.isSpectator()
                || player.isUsingItem() || player.getHealth() > this.getNumberValueBySettingName("Health")
                || mc.gui.screen() != null && !(mc.gui.screen() instanceof InventoryScreen)) {
            return;
        }

        int slot = this.findHotbarSoup(player);
        if (slot == NONE) {
            return;
        }

        Inventory inventory = player.getInventory();
        this.previousSlot = inventory.getSelectedSlot();
        inventory.setSelectedSlot(slot);
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);

        if ("Legit".equals(this.getStringSettingValueByName("Soup mode"))) {
            this.eatSlot = slot;
            this.legitPending = true;
            return;
        }

        if (this.dropBowls()) {
            mc.gameMode.dropItem(player, false);
        }
        inventory.setSelectedSlot(this.previousSlot);
        this.previousSlot = NONE;
        this.ticksSinceSoup = 0;
    }

    private void updateLegit(LocalPlayer player) {
        if (!player.isAlive() || player.getInventory().getSelectedSlot() != this.eatSlot) {
            this.finishLegit(false); // the player picked another slot: leave it
            return;
        }

        ItemStack held = player.getMainHandItem();
        if (held.is(Items.MUSHROOM_STEW) && player.isUsingItem()) {
            return; // vanilla: still eating
        }

        boolean refused = held.is(Items.MUSHROOM_STEW);
        if (held.is(Items.BOWL) && this.dropBowls()) {
            mc.gameMode.dropItem(player, false);
        }
        this.finishLegit(true);
        if (refused) {
            this.ticksSinceSoup = -REFUSED_COOLDOWN_TICKS; // e.g. full hunger on vanilla
        }
    }

    private void finishLegit(boolean swapBack) {
        if (swapBack && this.previousSlot != NONE && mc.player != null) {
            mc.player.getInventory().setSelectedSlot(this.previousSlot);
        }
        this.legitPending = false;
        this.eatSlot = NONE;
        this.previousSlot = NONE;
        this.ticksSinceSoup = 0;
    }

    /** A hotbar stew the server did not just put there (upstream waited 100 ms after a server slot update). */
    private int findHotbarSoup(LocalPlayer player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (inventory.getItem(slot).is(Items.MUSHROOM_STEW)
                    && ItemModuleUtil.millisSinceServerSetSlot(InventoryMenu.USE_ROW_SLOT_START + slot) > FRESH_SLOT_MS) {
                return slot;
            }
        }
        return NONE;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Refill

    /** Moves hotbar bowls out of the way: shift-clicked into the main inventory (Stack) or thrown (Drop). */
    private void clearHotbarBowls() {
        InventoryMenu menu = mc.player.inventoryMenu;
        for (int menuSlot = InventoryMenu.USE_ROW_SLOT_START; menuSlot < InventoryMenu.USE_ROW_SLOT_END; menuSlot++) {
            if (menu.getSlot(menuSlot).getItem().is(Items.BOWL)) {
                if (this.dropBowls()) {
                    ItemModuleUtil.clickInventory(menuSlot, 1, ContainerInput.THROW);
                } else if (ItemModuleUtil.canFit(menu.getSlot(menuSlot).getItem())) {
                    ItemModuleUtil.clickInventory(menuSlot, 0, ContainerInput.QUICK_MOVE);
                }
            }
        }
        this.ticksSinceRefillClick = 0;
    }

    private void refill(boolean canClick) {
        if (!canClick) {
            this.stopRefill(); // OpenInv: the inventory was closed
            return;
        }

        int delay = (int) this.getNumberValueBySettingName("Refill delay");
        if (this.ticksSinceRefillClick < delay) {
            return;
        }

        do {
            int stew = this.findMainSoup();
            if (stew == NONE || !this.hotbarHasRoom()) {
                this.stopRefill();
                return;
            }
            if (Math.random() * 100.0 >= this.getNumberValueBySettingName("Refill accuracy")) {
                return; // a "miss": try again next tick
            }
            ItemModuleUtil.clickInventory(stew, 0, ContainerInput.QUICK_MOVE);
            this.ticksSinceRefillClick = 0;
        } while (delay <= 0);
    }

    private void stopRefill() {
        if (this.refilling && ItemModuleUtil.MODE_FAKE_INV.equals(this.getStringSettingValueByName("Refill mode"))) {
            ItemModuleUtil.closeFakeInventory();
        }
        this.refilling = false;
    }

    private int findMainSoup() {
        InventoryMenu menu = mc.player.inventoryMenu;
        for (int menuSlot = InventoryMenu.INV_SLOT_START; menuSlot < InventoryMenu.INV_SLOT_END; menuSlot++) {
            if (menu.getSlot(menuSlot).getItem().is(Items.MUSHROOM_STEW)) {
                return menuSlot;
            }
        }
        return NONE;
    }

    private boolean hotbarHasRoom() {
        Inventory inventory = mc.player.getInventory();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (inventory.getItem(slot).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private int countHotbar(Item item) {
        Inventory inventory = mc.player.getInventory();
        int count = 0;
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (inventory.getItem(slot).is(item)) {
                count++;
            }
        }
        return count;
    }

    private int countMain(Item item) {
        Inventory inventory = mc.player.getInventory();
        int count = 0;
        for (int index = Inventory.getSelectionSize(); index < Inventory.INVENTORY_SIZE; index++) {
            if (inventory.getItem(index).is(item)) {
                count++;
            }
        }
        return count;
    }

    private boolean dropBowls() {
        return "Drop".equals(this.getStringSettingValueByName("Bowls"));
    }
}
