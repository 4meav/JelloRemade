package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.item.autogapple.BasicAutoGapple;
import com.mentalfrostbyte.jello.module.impl.item.autogapple.HypixelAutoGapple;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.item.AutoGapple.
 */
@InDevelopment
public class AutoGapple extends ModuleWithModuleSettings {
	public AutoGapple() {
		super(ModuleCategory.ITEM, "AutoGapple", "Automatically eat golden apples", new BasicAutoGapple(), new HypixelAutoGapple());
		this.registerSetting(new NumberSetting<Float>("Health", "Maximum health before eating gapple.", 7.0F, 0.5F, 10.0F, 0.5F));
	}
}
