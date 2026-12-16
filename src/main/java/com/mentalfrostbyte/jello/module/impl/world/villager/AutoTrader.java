package com.mentalfrostbyte.jello.module.impl.world.villager;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ItemListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Trades with a villager or wandering trader while its trade screen is open (Jello 6, lane j6-world). Every offer that
 * gives an item in "Buy" or takes an item in "Sell" is traded as often as stock and payment allow, the same way a
 * shift click on the result slot does after picking the trade.
 */
public class AutoTrader extends Module {
	private final ItemListSetting buy;
	private final ItemListSetting sell;
	private final NumberSetting<Float> delay;
	private final BooleanSetting closeWhenDone;

	private int cooldown;
	private int containerId = -1;
	private boolean traded;

	public AutoTrader() {
		super(ModuleCategory.WORLD, "AutoTrader", "Trades with villagers while their trade screen is open");
		this.registerSetting(this.buy = new ItemListSetting("Buy", "Offers that give these items are bought"));
		this.registerSetting(this.sell = new ItemListSetting("Sell", "Offers that take these items are sold",
				Items.PAPER, Items.WHEAT, Items.CARROT, Items.POTATO, Items.STRING, Items.ROTTEN_FLESH));
		this.registerSetting(this.delay = new NumberSetting<>("Delay", "Ticks between trades", 3.0F, 1.0F, 20.0F, 1.0F));
		this.registerSetting(this.closeWhenDone = new BooleanSetting("Close when done", "Close the screen when nothing is left to trade", false));
	}

	@EventTarget
	public void onUpdate(EventUpdate event) {
		LocalPlayer player = mc.player;
		if (player == null || mc.gameMode == null || !(player.containerMenu instanceof MerchantMenu menu)) {
			this.containerId = -1;
			return;
		}
		if (menu.containerId != this.containerId) {
			this.containerId = menu.containerId;
			this.traded = false;
			this.cooldown = Math.round(this.delay.getCurrentValue());
		}
		if (this.cooldown > 0) {
			this.cooldown--;
			return;
		}
		if (!menu.getCarried().isEmpty()) {
			return;
		}

		MerchantOffers offers = menu.getOffers();
		for (int index = 0; index < offers.size(); index++) {
			MerchantOffer offer = offers.get(index);
			if (offer.isOutOfStock() || !this.wanted(offer) || !this.canPay(player.getInventory(), offer)) {
				continue;
			}
			menu.setSelectionHint(index);
			menu.tryMoveItems(index);
			player.connection.send(new ServerboundSelectTradePacket(index));
			InvManagerUtil.clickSlot(menu.containerId, 2, 0, ContainerInput.QUICK_MOVE, player);
			this.traded = true;
			this.cooldown = Math.round(this.delay.getCurrentValue());
			return;
		}
		if (this.traded && this.closeWhenDone.getCurrentValue()) {
			this.traded = false;
			player.closeContainer();
		}
	}

	private boolean wanted(MerchantOffer offer) {
		return this.buy.contains(offer.getResult().getItem())
				|| this.sell.contains(offer.getCostA().getItem())
				|| !offer.getCostB().isEmpty() && this.sell.contains(offer.getCostB().getItem());
	}

	/** The payment (with the villager's current price) is in the inventory. */
	private boolean canPay(Inventory inventory, MerchantOffer offer) {
		return this.has(inventory, offer.getCostA()) && (offer.getCostB().isEmpty() || this.has(inventory, offer.getCostB()));
	}

	private boolean has(Inventory inventory, ItemStack cost) {
		int count = 0;
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (ItemStack.isSameItem(stack, cost)) {
				count += stack.getCount();
			}
		}
		return count >= cost.getCount();
	}
}
