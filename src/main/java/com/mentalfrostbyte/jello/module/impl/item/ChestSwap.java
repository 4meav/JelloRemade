package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * One-shot: wearing an elytra, it puts on your best chestplate; otherwise it puts on the elytra with the most uses
 * left. Then it turns itself off (bind it to a key). New module (no upstream).
 * <p>It waits while the inventory cannot be used in the chosen "Inv Mode" (OpenInv: until the inventory is open), and
 * gives up when there is nothing to swap or the worn piece has Curse of Binding. With AutoArmor's "Elytra" on "Equip"
 * or "On Use", AutoArmor may swap back.
 */
public class ChestSwap extends Module {
    private static final int CHEST_SLOT = ItemModuleUtil.armorMenuSlot(EquipmentSlot.CHEST);

    public ChestSwap() {
        super(ModuleCategory.ITEM, "ChestSwap", "Swaps between your chestplate and an elytra");
        this.registerSetting(new ModeSetting("Inv Mode", "The way it will move items in your inventory", 0, "Basic", "OpenInv", "FakeInv"));
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled()) {
            return;
        }
        if (player == null || !player.isAlive()) {
            this.setEnabled(false);
            return;
        }

        String invMode = this.getStringSettingValueByName("Inv Mode");
        if (!ItemModuleUtil.canUseInventory(invMode) || ItemModuleUtil.ticksSinceClick() < 1) {
            return;
        }

        InventoryMenu menu = player.inventoryMenu;
        ItemStack worn = menu.getSlot(CHEST_SLOT).getItem();
        int target = ItemModuleUtil.hasBindingCurse(worn) || !menu.getCarried().isEmpty() ? -1
                : ItemModuleUtil.isElytra(worn) ? this.findBestChestplate(menu) : this.findBestElytra(menu);
        if (target != -1) {
            this.equip(menu, target);
            if (ItemModuleUtil.MODE_FAKE_INV.equals(invMode)) {
                ItemModuleUtil.closeFakeInventory();
            }
        }
        this.setEnabled(false);
    }

    /** Hotbar: one SWAP click. Main inventory: pick it up, swap it with the worn piece, put that piece back. */
    private void equip(InventoryMenu menu, int menuSlot) {
        if (menuSlot >= InventoryMenu.USE_ROW_SLOT_START && menuSlot < InventoryMenu.USE_ROW_SLOT_END) {
            ItemModuleUtil.swap(menu, CHEST_SLOT, menuSlot - InventoryMenu.USE_ROW_SLOT_START);
            return;
        }
        ItemModuleUtil.clickInventory(menuSlot, 0, ContainerInput.PICKUP);
        ItemModuleUtil.clickInventory(CHEST_SLOT, 0, ContainerInput.PICKUP);
        if (!menu.getCarried().isEmpty()) {
            ItemModuleUtil.clickInventory(menuSlot, 0, ContainerInput.PICKUP);
        }
    }

    private int findBestChestplate(InventoryMenu menu) {
        int best = -1;
        float bestScore = 0.0F;
        for (int menuSlot = InventoryMenu.INV_SLOT_START; menuSlot < InventoryMenu.USE_ROW_SLOT_END; menuSlot++) {
            ItemStack stack = menu.getSlot(menuSlot).getItem();
            if (ItemModuleUtil.armorSlot(stack) == EquipmentSlot.CHEST && !ItemModuleUtil.isElytra(stack)
                    && !ItemModuleUtil.hasBindingCurse(stack)) {
                float score = ItemModuleUtil.armorScore(stack);
                if (score > bestScore) {
                    best = menuSlot;
                    bestScore = score;
                }
            }
        }
        return best;
    }

    private int findBestElytra(InventoryMenu menu) {
        int best = -1;
        int bestUses = 0;
        for (int menuSlot = InventoryMenu.INV_SLOT_START; menuSlot < InventoryMenu.USE_ROW_SLOT_END; menuSlot++) {
            ItemStack stack = menu.getSlot(menuSlot).getItem();
            if (ItemModuleUtil.isUsableElytra(stack) && !ItemModuleUtil.hasBindingCurse(stack)) {
                int uses = ItemModuleUtil.remainingDurability(stack);
                if (uses > bestUses) {
                    best = menuSlot;
                    bestUses = uses;
                }
            }
        }
        return best;
    }
}
