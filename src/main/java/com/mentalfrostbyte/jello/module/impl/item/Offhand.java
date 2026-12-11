package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Keeps the chosen item in the offhand: when the offhand holds something else (or nothing), the item is swapped in
 * from the main inventory, then from the hotbar when "Hotbar" is on. New module (no upstream).
 * <p>A totem AutoTotem put in the offhand is left alone while AutoTotem is on, so the two do not fight.
 */
public class Offhand extends Module {
    public Offhand() {
        super(ModuleCategory.ITEM, "Offhand", "Keeps the item you choose in your offhand");
        this.registerSetting(new ModeSetting("Item", "Item to keep in your offhand", 0, "Totem", "Gapple", "Crystal", "Shield"));
        this.registerSetting(new BooleanSetting("Hotbar", "Also takes the item from your hotbar", false));
        this.registerSetting(new ModeSetting("Inv Mode", "The way it will move items in your inventory", 0, "Basic", "OpenInv", "FakeInv"));
    }

    @Override
    public void onDisable() {
        if (ItemModuleUtil.MODE_FAKE_INV.equals(this.getStringSettingValueByName("Inv Mode"))) {
            ItemModuleUtil.closeFakeInventory();
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        String invMode = this.getStringSettingValueByName("Inv Mode");
        if (!this.isEnabled() || player == null || !player.isAlive() || !ItemModuleUtil.canUseInventory(invMode)
                || ItemModuleUtil.ticksSinceClick() < 2 || !player.inventoryMenu.getCarried().isEmpty()) {
            return;
        }

        String wanted = this.getStringSettingValueByName("Item");
        ItemStack offhand = player.getOffhandItem();
        if (this.matches(offhand, wanted) || offhand.is(Items.TOTEM_OF_UNDYING) && this.autoTotemOn()) {
            return;
        }

        int index = this.find(player.getInventory(), wanted);
        if (index >= 0) {
            InvManagerUtil.clickSlot(ItemModuleUtil.inventoryIndexToMenuSlot(index), Inventory.SLOT_OFFHAND);
            if (ItemModuleUtil.MODE_FAKE_INV.equals(invMode)) {
                ItemModuleUtil.closeFakeInventory();
            }
        }
    }

    /** Inventory index of the wanted item: main inventory first, then the hotbar if allowed; -1 if none. */
    private int find(Inventory inventory, String wanted) {
        int fallback = -1;
        for (int index = Inventory.getSelectionSize(); index < Inventory.INVENTORY_SIZE; index++) {
            ItemStack stack = inventory.getItem(index);
            if (this.matches(stack, wanted)) {
                if (!"Gapple".equals(wanted) || stack.is(Items.ENCHANTED_GOLDEN_APPLE)) {
                    return index;
                }
                if (fallback < 0) {
                    fallback = index; // a golden apple, if no enchanted one turns up
                }
            }
        }
        if (fallback >= 0 || !this.getBooleanValueFromSettingName("Hotbar")) {
            return fallback;
        }

        for (int index = 0; index < Inventory.getSelectionSize(); index++) {
            if (this.matches(inventory.getItem(index), wanted)) {
                return index;
            }
        }
        return -1;
    }

    private boolean matches(ItemStack stack, String wanted) {
        return switch (wanted) {
            case "Gapple" -> AutoGapple.isGapple(stack);
            case "Crystal" -> stack.is(Items.END_CRYSTAL);
            case "Shield" -> stack.is(Items.SHIELD);
            default -> stack.is(Items.TOTEM_OF_UNDYING);
        };
    }

    private boolean autoTotemOn() {
        Module autoTotem = ItemModuleUtil.findModule("AutoTotem");
        return autoTotem != null && autoTotem.isEnabled();
    }
}
