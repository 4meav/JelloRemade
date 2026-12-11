package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Speed): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.speed.UpdatedNCPSpeed.
 */
@InDevelopment
public class UpdatedNCPSpeed extends Module {
	public UpdatedNCPSpeed() {
		super(ModuleCategory.MOVEMENT, "UpdatedNCP", "Speed for UpdatedNCP");
		this.registerSetting(new ModeSetting("Mode", "Mode",0, "Basic", "Low", "Ground"));
	}
}
