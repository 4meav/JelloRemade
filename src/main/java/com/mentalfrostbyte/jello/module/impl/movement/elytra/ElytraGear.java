package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Fireworks;

/**
 * What the autopilot carries: safe rockets (no firework stars: those hurt you when they go off on your back), the worn
 * elytra's uses, and a spare elytra. Rockets are fired the vanilla way, from the offhand or by selecting a hotbar slot
 * for the one use call and selecting back (the game mode sends the real slot again next tick).
 */
final class ElytraGear {
    private static final int CHEST_SLOT = ItemModuleUtil.armorMenuSlot(EquipmentSlot.CHEST);

    private ElytraGear() {
    }

    /** A plain firework rocket: no explosions, so it only pushes. */
    static boolean safeRocket(ItemStack stack) {
        if (!stack.is(Items.FIREWORK_ROCKET)) {
            return false;
        }
        Fireworks fireworks = stack.get(DataComponents.FIREWORKS);
        return fireworks == null || fireworks.explosions().isEmpty();
    }

    /** Safe rockets the autopilot can fire now: the offhand and the hotbar. */
    static int handyRockets(LocalPlayer player) {
        int count = ready(player, player.getOffhandItem()) ? player.getOffhandItem().getCount() : 0;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (ready(player, stack)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /** The most gunpowder in a rocket {@link #fireRocket} may pick. */
    static int rocketPower(LocalPlayer player) {
        int most = power(player, player.getOffhandItem());
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            most = Math.max(most, power(player, player.getInventory().getItem(i)));
        }
        return most;
    }

    private static int power(LocalPlayer player, ItemStack stack) {
        Fireworks fireworks = safeRocket(stack) ? stack.get(DataComponents.FIREWORKS) : null;
        return fireworks == null ? 1 : fireworks.flightDuration();
    }

    /** Safe rockets anywhere on you, for the card and the trip check. */
    static int allRockets(LocalPlayer player) {
        int count = safeRocket(player.getOffhandItem()) ? player.getOffhandItem().getCount() : 0;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inventory.getItem(i);
            if (safeRocket(stack)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /** Fires one safe rocket; false when there is none ready or the wings aren't open (vanilla would refuse). */
    static boolean fireRocket(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || !player.isFallFlying()) {
            return false;
        }
        if (ready(player, player.getOffhandItem())) {
            mc.gameMode.useItem(player, InteractionHand.OFF_HAND);
            return true;
        }
        int best = -1;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (ready(player, stack) && (best < 0 || stack.getCount() > player.getInventory().getItem(best).getCount())) {
                best = i;
            }
        }
        if (best < 0) {
            return false;
        }
        Inventory inventory = player.getInventory();
        int previous = inventory.getSelectedSlot();
        inventory.setSelectedSlot(best);
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        inventory.setSelectedSlot(previous);
        return true;
    }

    /** True while one of your rockets is pushing you. */
    static boolean rocketAttached(LocalPlayer player) {
        return player.isFallFlying() && !player.level().getEntitiesOfClass(FireworkRocketEntity.class,
                player.getBoundingBox().inflate(2.0), rocket -> {
                    Entity owner = rocket.getOwner();
                    return owner == null || owner == player;
                }).isEmpty();
    }

    /** Gliding seconds the worn elytra has left (it stops at one durability); 0 when none is worn. */
    static int elytraUses(LocalPlayer player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!ItemModuleUtil.isElytra(chest)) {
            return 0;
        }
        int remaining = ItemModuleUtil.remainingDurability(chest);
        return remaining == Integer.MAX_VALUE ? Integer.MAX_VALUE : Math.max(0, remaining - 1);
    }

    /** Uses of the freshest elytra in the inventory (not worn), or 0. */
    static int spareUses(LocalPlayer player) {
        int slot = freshestSpare(player.inventoryMenu, 0);
        return slot < 0 ? 0 : ItemModuleUtil.remainingDurability(player.inventoryMenu.getSlot(slot).getItem()) - 1;
    }

    /**
     * Swaps the freshest spare elytra in, as ElytraReplace does: three clicks in one tick, so the chest is never empty
     * when the server ticks you and the glide goes on. False when there is no fresher one or the inventory is busy.
     */
    static boolean swapSpare(LocalPlayer player) {
        InventoryMenu menu = player.inventoryMenu;
        ItemStack worn = menu.getSlot(CHEST_SLOT).getItem();
        if (!ItemModuleUtil.canUseInventory(ItemModuleUtil.MODE_BASIC) || ItemModuleUtil.ticksSinceClick() < 1
                || !menu.getCarried().isEmpty() || ItemModuleUtil.hasBindingCurse(worn)) {
            return false;
        }
        int spare = freshestSpare(menu, ItemModuleUtil.isElytra(worn) ? ItemModuleUtil.remainingDurability(worn) : 0);
        if (spare < 0) {
            return false;
        }
        if (spare >= InventoryMenu.USE_ROW_SLOT_START && spare < InventoryMenu.USE_ROW_SLOT_END) {
            ItemModuleUtil.swap(menu, CHEST_SLOT, spare - InventoryMenu.USE_ROW_SLOT_START);
        } else {
            ItemModuleUtil.clickInventory(spare, 0, ContainerInput.PICKUP);
            ItemModuleUtil.clickInventory(CHEST_SLOT, 0, ContainerInput.PICKUP);
            if (!menu.getCarried().isEmpty()) {
                ItemModuleUtil.clickInventory(spare, 0, ContainerInput.PICKUP);
            }
        }
        return true;
    }

    /** The inventory elytra with the most durability, more than {@code than}; -1 if none. */
    private static int freshestSpare(InventoryMenu menu, int than) {
        int best = -1;
        int bestLeft = than;
        for (int slot = InventoryMenu.INV_SLOT_START; slot < InventoryMenu.USE_ROW_SLOT_END; slot++) {
            ItemStack stack = menu.getSlot(slot).getItem();
            if (ItemModuleUtil.isUsableElytra(stack) && !ItemModuleUtil.hasBindingCurse(stack)) {
                int left = ItemModuleUtil.remainingDurability(stack);
                if (left > bestLeft) {
                    best = slot;
                    bestLeft = left;
                }
            }
        }
        return best;
    }

    private static boolean ready(LocalPlayer player, ItemStack stack) {
        return safeRocket(stack) && !player.getCooldowns().isOnCooldown(stack);
    }
}
