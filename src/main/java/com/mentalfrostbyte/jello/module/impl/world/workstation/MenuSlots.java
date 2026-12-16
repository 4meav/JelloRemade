package com.mentalfrostbyte.jello.module.impl.world.workstation;

import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/** Slot helpers for the workstation modules (enchanting table, grindstone, anvil); lane j6-world. */
final class MenuSlots {
	private MenuSlots() {
	}

	/** Menu index of the first player-inventory slot holding a stack that matches {@code filter}, or -1. */
	static int findInInventory(AbstractContainerMenu menu, Player player, Predicate<ItemStack> filter) {
		Inventory inventory = player.getInventory();
		for (int index = 0; index < menu.slots.size(); index++) {
			Slot slot = menu.slots.get(index);
			if (slot.container == inventory && slot.hasItem() && filter.test(slot.getItem())) {
				return index;
			}
		}
		return -1;
	}

	/** A shift click on menu slot {@code index}. */
	static void quickMove(AbstractContainerMenu menu, Player player, int index) {
		InvManagerUtil.clickSlot(menu.containerId, index, 0, ContainerInput.QUICK_MOVE, player);
	}
}
