package com.mentalfrostbyte.jello.module.impl.world.workstation;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ItemListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashSet;
import java.util.Set;

/**
 * Enchants items while an enchanting table is open (Jello 6, lane j6-world): puts the next unenchanted item from
 * "Items" (any enchantable item when the list is empty) and lapis in the table, picks the chosen offer once you have
 * the levels and lapis for it, and takes the enchanted item back out. Items the table offers nothing for are skipped.
 */
public class AutoEnchant extends Module {
	private static final int NO_OFFER_TICKS = 40;

	private final ModeSetting option;
	private final ItemListSetting items;
	private final NumberSetting<Float> delay;

	private final Set<Item> skipped = new HashSet<>();
	private int containerId = -1;
	private int cooldown;
	private int waitTicks;

	public AutoEnchant() {
		super(ModuleCategory.WORLD, "AutoEnchant", "Enchants items while an enchanting table is open");
		this.registerSetting(this.option = new ModeSetting("Option", "Which of the three offers to take", 3, "Top", "Middle", "Bottom", "Best affordable"));
		this.registerSetting(this.items = new ItemListSetting("Items", "Items to enchant (empty: any enchantable item)", Items.BOOK));
		this.registerSetting(this.delay = new NumberSetting<>("Delay", "Ticks between clicks", 4.0F, 1.0F, 20.0F, 1.0F));
	}

	@EventTarget
	public void onUpdate(EventUpdate event) {
		LocalPlayer player = mc.player;
		if (player == null || mc.gameMode == null || !(player.containerMenu instanceof EnchantmentMenu menu)) {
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

		ItemStack item = menu.getSlot(0).getItem();
		if (!item.isEmpty() && (item.isEnchanted() || item.is(Items.ENCHANTED_BOOK))) {
			MenuSlots.quickMove(menu, player, 0);
			this.cooldown = delayTicks;
			return;
		}
		if (item.isEmpty()) {
			this.waitTicks = 0;
			int slot = MenuSlots.findInInventory(menu, player, this::wanted);
			if (slot != -1) {
				MenuSlots.quickMove(menu, player, slot);
				this.cooldown = delayTicks;
			}
			return;
		}

		boolean creative = player.getAbilities().instabuild;
		if (menu.getGoldCount() < 3 && !creative) {
			int lapis = MenuSlots.findInInventory(menu, player, stack -> stack.is(Items.LAPIS_LAZULI));
			if (lapis != -1) {
				MenuSlots.quickMove(menu, player, lapis);
				this.cooldown = delayTicks;
				return;
			}
		}

		int choice = this.choose(menu, player.experienceLevel, creative);
		if (choice >= 0) {
			mc.gameMode.handleInventoryButtonClick(menu.containerId, choice);
			this.cooldown = delayTicks;
			this.waitTicks = 0;
		} else if (menu.costs[0] == 0 && menu.costs[1] == 0 && menu.costs[2] == 0 && ++this.waitTicks > NO_OFFER_TICKS) {
			// The table offers nothing for this item: take it back out and leave it.
			this.skipped.add(item.getItem());
			MenuSlots.quickMove(menu, player, 0);
			this.cooldown = delayTicks;
			this.waitTicks = 0;
		}
	}

	private boolean wanted(ItemStack stack) {
		return stack.isEnchantable() && !stack.isEnchanted() && !this.skipped.contains(stack.getItem())
				&& (this.items.getCurrentValue().isEmpty() || this.items.contains(stack.getItem()));
	}

	/** The offer to take now (0-2), or -1 to wait for levels, lapis or offers. */
	private int choose(EnchantmentMenu menu, int levels, boolean creative) {
		int wanted = this.option.getModeIndex();
		if (wanted < 3) {
			return this.affordable(menu, wanted, levels, creative) ? wanted : -1;
		}
		for (int i = 2; i >= 0; i--) {
			if (this.affordable(menu, i, levels, creative)) {
				return i;
			}
		}
		return -1;
	}

	private boolean affordable(EnchantmentMenu menu, int index, int levels, boolean creative) {
		int cost = menu.costs[index];
		return cost > 0 && (creative || levels >= cost && menu.getGoldCount() >= index + 1);
	}
}
