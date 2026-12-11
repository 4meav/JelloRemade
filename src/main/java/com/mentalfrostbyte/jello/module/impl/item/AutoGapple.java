package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.item.autogapple.BasicAutoGapple;
import com.mentalfrostbyte.jello.module.impl.item.autogapple.HypixelAutoGapple;
import com.mentalfrostbyte.jello.module.settings.impl.*;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * AutoGapple: eats a golden apple at low health. Modes: Basic (ported) and Hypixel (still {@code @InDevelopment}).
 * Upstream: module.impl.item.AutoGapple.
 */
public class AutoGapple extends ModuleWithModuleSettings {
	/** Hotbar slot 5, where upstream put a golden apple from the main inventory. */
	private static final int REFILL_HOTBAR_SLOT = 4;

	public AutoGapple() {
		super(ModuleCategory.ITEM, "AutoGapple", "Automatically eat golden apples", new BasicAutoGapple(), new HypixelAutoGapple());
		this.registerSetting(new NumberSetting<Float>("Health", "Maximum health before eating gapple.", 7.0F, 0.5F, 10.0F, 0.5F));
	}

	/** Hotbar slot (0-8) of a golden or enchanted golden apple, or -1 (upstream {@code findGappleSlot(false)}). */
	public static int findHotbarGapple(LocalPlayer player) {
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
			if (isGapple(inventory.getItem(slot))) {
				return slot;
			}
		}
		return -1;
	}

	/**
	 * Swaps a golden apple from the main inventory into hotbar slot 5, as upstream; false when there is none or the
	 * inventory cannot be clicked now.
	 */
	public static boolean moveGappleToHotbar(LocalPlayer player) {
		if (!ItemModuleUtil.canUseInventory(ItemModuleUtil.MODE_BASIC) || ItemModuleUtil.ticksSinceClick() < 1) {
			return false;
		}

		Inventory inventory = player.getInventory();
		for (int index = Inventory.getSelectionSize(); index < Inventory.INVENTORY_SIZE; index++) {
			if (isGapple(inventory.getItem(index))) {
				InvManagerUtil.clickSlot(ItemModuleUtil.inventoryIndexToMenuSlot(index), REFILL_HOTBAR_SLOT);
				return true;
			}
		}
		return false;
	}

	public static boolean isGapple(ItemStack stack) {
		return stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE);
	}
}
