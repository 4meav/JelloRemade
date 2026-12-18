package com.mentalfrostbyte.jello.module.impl.world.villager;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockBreaker;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.impl.world.construct.ConstructInventory;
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
	private static final int OFFERS_TIMEOUT = 60;
	private static final int JOB_TIMEOUT = 600;

	private enum Stage { OPEN, WAIT_OFFERS, BREAK, WAIT_JOBLESS, PLACE, WAIT_JOB }

	private final StringListSetting books;
	private final NumberSetting<Float> maxPrice;
	private final BooleanSetting maxLevelOnly;
	private final BooleanSetting lockTrade;
	private final BooleanSetting rotate;

	private final BlockBreaker breaker = new BlockBreaker();
	private volatile @Nullable ClientboundMerchantOffersPacket offers;
	private @Nullable Villager villager;
	private @Nullable BlockPos lectern;
	private Stage stage = Stage.OPEN;
	private int stageTicks;
	private int rerolls;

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
		this.villager = null;
		this.lectern = null;
		this.offers = null;
		this.rerolls = 0;
		this.setStage(Stage.OPEN);
	}

	@Override
	public void onDisable() {
		this.breaker.abort(mc, mc.player, mc.level);
		this.villager = null;
		this.lectern = null;
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		// Netty thread: hand the offers to the next tick.
		if (event.getPacket() instanceof ClientboundMerchantOffersPacket packet && this.stage == Stage.WAIT_OFFERS) {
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
		if (this.villager == null || this.lectern == null) {
			if (!this.findSetup(player, level)) {
				WorldActions.chat(this.getName(), JelloText.t("modtext.autolibrarian.setup", "stand next to a villager and its lectern, with spare lecterns"));
				this.setEnabled(false);
				return;
			}
		}
		Villager target = this.villager;
		BlockPos lecternPos = this.lectern;
		if (target.isRemoved() || player.distanceTo(target) > VILLAGER_RANGE) {
			WorldActions.chat(this.getName(), JelloText.t("modtext.autolibrarian.lost", "lost the villager"));
			this.setEnabled(false);
			return;
		}
		this.stageTicks++;

		switch (this.stage) {
			case OPEN -> {
				if (!this.isLibrarian(target)) {
					this.setStage(Stage.WAIT_JOB);
					return;
				}
				if (!WorldActions.canReach(player, target, player.entityInteractionRange())) {
					return;
				}
				this.offers = null;
				this.aim(event, target.getEyePosition());
				event.attackPost(() -> WorldActions.interact(player, target));
				this.setStage(Stage.WAIT_OFFERS);
			}
			case WAIT_OFFERS -> {
				ClientboundMerchantOffersPacket packet = this.offers;
				if (packet == null) {
					if (this.stageTicks > OFFERS_TIMEOUT) {
						this.setStage(Stage.OPEN);
					}
					return;
				}
				this.offers = null;
				this.checkOffers(player, packet);
			}
			case BREAK -> {
				if (!level.getBlockState(lecternPos).is(Blocks.LECTERN)) {
					this.breaker.abort(mc, player, level);
					this.setStage(Stage.WAIT_JOBLESS);
					return;
				}
				this.aim(event, Vec3.atCenterOf(lecternPos));
				if (this.breaker.isActive()) {
					event.attackPost(() -> this.breaker.tick(mc, player, level));
				} else {
					WorldActions.holdSlot(player, ConstructInventory.toolFor(player, level.getBlockState(lecternPos), 1));
					event.attackPost(() -> this.breaker.start(mc, player, level, lecternPos, WorldActions.faceToward(player, lecternPos)));
				}
			}
			case WAIT_JOBLESS -> {
				if (!this.isLibrarian(target)) {
					this.setStage(Stage.PLACE);
				} else if (this.stageTicks > JOB_TIMEOUT) {
					WorldActions.chat(this.getName(), JelloText.t("modtext.autolibrarian.keepsJob", "the villager keeps its job; it has probably been traded with"));
					this.setEnabled(false);
				}
			}
			case PLACE -> {
				if (level.getBlockState(lecternPos).is(Blocks.LECTERN)) {
					this.setStage(Stage.WAIT_JOB);
					return;
				}
				if (!WorldActions.has(player, stack -> stack.is(Items.LECTERN))) {
					if (this.stageTicks > 100) {
						WorldActions.chat(this.getName(), JelloText.t("modtext.autolibrarian.noLectern", "no lectern in the inventory"));
						this.setEnabled(false);
					}
					return;
				}
				BlockPlacer.Target place = WorldActions.placeTarget(player, lecternPos, false);
				if (place == null || !WorldActions.canPlaceAt(level, lecternPos) || !WorldActions.hold(player, stack -> stack.is(Items.LECTERN))) {
					return;
				}
				this.aim(event, place.hit());
				event.attackPost(() -> WorldActions.place(player, place));
			}
			case WAIT_JOB -> {
				if (this.isLibrarian(target)) {
					this.setStage(Stage.OPEN);
				} else if (!level.getBlockState(lecternPos).is(Blocks.LECTERN)) {
					this.setStage(Stage.PLACE);
				} else if (this.stageTicks > JOB_TIMEOUT) {
					WorldActions.chat(this.getName(), JelloText.t("modtext.autolibrarian.noTake", "the villager did not take the lectern"));
					this.setEnabled(false);
				}
			}
		}
	}

	private void checkOffers(LocalPlayer player, ClientboundMerchantOffersPacket packet) {
		if (packet.getVillagerXp() > 0) {
			WorldActions.chat(this.getName(), JelloText.t("modtext.autolibrarian.fixed", "this villager has been traded with, so its offers are fixed"));
			this.setEnabled(false);
			return;
		}
		this.rerolls++;
		MerchantOffers list = packet.getOffers();
		for (int index = 0; index < list.size(); index++) {
			MerchantOffer offer = list.get(index);
			String match = this.matchingBook(offer);
			if (match != null) {
				WorldActions.chat(this.getName(), JelloText.t("modtext.autolibrarian.found", "found {0} for {1} emeralds after {2} tries", match, offer.getCostA().getCount(), this.rerolls));
				if (this.lockTrade.getCurrentValue()) {
					this.buy(player, packet.getContainerId(), index);
				}
				this.setEnabled(false);
				return;
			}
		}
		WorldActions.chat(this.getName(), JelloText.t("modtext.autolibrarian.try", "try {0}: {1}", this.rerolls, this.describeBooks(list)));
		player.closeContainer();
		this.setStage(Stage.BREAK);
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

	private boolean isLibrarian(Villager villager) {
		return villager.getVillagerData().profession().is(VillagerProfession.LIBRARIAN);
	}

	/** The nearest unemployed or librarian villager and the lectern nearest to it within reach. */
	private boolean findSetup(LocalPlayer player, ClientLevel level) {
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
			return false;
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
		if (lecternPos == null) {
			return false;
		}
		this.villager = best;
		this.lectern = lecternPos;
		return true;
	}

	private void aim(EventMotion event, Vec3 target) {
		if (this.rotate.getCurrentValue()) {
			WorldActions.aim(event, target);
		}
	}

	private void setStage(Stage stage) {
		this.stage = stage;
		this.stageTicks = 0;
	}
}
