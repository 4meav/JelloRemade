package com.mentalfrostbyte.jello.module.impl.world;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Speeds up (or slows) the client tick rate through {@link GameTimer} (lane A's {@code DeltaTracker.Timer} mixin).
 * <p>Upstream bug fixed: the default was 0.1, so enabling it put the game in slow motion. The new default is 2.0.
 * Old configs saved every setting, so an untouched upstream Timer loads as exactly 0.1; that value is treated as the
 * old default and migrated to the new one. (A deliberate 0.1 is indistinguishable; it can be set again.)
 */
@InDevelopment
public class Timer extends Module {
	private static final float OLD_DEFAULT = 0.1F;
	private static final float DEFAULT = 2.0F;

	private final NumberSetting<Float> timer;

	public Timer() {
		super(ModuleCategory.WORLD, "Timer", "Speeds up the world's timer");
		this.registerSetting(this.timer = new NumberSetting<>("Timer", "Timer value", DEFAULT, 0.1F, 10.0F, 0.1F));
	}

	@Override
	public JsonObject initialize(JsonObject config) {
		JsonObject result = super.initialize(config);
		if (this.timer.getCurrentValue() == OLD_DEFAULT) {
			this.timer.setCurrentValue(DEFAULT);
		}
		return result;
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		GameTimer.setSpeed(this.timer.getCurrentValue());
	}

	@Override
	public void onDisable() {
		GameTimer.reset();
	}
}
