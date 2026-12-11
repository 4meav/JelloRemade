package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/**
 * Throws experience bottles at your feet while a Mending item you wear (or hold) is worn down, then selects the
 * previous hotbar slot again. New module (no upstream).
 * <p>Starts when a Mending item drops below "Start Below" percent durability and keeps going until every one is at
 * "Repair To" percent. A bottle from the main inventory is swapped into the hotbar when none is there. The throw is
 * aimed straight down for the use packet only (26.3's use packet carries the rotation the server snaps to).
 */
public class AutoEXP extends Module {
    private static final int NONE = -1;
    private static final List<EquipmentSlot> HAND_SLOTS = List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND);

    private boolean repairing;
    private int previousSlot = NONE;
    private int throwSlot = NONE;
    private int ticksSinceThrow;

    public AutoEXP() {
        super(ModuleCategory.ITEM, "AutoEXP", "Throws experience bottles to mend your armor");
        this.registerSetting(new ModeSetting("Mode", "Which Mending items to repair", 0, "Armor", "Hands", "Both"));
        this.registerSetting(new NumberSetting<Float>("Start Below", "Starts when a Mending item is below this durability (%)", 60.0F, 1.0F, 99.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Repair To", "Stops once every Mending item reaches this durability (%)", 100.0F, 2.0F, 100.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Delay", "Ticks between throws", 2.0F, 0.0F, 10.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Swap Back", "Selects your previous slot when done", true));
    }

    @Override
    public void onEnable() {
        this.repairing = false;
        this.ticksSinceThrow = 0;
    }

    @Override
    public void onDisable() {
        this.stop();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || mc.gameMode == null) {
            return;
        }
        this.ticksSinceThrow++;

        if (!player.isAlive() || player.isCreative() || player.isSpectator() || mc.gui.screen() != null
                || player.isUsingItem() && !this.repairing) {
            if (this.repairing) {
                this.stop();
            }
            return;
        }

        float threshold = this.repairing ? this.getNumberValueBySettingName("Repair To") : this.getNumberValueBySettingName("Start Below");
        if (!this.anyBelow(player, threshold / 100.0F)) {
            this.stop();
            return;
        }

        if (this.repairing && player.getInventory().getSelectedSlot() != this.throwSlot) {
            this.stop(); // the player picked another slot
            return;
        }

        int slot = this.findHotbarBottle(player);
        if (slot == NONE) {
            this.refillHotbar(player);
            return;
        }

        if (this.ticksSinceThrow <= (int) this.getNumberValueBySettingName("Delay")) {
            return;
        }

        if (!this.repairing) {
            this.repairing = true;
            this.previousSlot = player.getInventory().getSelectedSlot();
        }
        player.getInventory().setSelectedSlot(slot);
        this.throwSlot = slot;

        float pitch = player.getXRot();
        player.setXRot(90.0F);
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        player.setXRot(pitch);
        this.ticksSinceThrow = 0;
    }

    private boolean anyBelow(LocalPlayer player, float fraction) {
        String mode = this.getStringSettingValueByName("Mode");
        if (!"Hands".equals(mode)) {
            for (EquipmentSlot slot : ItemModuleUtil.ARMOR_SLOTS) {
                if (this.needsRepair(player.getItemBySlot(slot), fraction)) {
                    return true;
                }
            }
        }
        if (!"Armor".equals(mode)) {
            for (EquipmentSlot slot : HAND_SLOTS) {
                if (this.needsRepair(player.getItemBySlot(slot), fraction)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean needsRepair(ItemStack stack, float fraction) {
        return stack.isDamaged() && ItemModuleUtil.enchantLevel(stack, Enchantments.MENDING) > 0
                && 1.0F - (float) stack.getDamageValue() / stack.getMaxDamage() < fraction;
    }

    private int findHotbarBottle(LocalPlayer player) {
        Inventory inventory = player.getInventory();
        if (inventory.getItem(inventory.getSelectedSlot()).is(Items.EXPERIENCE_BOTTLE)) {
            return inventory.getSelectedSlot();
        }
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (inventory.getItem(slot).is(Items.EXPERIENCE_BOTTLE)) {
                return slot;
            }
        }
        return NONE;
    }

    /** Swaps a bottle stack from the main inventory into the least valuable hotbar slot. */
    private void refillHotbar(LocalPlayer player) {
        if (!ItemModuleUtil.canUseInventory(ItemModuleUtil.MODE_BASIC) || ItemModuleUtil.ticksSinceClick() < 2) {
            return;
        }
        Inventory inventory = player.getInventory();
        for (int index = Inventory.getSelectionSize(); index < Inventory.INVENTORY_SIZE; index++) {
            if (inventory.getItem(index).is(Items.EXPERIENCE_BOTTLE)) {
                InvManagerUtil.clickSlot(ItemModuleUtil.inventoryIndexToMenuSlot(index), ItemModuleUtil.leastValuableHotbarSlot());
                return;
            }
        }
    }

    private void stop() {
        if (this.repairing && this.previousSlot != NONE && mc.player != null && this.getBooleanValueFromSettingName("Swap Back")) {
            mc.player.getInventory().setSelectedSlot(this.previousSlot);
        }
        this.repairing = false;
        this.previousSlot = NONE;
        this.throwSlot = NONE;
    }
}
