package com.mentalfrostbyte.jello.module.impl.world.villager;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;
import java.util.Locale;

/**
 * Rerolls a librarian until it offers a book you want (Jello 6, lane j6-world). Stand next to a villager that has not
 * been traded with and the lectern it works at, with spare lecterns and an axe in the inventory. The module opens the
 * villager's trades and reads them; when no offer matches it breaks the lectern, waits for the villager to lose its
 * job, puts the lectern back and waits for it to become a librarian again. It stops when a wanted book is offered at
 * or below "Max price" (and, with "Lock trade", buys it once so the offer stays).
 * <p>Books are enchantment ids such as {@code mending} or {@code minecraft:fire_aspect}.
 */
public class AutoLibrarian extends Module {
	private static final double VILLAGER_RANGE = 6.0;

	private final StringListSetting books;
	private final NumberSetting<Float> maxPrice;
	private final BooleanSetting maxLevelOnly;
	private final BooleanSetting lockTrade;
	private final BooleanSetting rotate;

	private volatile @Nullable ClientboundMerchantOffersPacket offers;
	private volatile @Nullable LibrarianReroll reroll;

	public AutoLibrarian() {
		super(ModuleCategory.WORLD, "AutoLibrarian", "Rerolls a librarian until it offers the book you want");
		this.registerSetting(this.books = new StringListSetting("Books", "Enchantments to look for, like mending or minecraft:unbreaking", "mending"));
		this.registerSetting(this.maxPrice = new NumberSetting<>("Max price", "Most emeralds the book may cost", 64.0F, 5.0F, 64.0F, 1.0F));
		this.registerSetting(this.maxLevelOnly = new BooleanSetting("Max level only", "Only accept the enchantment's highest level", true));
		this.registerSetting(this.lockTrade = new BooleanSetting("Lock trade", "Buy the book once so the villager keeps the offer", false));
		this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Face the villager and lectern", true));
	}

	@Override
	public void onEnable() {
		this.reroll = null;
		this.offers = null;
	}

