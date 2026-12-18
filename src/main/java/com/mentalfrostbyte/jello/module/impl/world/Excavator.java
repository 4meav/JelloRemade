package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New (Meteor parity, P1; research 07 §B.5): clears a box the player selects, through {@link PathingService#clearArea}
 * (C5 CR-W1-3, Baritone's builder process; refused without Baritone).
 * <p>While selecting, a left click on a block sets the first corner, a right click the second, and a middle click
 * starts over; those clicks are cancelled so nothing is broken or placed. Clearing starts once both corners are set.
 * Progress is read from the world once a second: done when nothing breakable is left in the box, stalled when no
 * block changed for {@link #STALL_TICKS} while pathing is idle. (The pathing status alone is not enough: it can read
 * idle for a moment before Baritone's builder takes control.) Nothing here touches Baritone directly (plan D10).
 * <p>TODO(B): draw the selection box once EventRender3D fires and B's box helper lands (same as Nuker).
 */
public class Excavator extends Module {
	private static final int CHECK_INTERVAL = 20;
	/** No block in the box changed for this long while pathing is idle: give up. */
	private static final int STALL_TICKS = 200;

	private enum Phase { SELECTING, CLEARING }

	private final NumberSetting<Float> maxBlocks;
	private final BooleanSetting disableWhenDone;

	private @Nullable Phase phase;
	private @Nullable BlockPos corner1;
	private @Nullable BlockPos corner2;
	private int ticks;
	private int lastRemaining;
	private int lastProgressTick;

	public Excavator() {
		super(ModuleCategory.WORLD, "Excavator", "Digs out a selected area");
		this.registerSetting(this.maxBlocks = new NumberSetting<>("Max blocks", "Largest selection it will clear", 4096.0F, 64.0F, 65536.0F, 64.0F));
		this.registerSetting(this.disableWhenDone = new BooleanSetting("Disable when done", "Turn off after the area is cleared", true));
	}

	@Override
	public void onEnable() {
		this.phase = null;
		if (mc.player == null || mc.level == null) {
			this.stopWith(null);
			return;
		}
		PathingService service = PathingService.get();
		if (!service.isAvailable()) {
			this.stopWith(service.unavailableReason());
			return;
		}
		this.startSelecting();
	}

	@Override
	public void onDisable() {
		if (this.phase == Phase.CLEARING) {
			PathingService.get().stop();
		}
		this.phase = null;
		this.corner1 = null;
		this.corner2 = null;
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		// Selections are per world, and a world change ends Baritone's process.
		this.stopWith(JelloText.t("modtext.excavator.world", "World changed"));
	}

	@EventTarget
	public void onClick(EventClick event) {
		if (this.phase != Phase.SELECTING) {
			return;
		}
		if (event.getButton() == EventClick.Button.MID) {
			event.setCancelled(true);
			this.startSelecting();
			return;
		}
		BlockPos target = this.targetedBlock();
		if (target == null) {
			return;
		}
		event.setCancelled(true);
		if (event.getButton() == EventClick.Button.LEFT) {
			this.corner1 = target;
			this.notify(JelloText.t("modtext.excavator.corner1", "Corner 1 {0}", format(target)));
		} else {
			this.corner2 = target;
			this.notify(JelloText.t("modtext.excavator.corner2", "Corner 2 {0}", format(target)));
		}
		if (this.corner1 != null && this.corner2 != null) {
			this.startClearing(this.corner1, this.corner2);
		}
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (this.phase != Phase.CLEARING || this.corner1 == null || this.corner2 == null || ++this.ticks % CHECK_INTERVAL != 0) {
			return;
		}
		int remaining = this.remainingBlocks(this.corner1, this.corner2);
		if (remaining == 0) {
			PathingService.get().stop();
			this.phase = null;
			if (this.disableWhenDone.getCurrentValue()) {
				this.stopWith(JelloText.t("modtext.excavator.cleared", "Area cleared"));
			} else {
				this.notify(JelloText.t("modtext.excavator.cleared", "Area cleared"));
				this.startSelecting();
			}
			return;
		}
		PathStatus status = PathingService.get().status();
		if (status.state() == PathStatus.State.FAILED || status.state() == PathStatus.State.CANCELLED) {
			this.stopWith(status.message() != null ? status.message() : JelloText.t("modtext.excavator.stopped", "Excavation stopped"));
		} else if (remaining != this.lastRemaining) {
			this.lastRemaining = remaining;
			this.lastProgressTick = this.ticks;
		} else if (!status.isActive() && this.ticks - this.lastProgressTick >= STALL_TICKS) {
			this.stopWith(JelloText.t("modtext.excavator.stalled", "Stalled with {0} blocks left", remaining));
		}
	}

	/** Blocks in the box that clearing still has to remove (not air, not fluid, not unbreakable). */
	private int remainingBlocks(BlockPos a, BlockPos b) {
		if (mc.level == null) {
			return 0;
		}
		int remaining = 0;
		for (BlockPos pos : BlockPos.betweenClosed(a, b)) {
			BlockState state = mc.level.getBlockState(pos);
			if (!state.isAir() && !(state.getBlock() instanceof LiquidBlock) && state.getDestroySpeed(mc.level, pos) >= 0.0F) {
				remaining++;
			}
		}
		return remaining;
	}

	private void startSelecting() {
		this.phase = Phase.SELECTING;
		this.corner1 = null;
		this.corner2 = null;
		this.notify(JelloText.t("modtext.excavator.select", "Left-click the first corner, right-click the second"));
	}

	private void startClearing(BlockPos a, BlockPos b) {
		long dx = Math.abs(a.getX() - b.getX()) + 1L;
		long dy = Math.abs(a.getY() - b.getY()) + 1L;
		long dz = Math.abs(a.getZ() - b.getZ()) + 1L;
		long volume = dx * dy * dz;
		if (volume > this.maxBlocks.getCurrentValue().longValue()) {
			this.notify(JelloText.t("modtext.excavator.tooBig", "{0}x{1}x{2} is over {3} blocks; reselect", dx, dy, dz, this.maxBlocks.getCurrentValue().intValue()));
			this.startSelecting();
			return;
		}
		if (!PathingService.get().clearArea(a, b)) {
			this.stopWith(JelloText.t("modtext.excavator.refused", "Pathing refused to clear the area"));
			return;
		}
		this.phase = Phase.CLEARING;
		this.ticks = 0;
		this.lastRemaining = -1;
		this.lastProgressTick = 0;
		this.notify(JelloText.t("modtext.excavator.clearing", "Clearing {0}x{1}x{2} ({3} blocks)", dx, dy, dz, volume));
	}

	private @Nullable BlockPos targetedBlock() {
		HitResult hit = mc.hitResult;
		return hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK ? blockHit.getBlockPos() : null;
	}

	private static String format(BlockPos pos) {
		return "(" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")";
	}

	private void notify(String text) {
		if (Client.getInstance().notificationManager != null) {
			Client.getInstance().notificationManager.send(new Notification("Excavator", text));
		}
	}

	/** Notifies (when there is a reason) and disables; safe to call from {@link #onEnable()}. */
	private void stopWith(@Nullable String reason) {
		if (reason != null) {
			this.notify(reason);
		}
		this.setEnabled(false);
	}
}
