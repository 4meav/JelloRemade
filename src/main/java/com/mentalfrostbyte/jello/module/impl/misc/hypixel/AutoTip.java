package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * AutoTip: runs Hypixel's own {@code /tip all} every N minutes while connected to Hypixel. The interval is at least
 * five minutes, and the first tip waits a full interval after joining.
 */
public class AutoTip extends Module {
	private static final long MIN_INTERVAL_MS = 5L * 60_000L;

	private long nextTip;

	public AutoTip() {
		super(ModuleCategory.MISC, "AutoTip", "Runs /tip all on Hypixel every few minutes");
		this.registerSetting(new NumberSetting<Float>("Interval", "Minutes between tips (5 or more)", 20.0F, 5.0F, 60.0F, 1.0F));
	}

	private long intervalMs() {
		return Math.max(MIN_INTERVAL_MS, (long) (this.getNumberValueBySettingName("Interval") * 60_000.0F));
	}

	@Override
	public void onEnable() {
		this.nextTip = System.currentTimeMillis() + this.intervalMs();
		super.onEnable();
	}

	@EventTarget
	public void onWorld(EventLoadWorld event) {
		this.nextTip = System.currentTimeMillis() + this.intervalMs();
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (mc.player == null || !Hypixel.isOnHypixel()) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now >= this.nextTip) {
			this.nextTip = now + this.intervalMs();
			Hypixel.send("/tip all");
		}
	}
}
