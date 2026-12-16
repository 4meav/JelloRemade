package com.mentalfrostbyte.jello.module.impl.world.workstation;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ItemListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashSet;
import java.util.Set;

/**
 * Takes enchantments off items while a grindstone is open, for the experience (Jello 6, lane j6-world). Only items
 * the "Items" filter allows are ground, one at a time, and each result is taken back out. Curses stay on (the
 * grindstone cannot remove them), so an item with only curses is skipped. The default whitelist is junk from fishing
 * and loot, so worn gear is never ground by accident.
 */
public class AutoGrind extends Module {
	private static final int NO_RESULT_TICKS = 30;

	private final ModeSetting filter;
	private final ItemListSetting items;
	private final NumberSetting<Float> delay;

	private final Set<Item> skipped = new HashSet<>();
	private int containerId = -1;
	private int cooldown;
	private int waitTicks;

	public AutoGrind() {
		super(ModuleCategory.WORLD, "AutoGrind", "Takes enchantments off items at a grindstone for experience");
		this.registerSetting(this.filter = new ModeSetting("Filter", "How the Items list is used", 0, "Whitelist", "Blacklist"));
		this.registerSetting(this.items = new ItemListSetting("Items", "Items to grind (or to keep, with Blacklist)",
				Items.ENCHANTED_BOOK, Items.BOW, Items.FISHING_ROD, Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE,
				Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS, Items.GOLDEN_SWORD, Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE,
				Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS));
		this.registerSetting(this.delay = new NumberSetting<>("Delay", "Ticks between clicks", 3.0F, 1.0F, 20.0F, 1.0F));
	}

	@EventTarget
	public void onUpdate(EventUpdate event) {
		LocalPlayer player = mc.player;
		if (player == null || mc.gameMode == null || !(player.containerMenu instanceof GrindstoneMenu menu)) {
			this.containerId = -1;
			return;
		}
		if (menu.containerId != this.containerId) {
			this.containerId = menu.containerId;
			this.skipped.clear();
			this.cooldown = Math.round(this.delay.getCurrentValue());
		}
		if (this.cooldown > 0) {
			this.cooldown--;
			return;
		}
		if (!menu.getCarried().isEmpty()) {
			return;
		}
		int delayTicks = Math.round(this.delay.getCurrentValue());

		if (menu.getSlot(GrindstoneMenu.RESULT_SLOT).hasItem()) {
			MenuSlots.quickMove(menu, player, GrindstoneMenu.RESULT_SLOT);
			this.cooldown = delayTicks;
			this.waitTicks = 0;
			return;
		}
		ItemStack input = menu.getSlot(GrindstoneMenu.INPUT_SLOT).getItem();
		ItemStack additional = menu.getSlot(GrindstoneMenu.ADDITIONAL_SLOT).getItem();
		if (input.isEmpty() && additional.isEmpty()) {
			int slot = MenuSlots.findInInventory(menu, player, this::wanted);
			if (slot != -1) {
				MenuSlots.quickMove(menu, player, slot);
				this.cooldown = delayTicks;
			}
			return;
		}
		if (++this.waitTicks > NO_RESULT_TICKS) {
			// No result for what is in the grindstone: put it back and leave it.
			int full = input.isEmpty() ? GrindstoneMenu.ADDITIONAL_SLOT : GrindstoneMenu.INPUT_SLOT;
			this.skipped.add(menu.getSlot(full).getItem().getItem());
			MenuSlots.quickMove(menu, player, full);
			this.cooldown = delayTicks;
			this.waitTicks = 0;
		}
	}

	private boolean wanted(ItemStack stack) {
		if (this.skipped.contains(stack.getItem()) || !hasRemovableEnchantment(stack)) {
			return false;
		}
		boolean listed = this.items.contains(stack.getItem());
		return this.filter.getCurrentValue().equals("Whitelist") == listed;
	}

	/** Has an enchantment (or, on a book, a stored one) that is not a curse. */
	private static boolean hasRemovableEnchantment(ItemStack stack) {
		ItemEnchantments enchantments = stack.getEnchantments();
		if (enchantments.isEmpty()) {
			enchantments = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
		}
		return enchantments.keySet().stream().anyMatch(holder -> !holder.is(EnchantmentTags.CURSE));
	}
}
