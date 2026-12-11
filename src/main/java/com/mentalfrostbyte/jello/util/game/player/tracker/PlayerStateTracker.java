package com.mentalfrostbyte.jello.util.game.player.tracker;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Global player counters ({@code Client.playerTracker}). Renamed (docs/renames/F3.md):
 * {@code getMode}→{@link #getTicksSinceInventoryClick}, {@code getgroundTicks}/{@code method31331}→{@link #getGroundTicks},
 * {@code focusGameTicks}→{@link #getFocusTicks}, {@code getPing}→{@link #getTpsRatio},
 * {@code getPingAsTicks}→{@link #getTps}, {@code method31334}→{@link #resetGroundAndFocusTicks},
 * {@code method31324/5/6}→{@link #onTick}/{@link #onInventoryClickSent}/{@link #onKeepAlive}.
 */
public class PlayerStateTracker implements MinecraftUtil {
	private int focusTicks = 0;
	private int groundTicks = 0;
	private int moveTicks = 0;
	private int ticksSinceInventoryClick = 0;
	private boolean alive = false;
	private long lastKeepAliveMillis = System.currentTimeMillis();
	private float tpsRatio = 1.0F;

	public void init() {
		EventBus.register(this);
	}

	@EventTarget
	public void onUpdate(EventUpdate event) {
		this.onTick();
	}

	@EventTarget
	public void onSendPacket(EventSendPacket event) {
		if (event.packet instanceof ServerboundContainerClickPacket) {
			this.onInventoryClickSent();
		}
	}

	@EventTarget
	public void onReceivePacket(EventReceivePacket event) {
		if (event.packet instanceof ClientboundKeepAlivePacket) {
			this.onKeepAlive();
		}
	}

	/** Per-tick counters. Upstream: {@code method31324(EventUpdate)}. */
	public void onTick() {
		this.focusTicks++;
		this.groundTicks++;
		this.moveTicks++;
		this.ticksSinceInventoryClick++;
		if (mc.player == null) {
			return;
		}
		if (!mc.player.onGround()) {
			this.groundTicks = 0;
		}

		if (mc.gui.screen() != null) {
			this.focusTicks = 0;
		}

		if (mc.player.zza == 0.0F && mc.player.xxa == 0.0F) {
			this.moveTicks = 0;
			this.alive = true;
		}

		if (mc.player.tickCount <= 1) {
			this.alive = false;
		}
	}

	/** Upstream: {@code method31325(EventSendPacket)} on {@code CClickWindowPacket}. */
	public void onInventoryClickSent() {
		this.ticksSinceInventoryClick = 0;
	}

	/** Upstream: {@code method31326(EventReceivePacket)} on {@code SKeepAlivePacket} (sent every 15 s by vanilla servers). */
	public void onKeepAlive() {
		long elapsed = Math.max(1L, System.currentTimeMillis() - this.lastKeepAliveMillis);
		this.tpsRatio = Math.min(1.05F, Math.max(0.0F, 15000.0F / (float) elapsed));
		this.lastKeepAliveMillis = System.currentTimeMillis();
	}

	/** Server speed estimate from keep-alive spacing, 1.0 = 20 TPS. Was the misnamed {@code getPing()}. */
	public float getTpsRatio() {
		return this.tpsRatio;
	}

	/** {@link #getTpsRatio()} × 20. Was {@code getPingAsTicks()}. */
	public float getTps() {
		return this.getTpsRatio() * 20.0F;
	}

	/** Ticks the player has been on the ground (0 while airborne). */
	public int getGroundTicks() {
		return this.groundTicks;
	}

	public boolean isAlive() {
		return this.alive;
	}

	/** Ticks since a screen was last open. Was {@code focusGameTicks()}. */
	public int getFocusTicks() {
		return this.focusTicks;
	}

	/** Ticks since the last container click; the global inventory click throttle. Was the misnamed {@code getMode()}. */
	public int getTicksSinceInventoryClick() {
		return this.ticksSinceInventoryClick;
	}

	public void resetGroundAndFocusTicks() {
		this.groundTicks = 0;
		this.focusTicks = 0;
	}
}
