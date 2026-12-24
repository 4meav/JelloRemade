package com.mentalfrostbyte.jello.module.impl.world.villager;

import com.mentalfrostbyte.jello.module.impl.world.construct.BlockBreaker;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.impl.world.construct.ConstructInventory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.function.Function;

/**
 * Rerolls one librarian at one lectern until it offers a wanted book: opens its trades, and when none fits breaks the
 * lectern, waits for the villager to lose its job, puts the lectern back and waits for it to take the job again. Shared
 * by {@link AutoLibrarian} and Jello AI's trade job, which differ in how they turn, click and read the offers
 * ({@link Hands}). It never touches a villager that has been traded with, whose offers are fixed. Client thread only.
 */
public final class LibrarianReroll {
	private static final int OFFERS_TIMEOUT = 60;
	private static final int JOB_TIMEOUT = 600;
	private static final int NO_LECTERN_TICKS = 100;
	/** How long to wait for the villager to step out of the lectern's place: giving up leaves the lectern broken. */
	private static final int BLOCKED_TICKS = 2400;

	private enum Stage { OPEN, WAIT_OFFERS, BREAK, WAIT_JOBLESS, PLACE, WAIT_JOB }

	/** What a tick came to; everything but {@link #RUNNING} ends it. */
	public enum Result {
		RUNNING,
		/** A wanted book is offered; its trade screen is still open. */
		FOUND,
		/** The villager has been traded with: its offers are fixed, and nothing was broken. */
		FIXED,
		/** The most tries were made; the lectern stands and the trade screen is still open. */
		NO_LUCK,
		/** The villager is gone or too far away. */
		LOST,
		/** It kept its job without the lectern. */
		KEEPS_JOB,
		/** There is no lectern in the inventory to put back. */
		NO_LECTERN,
		/** Only when it puts the lectern back itself: something is in the way for too long. */
		BLOCKED,
		/** It did not take the lectern's job. */
		NO_TAKE
	}

	/** The offers of the trade screen that opened, and the villager's trading experience (0: never traded with). */
	public record Trades(int xp, MerchantOffers offers, int containerId) {
	}

	/** How its user turns, clicks and reads. */
	public interface Hands {
		/** Turns to {@code target}; true once a click there may follow. */
		boolean aim(Vec3 target);

		/** Does a click, once the turn has been sent. */
		void act(Runnable click);

		/** Right-clicks the villager to open its trades. */
		void open(LocalPlayer player, Villager villager);

		/** The offers, once they came; null until then. */
		@Nullable Trades trades();

		/** None of {@code offers} fits: try number {@code tries}. */
		void tried(int tries, MerchantOffers offers);
	}

	private final Villager villager;
	private final BlockPos lectern;
	private final Function<MerchantOffer, @Nullable String> wanted;
	private final double range;
	private final int most;
	private final boolean putBack;

	private final BlockBreaker breaker = new BlockBreaker();
	private Stage stage = Stage.OPEN;
	private int stageTicks;
	private int tries;
	private @Nullable String match;
	private int index = -1;
	private int containerId = -1;
	private int price;
	/** How it ends once the lectern stands again. */
	private @Nullable Result ending;

	/**
	 * @param wanted  what an offer is called when it is a wanted one, else null
	 * @param range   how far the villager may get, in blocks
	 * @param most    the most tries; 0 for no limit
	 * @param putBack put the lectern back before ending because the villager kept its job, and give up when nothing can
	 *                be placed there
	 */
	public LibrarianReroll(Villager villager, BlockPos lectern, Function<MerchantOffer, @Nullable String> wanted, double range, int most,
			boolean putBack) {
		this.villager = villager;
		this.lectern = lectern;
		this.wanted = wanted;
		this.range = range;
		this.most = most;
		this.putBack = putBack;
	}

	public Villager villager() {
		return this.villager;
	}

	public BlockPos lectern() {
		return this.lectern;
	}

	/** How often its offers were read. */
	public int tries() {
		return this.tries;
	}

	/** After {@link Result#FOUND}: what the offer is called. */
	public @Nullable String match() {
		return this.match;
	}

	/** After {@link Result#FOUND}: the offer's place in the list. */
	public int index() {
		return this.index;
	}

	/** After {@link Result#FOUND}: the open trade screen's container id. */
	public int containerId() {
		return this.containerId;
	}

	/** After {@link Result#FOUND}: how many of the first cost it takes. */
	public int price() {
		return this.price;
	}

	/** It clicked the villager and waits for the offers. */
	public boolean reading() {
		return this.stage == Stage.WAIT_OFFERS;
	}

	/** It is about to open the villager's trades. */
	public boolean opening() {
		return this.stage == Stage.OPEN;
	}

	/** The lectern is broken, and one has to be put back. */
	public boolean placing() {
		return this.stage == Stage.PLACE;
	}

	public static boolean isLibrarian(Villager villager) {
		return villager.getVillagerData().profession().is(VillagerProfession.LIBRARIAN);
	}

	public static boolean isLectern(ItemStack stack) {
		return stack.is(Items.LECTERN);
	}

