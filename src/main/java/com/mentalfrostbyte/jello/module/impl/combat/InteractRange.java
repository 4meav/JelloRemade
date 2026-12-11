package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.InteractRange.
 */
@InDevelopment
public class InteractRange extends Module {
	public InteractRange() {
		super(ModuleCategory.COMBAT, "InteractRange", "Allows you to interact farer away");
		this.registerSetting(new NumberSetting<>("Range", "Range value", 4.0F, 3.0F, 8.0F, 0.01F));
	}
}
