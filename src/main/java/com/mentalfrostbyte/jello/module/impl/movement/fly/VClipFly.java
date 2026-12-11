package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Fly): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.fly.VClipFly.
 */
@InDevelopment
public class VClipFly extends Module {
	public VClipFly() {
		super(ModuleCategory.MOVEMENT, "VClip", "Fly that uses VClip");
		this.registerSetting(new NumberSetting<>(
			"Speed",
			"Fly speed",
			4.0F,
			0.28F,
			10.0F,
			0.01F
			));
		this.registerSetting(new ModeSetting(
			"When",
			"When do we VClip?",
			"Fall distance",
			"Fall distance",
			"Time"
			));
		this.registerSetting(new NumberSetting<>(
			"Delay",
			"Delay",
			3.0F,
			0.1F,
			10.0F,
			0.1F
			));
		this.registerSetting(new NumberSetting<>(
			"Fall distance",
			"Minimum fall distance before we VClip back up",
			1.0F,
			0.3F,
			25.5F,
			0.1F
			));
		this.registerSetting(new ModeSetting(
			"Clip distance mode",
			"Minimum fall distance before we VClip back up",
			"Fall distance",
			"Fall distance",
			"Constant"
			));
		this.registerSetting(new NumberSetting<>(
			"Clip distance (if constant)",
			"Blocks to clip up after falling the minimum distance",
			1.0F,
			0.1F,
			25.5F,
			0.001F
			));
		this.registerSetting(new BooleanSetting("Kick bypass", "Bypass vanilla kick for flying", true));
		this.registerSetting(new BooleanSetting(
			"Fake",
			"Hides the horrible constant clipping, disable if you want a seizure",
			true
			));
	}
}