	public Result tick(LocalPlayer player, ClientLevel level, Hands hands) {
		Minecraft mc = Minecraft.getInstance();
		if (this.villager.isRemoved() || player.distanceTo(this.villager) > this.range) {
			return Result.LOST;
		}
		this.stageTicks++;

		switch (this.stage) {
			case OPEN -> {
				if (!isLibrarian(this.villager)) {
					this.setStage(Stage.WAIT_JOB);
					return Result.RUNNING;
				}
				if (!WorldActions.canReach(player, this.villager, player.entityInteractionRange())
						|| !hands.aim(this.villager.getEyePosition())) {
					return Result.RUNNING;
				}
				hands.open(player, this.villager);
				this.setStage(Stage.WAIT_OFFERS);
			}
			case WAIT_OFFERS -> {
				Trades trades = hands.trades();
				if (trades != null) {
					return this.check(player, trades, hands);
				}
				if (this.stageTicks > OFFERS_TIMEOUT) {
					this.setStage(Stage.OPEN);
				}
			}
			case BREAK -> {
				if (!level.getBlockState(this.lectern).is(Blocks.LECTERN)) {
					this.breaker.abort(mc, player, level);
					this.setStage(Stage.WAIT_JOBLESS);
					return Result.RUNNING;
				}
				if (!hands.aim(Vec3.atCenterOf(this.lectern))) {
					return Result.RUNNING;
				}
				if (this.breaker.isActive()) {
					hands.act(() -> this.breaker.tick(mc, player, level));
				} else {
					WorldActions.holdSlot(player, ConstructInventory.toolFor(player, level.getBlockState(this.lectern), 1));
					hands.act(() -> this.breaker.start(mc, player, level, this.lectern, WorldActions.faceToward(player, this.lectern)));
				}
			}
			case WAIT_JOBLESS -> {
				if (!isLibrarian(this.villager)) {
					this.setStage(Stage.PLACE);
				} else if (this.stageTicks > JOB_TIMEOUT) {
					if (!this.putBack) {
						return Result.KEEPS_JOB;
					}
					this.ending = Result.KEEPS_JOB;
					this.setStage(Stage.PLACE);
				}
			}
			case PLACE -> {
				if (level.getBlockState(this.lectern).is(Blocks.LECTERN)) {
					if (this.ending != null) {
						return this.ending;
					}
					this.setStage(Stage.WAIT_JOB);
					return Result.RUNNING;
				}
				if (this.putBack && this.stageTicks > BLOCKED_TICKS) {
					return Result.BLOCKED;
				}
				if (!WorldActions.has(player, LibrarianReroll::isLectern)) {
					return this.stageTicks > NO_LECTERN_TICKS ? Result.NO_LECTERN : Result.RUNNING;
				}
				BlockPlacer.Target place = WorldActions.placeTarget(player, this.lectern, false);
				if (place == null || !WorldActions.canPlaceAt(level, this.lectern) || !WorldActions.hold(player, LibrarianReroll::isLectern)
						|| !hands.aim(place.hit())) {
					return Result.RUNNING;
				}
				hands.act(() -> WorldActions.place(player, place));
			}
			case WAIT_JOB -> {
				if (isLibrarian(this.villager)) {
					this.setStage(Stage.OPEN);
				} else if (!level.getBlockState(this.lectern).is(Blocks.LECTERN)) {
					this.setStage(Stage.PLACE);
				} else if (this.stageTicks > JOB_TIMEOUT) {
					return Result.NO_TAKE;
				}
			}
		}
		return Result.RUNNING;
	}

	private Result check(LocalPlayer player, Trades trades, Hands hands) {
		if (trades.xp() > 0) {
			return Result.FIXED;
		}
		this.tries++;
		for (int i = 0; i < trades.offers().size(); i++) {
			String name = this.wanted.apply(trades.offers().get(i));
			if (name != null) {
				this.match = name;
				this.index = i;
				this.containerId = trades.containerId();
				this.price = trades.offers().get(i).getCostA().getCount();
				return Result.FOUND;
			}
		}
		if (this.most > 0 && this.tries >= this.most) {
			return Result.NO_LUCK;
		}
		hands.tried(this.tries, trades.offers());
		player.closeContainer();
		this.setStage(Stage.BREAK);
		return Result.RUNNING;
	}

	/** Stops breaking. */
	public void stop(@Nullable LocalPlayer player, @Nullable ClientLevel level) {
		this.breaker.abort(Minecraft.getInstance(), player, level);
	}

	/**
	 * Ends early: puts the lectern back at once when it is broken, there is one in the hotbar or bag, and it is in reach.
	 *
	 * @return false when the lectern is still missing
	 */
	public boolean putBackNow(LocalPlayer player, ClientLevel level) {
		if (this.stage != Stage.WAIT_JOBLESS && this.stage != Stage.PLACE && this.stage != Stage.BREAK
				|| level.getBlockState(this.lectern).is(Blocks.LECTERN)) {
			return true;
		}
		BlockPlacer.Target place = WorldActions.placeTarget(player, this.lectern, false);
		return place != null && WorldActions.canPlaceAt(level, this.lectern) && WorldActions.hold(player, LibrarianReroll::isLectern)
				&& WorldActions.place(player, place);
	}

	/**
	 * The lectern that is surely {@code villager}'s: the nearest one within {@code reach} blocks of it, with no other
	 * librarian or jobless villager as near to it. Null when that can't be told.
	 */
	public static @Nullable BlockPos lecternOf(ClientLevel level, Villager villager, int reach) {
		BlockPos at = villager.blockPosition();
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-reach, -2, -reach), at.offset(reach, 2, reach))) {
			double distance = pos.distToCenterSqr(villager.position());
			if (distance < bestDistance && level.getBlockState(pos).is(Blocks.LECTERN)) {
				best = pos.immutable();
				bestDistance = distance;
			}
		}
		if (best == null) {
			return null;
		}
		for (Villager other : level.getEntitiesOfClass(Villager.class, villager.getBoundingBox().inflate(16.0))) {
			boolean rival = isLibrarian(other) || other.getVillagerData().profession().is(VillagerProfession.NONE);
			if (other != villager && rival && !other.isBaby() && best.distToCenterSqr(other.position()) <= bestDistance) {
				return null;
			}
		}
		return best;
	}

	private void setStage(Stage stage) {
		this.stage = stage;
		this.stageTicks = 0;
	}
}
