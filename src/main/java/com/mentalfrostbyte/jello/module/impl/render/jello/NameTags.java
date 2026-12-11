package com.mentalfrostbyte.jello.module.impl.render.jello;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M4's.
 * Upstream: module.impl.render.jello.NameTags.
 * <p>Renamed from "NameTags" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class NameTags extends Module {
	public NameTags() {
		super(ModuleCategory.RENDER, "Nametags", "Render better name tags");
		this.addLegacyName("NameTags");
		this.registerSetting(new BooleanSetting("Magnify", "Scales nametags to keep them readable", true));
		this.registerSetting(new BooleanSetting("Furnaces", "Shows furnaces info once open", true));
		this.registerSetting(new BooleanSetting("Mob Owners", "Shows mob owners", true));
		this.setAvailableOnClassic(false);
	}
}
