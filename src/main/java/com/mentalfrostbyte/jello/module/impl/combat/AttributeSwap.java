package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

/**
 * Borrows another item's enchantments for a hit: just before the attack it selects the other item, so the hit still
 * deals your weapon's attack damage (the server updates held-item attributes on its next tick) while the other
 * item's enchantments and effects apply (a mace's Breach or Density, Fire Aspect, Looting). Goes back to your weapon
 * a tick later. Runs last, after AutoWeapon and ShieldBypass.
 */
public class AttributeSwap extends Module {
    private int previous = CombatHelper.NONE;
    private int backIn;

    public AttributeSwap() {
        super(ModuleCategory.COMBAT, "AttributeSwap", "Hits with your weapon's damage and another item's enchantments");
        this.registerSetting(new ModeSetting("Swap to", "The item whose enchantments the hit borrows", 0, "Mace", "Most enchanted", "Slot"));
        this.registerSetting(new NumberSetting<Float>("Slot", "The hotbar slot to swap to", 1.0F, 1.0F, 9.0F, 1.0F)
                .setHidden(() -> !this.getStringSettingValueByName("Swap to").equals("Slot")));
        this.registerSetting(new NumberSetting<Float>("Back after", "Ticks before going back to your weapon", 1.0F, 1.0F, 10.0F, 1.0F));
    }

    @Override
    public void onDisable() {
        this.previous = CombatHelper.NONE;
        super.onDisable();
    }

    @EventTarget
    @LowestPriority
    public void onAttack(EventRayTraceResult event) {
        LocalPlayer player = mc.player;
        if (!event.isHovering() || player == null || player.isUsingItem() || this.previous != CombatHelper.NONE) {
            return;
        }
        Inventory inventory = player.getInventory();
        int current = inventory.getSelectedSlot();
        int slot = this.swapSlot(inventory, current);
        if (slot == CombatHelper.NONE || slot == current) {
            return;
        }
        this.previous = current;
        inventory.setSelectedSlot(slot);
        this.backIn = (int) this.getNumberValueBySettingName("Back after");
    }

    private int swapSlot(Inventory inventory, int current) {
        switch (this.getStringSettingValueByName("Swap to")) {
            case "Slot":
                int slot = (int) this.getNumberValueBySettingName("Slot") - 1;
                return inventory.getItem(slot).isEmpty() ? CombatHelper.NONE : slot;
            case "Most enchanted":
                int best = CombatHelper.NONE;
                int bestLevels = inventory.getItem(current).getEnchantments().size();
                for (int i = 0; i < Inventory.getSelectionSize(); i++) {
                    ItemStack stack = inventory.getItem(i);
                    int levels = stack.getEnchantments().size();
                    if (i != current && levels > bestLevels) {
                        bestLevels = levels;
                        best = i;
                    }
                }
                return best;
            default:
                return CombatHelper.findHotbar(Items.MACE);
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (player == null || this.previous == CombatHelper.NONE || --this.backIn > 0) {
            return;
        }
        player.getInventory().setSelectedSlot(this.previous);
        this.previous = CombatHelper.NONE;
    }
}
