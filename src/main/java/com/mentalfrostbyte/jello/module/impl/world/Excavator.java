package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New (Meteor parity, P1; research 07 §B.5): clears a box the player selects, through {@link PathingService#clearArea}
 * (C5 CR-W1-3, Baritone's builder process; refused without Baritone).
 * <p>While selecting, a left click on a block sets the first corner, a right click the second, and a middle click
 * starts over; those clicks are cancelled so nothing is broken or placed. Clearing starts once both corners are set.
 * Progress is polled once a second; nothing here touches Baritone directly (plan D10).
 * <p>TODO(B): draw the selection box once EventRender3D fires and B's box helper lands (same as Nuker).
 */
@InDevelopment
public class Excavator extends Module {
	private static final int CHECK_INTERVAL = 20;
	/** Ticks to wait for the backend to report the process before treating "not active" as finished. */
	private static final int START_GRACE = 100;

	private enum Phase { SELECTING, CLEARING }

	private final NumberSetting<Float> maxBlocks;
	private final BooleanSetting disableWhenDone;

	private @Nullable Phase phase;
	private @Nullable BlockPos corner1;
	private @Nullable BlockPos corner2;
	private int ticks;
	private boolean sawActive;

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
		this.stopWith("World changed");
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
			this.notify("Corner 1 " + format(target));
		} else {
			this.corner2 = target;
			this.notify("Corner 2 " + format(target));
		}
		if (this.corner1 != null && this.corner2 != null) {
			this.startClearing(this.corner1, this.corner2);
		}
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (this.phase != Phase.CLEARING || ++this.ticks % CHECK_INTERVAL != 0) {
			return;
		}
		PathStatus status = PathingService.get().status();
		if (status.isActive()) {
			this.sawActive = true;
			return;
		}
		if (status.state() == PathStatus.State.FAILED || status.state() == PathStatus.State.CANCELLED) {
			this.stopWith(status.message() != null ? status.message() : "Excavation stopped");
		} else if (this.sawActive || this.ticks >= START_GRACE) {
			if (this.disableWhenDone.getCurrentValue()) {
				this.stopWith("Area cleared");
			} else {
				this.notify("Area cleared");
				this.startSelecting();
			}
		}
	}

	private void startSelecting() {
		this.phase = Phase.SELECTING;
		this.corner1 = null;
		this.corner2 = null;
		this.notify("Left-click the first corner, right-click the second");
	}

	private void startClearing(BlockPos a, BlockPos b) {
		long dx = Math.abs(a.getX() - b.getX()) + 1L;
		long dy = Math.abs(a.getY() - b.getY()) + 1L;
		long dz = Math.abs(a.getZ() - b.getZ()) + 1L;
		long volume = dx * dy * dz;
		if (volume > this.maxBlocks.getCurrentValue().longValue()) {
			this.notify(dx + "x" + dy + "x" + dz + " is over " + this.maxBlocks.getCurrentValue().intValue() + " blocks; reselect");
			this.startSelecting();
			return;
		}
		if (!PathingService.get().clearArea(a, b)) {
			this.stopWith("Pathing refused to clear the area");
			return;
		}
		this.phase = Phase.CLEARING;
		this.ticks = 0;
		this.sawActive = false;
		this.notify("Clearing " + dx + "x" + dy + "x" + dz + " (" + volume + " blocks)");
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
