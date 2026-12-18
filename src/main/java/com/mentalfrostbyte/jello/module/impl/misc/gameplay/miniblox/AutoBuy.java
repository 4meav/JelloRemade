package com.mentalfrostbyte.jello.module.impl.misc.gameplay.miniblox;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.GamePlayChat;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Miniblox bed wars shop: buys the enabled sword and armour tiers and team upgrades with "/buy" and "/upgrade" as soon
 * as the inventory holds the price. The settings are the Miniblox mode's (upstream kept them as static fields here).
 * <p>Fixes vs upstream: removing a bought item while iterating the list threw; prices were compared with the sum of
 * stack <em>sizes</em> instead of item counts; an upgrade was dropped after its first level (the next-price step
 * always reported "maxed"); a death was never seen (the death event is not fired in this port), so the lists reset when
 * the player dies; at most one shop command per {@value #COOLDOWN_TICKS} ticks, since the inventory updates a few
 * ticks after a purchase and upstream repeated it every tick meanwhile. Tiers are in list order (cheapest first)
 * instead of being sorted by armour and damage values.
 */
public final class AutoBuy {
	private static final int COOLDOWN_TICKS = 10;

	private final BooleanSetting sword;
	private final BooleanSetting armor;
	private final BooleanSetting upgrades;
	private final List<ShopItem> allSwords;
	private final List<ShopItem> allArmor;
	private final List<ShopUpgrade> allUpgrades;
	private final List<ShopItem> swords = new ArrayList<>();
	private final List<ShopItem> armorItems = new ArrayList<>();
	private final List<ShopUpgrade> upgradeList = new ArrayList<>();
	private int cooldown;
	private boolean wasDead;

	/** The settings in upstream's registration order: armour group, sword group, upgrade group. */
	public AutoBuy(BooleanSetting armor, BooleanSetting chainmailArmor, BooleanSetting ironArmor, BooleanSetting diamondArmor,
				   BooleanSetting sword, BooleanSetting stoneSword, BooleanSetting ironSword, BooleanSetting diamondSword,
				   BooleanSetting upgrades, BooleanSetting sharpness, BooleanSetting protection, BooleanSetting haste,
				   BooleanSetting healPool, BooleanSetting forge) {
		this.sword = sword;
		this.armor = armor;
		this.upgrades = upgrades;
		this.allSwords = List.of(
			new ShopItem(Items.STONE_SWORD, 10, Items.IRON_INGOT, stoneSword),
			new ShopItem(Items.IRON_SWORD, 7, Items.GOLD_INGOT, ironSword),
			new ShopItem(Items.DIAMOND_SWORD, 4, Items.EMERALD, diamondSword));
		this.allArmor = List.of(
			new ShopItem(Items.CHAINMAIL_CHESTPLATE, 24, Items.IRON_INGOT, chainmailArmor),
			new ShopItem(Items.IRON_CHESTPLATE, 12, Items.GOLD_INGOT, ironArmor),
			new ShopItem(Items.DIAMOND_CHESTPLATE, 6, Items.EMERALD, diamondArmor));
		int[] fourEightSixteen = {4, 8, 16};
		this.allUpgrades = List.of(
			new ShopUpgrade("sharpness", fourEightSixteen, sharpness),
			new ShopUpgrade("protection", fourEightSixteen, protection),
			new ShopUpgrade("haste", new int[]{2, 4}, haste),
			new ShopUpgrade("healPool", new int[]{1}, healPool),
			new ShopUpgrade("forge", new int[]{2, 4, 6, 8}, forge));
		this.reset(true);
	}

	/** A new world (a new game): everything can be bought again, upgrades included. */
	public void onWorldLoad() {
		this.reset(true);
	}

	public void onTick() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		boolean dead = player.isDeadOrDying();
		if (dead && !this.wasDead) {
			this.reset(false); // Items are lost on death; team upgrades are kept.
		}
		this.wasDead = dead;
		if (dead || --this.cooldown > 0) {
			return;
		}

		if (this.sword.getCurrentValue() && this.buyNext(player, this.swords)) {
			return;
		}
		if (this.armor.getCurrentValue() && this.buyNext(player, this.armorItems)) {
			return;
		}
		if (this.upgrades.getCurrentValue()) {
			for (Iterator<ShopUpgrade> it = this.upgradeList.iterator(); it.hasNext(); ) {
				ShopUpgrade upgrade = it.next();
				if (upgrade.shouldBuy(player)) {
					Client.getInstance().notificationManager.send(new Notification("AutoBuy", JelloText.t("modtext.autobuy.upgrading", "Upgrading {0}", upgrade.name)));
					GamePlayChat.send("/upgrade " + upgrade.name);
					if (!upgrade.nextLevel()) {
						it.remove();
					}
					this.cooldown = COOLDOWN_TICKS;
					return;
				}
			}
		}
	}

	private boolean buyNext(LocalPlayer player, List<ShopItem> items) {
		for (Iterator<ShopItem> it = items.iterator(); it.hasNext(); ) {
			ShopItem shopItem = it.next();
			if (shopItem.shouldBuy(player)) {
				String name = BuiltInRegistries.ITEM.getKey(shopItem.item).getPath();
				Client.getInstance().notificationManager.send(new Notification("AutoBuy", JelloText.t("modtext.autobuy.buying", "Buying {0}", name), 5000));
				GamePlayChat.send("/buy " + name);
				it.remove(); // Bought: don't buy it again until the lists reset.
				this.cooldown = COOLDOWN_TICKS;
				return true;
			}
		}
		return false;
	}

	private void reset(boolean resetUpgrades) {
		this.swords.clear();
		this.swords.addAll(this.allSwords);
		this.armorItems.clear();
		this.armorItems.addAll(this.allArmor);
		if (resetUpgrades) {
			this.upgradeList.clear();
			for (ShopUpgrade upgrade : this.allUpgrades) {
				upgrade.level = 0;
				this.upgradeList.add(upgrade);
			}
		}
		this.cooldown = 0;
	}

	private static int count(LocalPlayer player, Item item) {
		Inventory inventory = player.getInventory();
		int count = 0;
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.is(item)) {
				count += stack.getCount();
			}
		}
		return count;
	}

	private record ShopItem(Item item, int cost, Item currency, BooleanSetting setting) {
		boolean shouldBuy(LocalPlayer player) {
			return this.setting.getCurrentValue() && count(player, this.currency) >= this.cost && count(player, this.item) == 0;
		}
	}

	private static final class ShopUpgrade {
		final String name;
		final int[] costs;
		final BooleanSetting setting;
		int level;

		ShopUpgrade(String name, int[] costs, BooleanSetting setting) {
			this.name = name;
			this.costs = costs;
			this.setting = setting;
		}

		boolean shouldBuy(LocalPlayer player) {
			return this.setting.getCurrentValue() && count(player, Items.DIAMOND) >= this.costs[this.level];
		}

		/** Moves to the next level's price; false when this was the last level. */
		boolean nextLevel() {
			return ++this.level < this.costs.length;
		}
	}
}
