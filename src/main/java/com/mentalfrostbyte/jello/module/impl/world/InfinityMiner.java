package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/**
 * New (Meteor parity, P1): mines the target blocks forever through {@link PathingService#mine} (C5, Baritone's mine
 * process; refused without Baritone). When the inventory is full it goes back to where it was enabled, disables, or
 * keeps going.
 * <p>State is polled once a second from {@code EventUpdate}; nothing here touches Baritone directly (plan D10).
 */
public class InfinityMiner extends Module {
	private static final int CHECK_INTERVAL = 20;
	private static final int MAX_RESTARTS = 3;

	private enum Phase { MINING, RETURNING }

	private final BlockListSetting targets;
	private final ModeSetting whenFull;

	private @Nullable Phase phase;
	private @Nullable BlockPos home;
	private @Nullable ResourceKey<Level> homeDimension;
	private @Nullable GotoHandle homeGoto;
	private int ticks;
	private int restarts;

	public InfinityMiner() {
		super(ModuleCategory.WORLD, "InfinityMiner", "Mines the ores you pick, forever");
		this.registerSetting(this.targets = new BlockListSetting("Target blocks", "Blocks to mine",
			Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.ANCIENT_DEBRIS));
		this.registerSetting(this.whenFull = new ModeSetting("When full", "What to do when the inventory is full", 0, "Go home", "Disable", "Keep mining"));
	}

	@Override
	public void onEnable() {
		this.phase = null;
		this.ticks = 0;
		this.restarts = 0;
		if (mc.player == null || mc.level == null) {
			this.stopWith(null);
			return;
		}
		PathingService service = PathingService.get();
		if (!service.isAvailable()) {
			this.stopWith(service.unavailableReason());
			return;
		}
		this.home = mc.player.blockPosition();
		this.homeDimension = mc.level.dimension();
		this.startMining();
	}

	@Override
	public void onDisable() {
		if (this.phase != null) {
			PathingService.get().stop();
		}
		this.phase = null;
		this.homeGoto = null;
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		// Disconnects and dimension changes end Baritone's process; don't fight it.
		this.stopWith(JelloText.t("modtext.infinityminer.world", "World changed"));
	}

	private void startMining() {
		List<Block> blocks = this.targets.getCurrentValue();
		if (blocks.isEmpty()) {
			this.stopWith(JelloText.t("modtext.infinityminer.noTargets", "No target blocks selected"));
		} else if (!PathingService.get().mine(blocks, 0)) {
			this.stopWith(JelloText.t("modtext.infinityminer.refused", "Pathing refused to mine"));
		} else {
			this.phase = Phase.MINING;
		}
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (this.phase == null || mc.player == null || ++this.ticks % CHECK_INTERVAL != 0) {
			return;
		}

		PathingService service = PathingService.get();
		PathStatus status = service.status();
		if (this.phase == Phase.MINING) {
			if (mc.player.getInventory().getFreeSlot() == -1 && !this.whenFull.getCurrentValue().equals("Keep mining")) {
				service.stop();
				if (this.whenFull.getCurrentValue().equals("Disable")) {
					this.stopWith(JelloText.t("modtext.infinityminer.full", "Inventory full"));
				} else {
					this.goHome(service);
				}
			} else if (!status.isActive()) {
				// The mine process ended (no known ores, stuck): restart a few times, then give up.
				if (++this.restarts > MAX_RESTARTS) {
					this.stopWith(status.message() != null ? status.message() : JelloText.t("modtext.infinityminer.stopped", "Mining stopped"));
				} else {
					this.startMining();
				}
			}
		} else if (this.phase == Phase.RETURNING) {
			if (status.state() == PathStatus.State.ARRIVED || (!status.isActive() && this.isHome())) {
				this.stopWith(JelloText.t("modtext.infinityminer.fullHome", "Inventory full, back home"));
			} else if (status.state() == PathStatus.State.FAILED || status.state() == PathStatus.State.CANCELLED) {
				this.stopWith(status.message() != null ? status.message() : JelloText.t("modtext.infinityminer.noHome", "Could not get home"));
			}
		}
	}

	private void goHome(PathingService service) {
		if (this.home == null || this.homeDimension == null) {
			this.stopWith(JelloText.t("modtext.infinityminer.full", "Inventory full"));
			return;
		}
		this.homeGoto = service.goTo(this.home, this.homeDimension, GotoOptions.defaults("InfinityMiner home"));
		if (!this.homeGoto.accepted()) {
			this.stopWith(this.homeGoto.failureReason());
		} else {
			this.phase = Phase.RETURNING;
		}
	}

	private boolean isHome() {
		return this.home != null && mc.player != null && mc.player.blockPosition().closerThan(this.home, 3.0);
	}

	/** Notifies (when there is a reason) and disables; safe to call from {@link #onEnable()}. */
	private void stopWith(@Nullable String reason) {
		if (reason != null && Client.getInstance().notificationManager != null) {
			Client.getInstance().notificationManager.send(new Notification("InfinityMiner", reason));
		}
		this.setEnabled(false);
	}
}
