package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Swaps in a fresh elytra before the worn one breaks, in flight too. New module (module wave, player lane).
 * <p>When the worn elytra has "Durability" uses left or fewer, the elytra in the inventory with the most uses left
 * (more than that) takes its place, and the worn one goes where it came from, so it is not lost and can be mended.
 * The three clicks happen in one tick, so the chest slot is never empty when the server ticks you and a glide goes on.
 * Same clicks and "Inv Mode" rules as ChestSwap. AutoArmor's "Elytra: Equip" swaps only at the very last use; this
 * swaps earlier and on its own.
 */
public class ElytraReplace extends Module {
    private static final int CHEST_SLOT = ItemModuleUtil.armorMenuSlot(EquipmentSlot.CHEST);

    private final NumberSetting<Float> durability;

    public ElytraReplace() {
        super(ModuleCategory.ITEM, "ElytraReplace", "Swap in a fresh elytra before yours breaks");
        this.registerSetting(this.durability = new NumberSetting<>("Durability", "Uses left at which the elytra is swapped", 10.0F, 1.0F, 100.0F, 1.0F));
        this.registerSetting(new ModeSetting("Inv Mode", "The way it will move items in your inventory", 0, "Basic", "OpenInv", "FakeInv"));
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || !player.isAlive()) {
            return;
        }
        String invMode = this.getStringSettingValueByName("Inv Mode");
        if (!ItemModuleUtil.canUseInventory(invMode) || ItemModuleUtil.ticksSinceClick() < 1) {
            return;
        }

        InventoryMenu menu = player.inventoryMenu;
        ItemStack worn = menu.getSlot(CHEST_SLOT).getItem();
        int threshold = this.durability.getCurrentValue().intValue();
        if (!ItemModuleUtil.isElytra(worn) || ItemModuleUtil.remainingDurability(worn) > threshold
                || ItemModuleUtil.hasBindingCurse(worn) || !menu.getCarried().isEmpty()) {
            return;
        }

        int replacement = this.findFreshest(menu, threshold);
        if (replacement == -1) {
            return;
        }
        if (replacement >= InventoryMenu.USE_ROW_SLOT_START && replacement < InventoryMenu.USE_ROW_SLOT_END) {
            ItemModuleUtil.swap(menu, CHEST_SLOT, replacement - InventoryMenu.USE_ROW_SLOT_START);
        } else {
            ItemModuleUtil.clickInventory(replacement, 0, ContainerInput.PICKUP);
            ItemModuleUtil.clickInventory(CHEST_SLOT, 0, ContainerInput.PICKUP);
            if (!menu.getCarried().isEmpty()) {
                ItemModuleUtil.clickInventory(replacement, 0, ContainerInput.PICKUP);
            }
        }
        if (ItemModuleUtil.MODE_FAKE_INV.equals(invMode)) {
            ItemModuleUtil.closeFakeInventory();
        }
    }

    /** The inventory elytra with the most uses left, if more than {@code threshold}; -1 if none. */
    private int findFreshest(InventoryMenu menu, int threshold) {
        int best = -1;
        int bestUses = threshold;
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
