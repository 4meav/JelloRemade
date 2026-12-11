package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New module (no upstream code): before an attack, selects the hotbar item that deals the most base attack damage
 * (the item's main-hand attack-damage modifiers on top of the player's base damage). Enchantment bonuses are not
 * counted: they depend on the target and are computed server-side.
 * <p>
 * Runs for the player's own hits ({@link EventRayTraceResult}, fired before the attack packet, so the slot change
 * is sent first) and for KillAura, which calls {@link #selectWeaponFor} before its attack-charge check.
 * Stays on the current item when nothing is strictly better, and never switches while an item is in use.
 */
// Written; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class AutoWeapon extends Module {
    public AutoWeapon() {
        super(ModuleCategory.COMBAT, "AutoWeapon", "Switches to your best weapon when you attack");
    }

    @EventTarget
    public void onAttack(EventRayTraceResult event) {
        if (event.isHovering()) {
            this.selectWeaponFor(event.getEntity());
        }
    }

    /** Selects the best hotbar weapon for hitting {@code target}; no-op when the current item is already the best. */
    public void selectWeaponFor(Entity target) {
        LocalPlayer player = mc.player;
        if (player == null || target == null || player.isUsingItem()) {
            return;
        }

        Inventory inventory = player.getInventory();
        int current = inventory.getSelectedSlot();
        int best = current;
        double bestDamage = attackDamage(player, inventory.getItem(current));
        for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
            double damage = attackDamage(player, inventory.getItem(slot));
            if (damage > bestDamage) {
                bestDamage = damage;
                best = slot;
            }
        }

        if (best != current) {
            inventory.setSelectedSlot(best);
        }
    }

    private static double attackDamage(LocalPlayer player, ItemStack stack) {
        double base = player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
        if (stack.isEmpty()) {
            return base;
        }
        return stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
                .compute(Attributes.ATTACK_DAMAGE, base, EquipmentSlot.MAINHAND);
    }
}