	@Override
	public void onDisable() {
		LibrarianReroll reroll = this.reroll;
		if (reroll != null) {
			reroll.stop(mc.player, mc.level);
		}
		this.reroll = null;
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		// Netty thread: hand the offers to the next tick.
		LibrarianReroll reroll = this.reroll;
		if (event.getPacket() instanceof ClientboundMerchantOffersPacket packet && reroll != null && reroll.reading()) {
			this.offers = packet;
		}
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null) {
			return;
		}
		LibrarianReroll reroll = this.reroll;
		if (reroll == null) {
			reroll = this.findSetup(player, level);
			if (reroll == null) {
				this.end(JelloText.t("modtext.autolibrarian.setup", "stand next to a villager and its lectern, with spare lecterns"));
				return;
			}
			this.reroll = reroll;
		}
		switch (reroll.tick(player, level, new MotionHands(event))) {
			case RUNNING -> {
			}
			case LOST -> this.end(JelloText.t("modtext.autolibrarian.lost", "lost the villager"));
			case KEEPS_JOB -> this.end(JelloText.t("modtext.autolibrarian.keepsJob", "the villager keeps its job; it has probably been traded with"));
			case NO_LECTERN -> this.end(JelloText.t("modtext.autolibrarian.noLectern", "no lectern in the inventory"));
			case NO_TAKE -> this.end(JelloText.t("modtext.autolibrarian.noTake", "the villager did not take the lectern"));
			case FIXED -> this.end(JelloText.t("modtext.autolibrarian.fixed", "this villager has been traded with, so its offers are fixed"));
			case FOUND -> {
				WorldActions.chat(this.getName(), JelloText.t("modtext.autolibrarian.found", "found {0} for {1} emeralds after {2} tries", reroll.match(),
						reroll.price(), reroll.tries()));
				if (this.lockTrade.getCurrentValue()) {
					this.buy(player, reroll.containerId(), reroll.index());
				}
				this.setEnabled(false);
			}
			case NO_LUCK, BLOCKED -> this.setEnabled(false); // the module sets no limits
		}
	}

	private void end(String why) {
		WorldActions.chat(this.getName(), why);
		this.setEnabled(false);
	}

	/** Turns and clicks with the movement packet, and reads the offers from their packet. */
	private final class MotionHands implements LibrarianReroll.Hands {
		private final EventMotion event;

		MotionHands(EventMotion event) {
			this.event = event;
		}

		@Override
		public boolean aim(Vec3 target) {
			if (AutoLibrarian.this.rotate.getCurrentValue()) {
				WorldActions.aim(this.event, target);
			}
			return true;
		}

		@Override
		public void act(Runnable click) {
			this.event.attackPost(click);
		}

		@Override
		public void open(LocalPlayer player, Villager villager) {
			AutoLibrarian.this.offers = null;
			this.event.attackPost(() -> WorldActions.interact(player, villager));
		}

		@Override
		public LibrarianReroll.@Nullable Trades trades() {
			ClientboundMerchantOffersPacket packet = AutoLibrarian.this.offers;
			if (packet == null) {
				return null;
			}
			AutoLibrarian.this.offers = null;
			return new LibrarianReroll.Trades(packet.getVillagerXp(), packet.getOffers(), packet.getContainerId());
		}

		@Override
		public void tried(int tries, MerchantOffers offers) {
			WorldActions.chat(AutoLibrarian.this.getName(), JelloText.t("modtext.autolibrarian.try", "try {0}: {1}", tries, AutoLibrarian.this.describeBooks(offers)));
		}
	}

	/**
	 * Selects the trade and takes one result into an empty inventory slot, as clicking the trade, its result slot and
	 * then an empty slot does (a shift click would buy as many as the payment allows).
	 */
	private void buy(LocalPlayer player, int containerId, int index) {
		if (!(player.containerMenu instanceof MerchantMenu menu) || menu.containerId != containerId) {
			return;
		}
		int empty = -1;
		for (int slot = 3; slot < menu.slots.size(); slot++) {
			if (!menu.slots.get(slot).hasItem()) {
				empty = slot;
				break;
			}
		}
		if (empty == -1) {
			WorldActions.chat(this.getName(), JelloText.t("modtext.autolibrarian.inventoryFull", "inventory full, not buying"));
			return;
		}
		menu.setSelectionHint(index);
		menu.tryMoveItems(index);
		player.connection.send(new ServerboundSelectTradePacket(index));
		InvManagerUtil.clickSlot(containerId, 2, 0, ContainerInput.PICKUP, player);
		InvManagerUtil.clickSlot(containerId, empty, 0, ContainerInput.PICKUP, player);
	}

	/** "name level" of the wanted enchantment on an affordable book offer, or null. */
	private @Nullable String matchingBook(MerchantOffer offer) {
		ItemStack result = offer.getResult();
		if (!result.is(Items.ENCHANTED_BOOK) || offer.getCostA().getCount() > Math.round(this.maxPrice.getCurrentValue())) {
			return null;
		}
		ItemEnchantments enchantments = result.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
		List<String> wanted = this.books.getCurrentValue().stream().map(AutoLibrarian::normalise).toList();
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
			String id = entry.getKey().getRegisteredName();
			if (!wanted.contains(id)) {
				continue;
			}
			if (this.maxLevelOnly.getCurrentValue() && entry.getIntValue() < entry.getKey().value().getMaxLevel()) {
				continue;
			}
			return id + " " + entry.getIntValue();
		}
		return null;
	}

	private String describeBooks(MerchantOffers list) {
		StringBuilder text = new StringBuilder();
		for (MerchantOffer offer : list) {
			ItemEnchantments enchantments = offer.getResult().getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
			for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
				if (!text.isEmpty()) {
					text.append(", ");
				}
				text.append(entry.getKey().getRegisteredName()).append(' ').append(entry.getIntValue())
						.append(JelloText.t("modtext.autolibrarian.cost", " ({0} emeralds)", offer.getCostA().getCount()));
			}
		}
		return text.isEmpty() ? JelloText.t("modtext.autolibrarian.noBook", "no book") : text.toString();
	}

	private static String normalise(String name) {
		String id = name.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
		return id.contains(":") ? id : "minecraft:" + id;
	}

	/** The nearest unemployed or librarian villager and the lectern nearest to it within reach. */
	private @Nullable LibrarianReroll findSetup(LocalPlayer player, ClientLevel level) {
		Villager best = null;
		double bestDistance = VILLAGER_RANGE;
		for (Villager candidate : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(VILLAGER_RANGE))) {
			var profession = candidate.getVillagerData().profession();
			if (candidate.isBaby() || !profession.is(VillagerProfession.LIBRARIAN) && !profession.is(VillagerProfession.NONE)) {
				continue;
			}
			double distance = player.distanceTo(candidate);
			if (distance < bestDistance) {
				best = candidate;
				bestDistance = distance;
			}
		}
		if (best == null) {
			return null;
		}
		BlockPos feet = player.blockPosition();
		BlockPos lecternPos = null;
		double lecternDistance = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-5, -2, -5), feet.offset(5, 3, 5))) {
			if (level.getBlockState(pos).is(Blocks.LECTERN) && WorldActions.inReach(player, pos)) {
				double distance = pos.distToCenterSqr(best.position());
				if (distance < lecternDistance) {
					lecternPos = pos.immutable();
					lecternDistance = distance;
				}
			}
		}
		return lecternPos == null ? null : new LibrarianReroll(best, lecternPos, this::matchingBook, VILLAGER_RANGE, 0, false);
	}
}
