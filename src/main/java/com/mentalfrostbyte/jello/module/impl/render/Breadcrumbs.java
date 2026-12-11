package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M4's.
 * Upstream: module.impl.render.Breadcrumbs.
 */
@InDevelopment
public class Breadcrumbs extends Module {
	public Breadcrumbs() {
		super(ModuleCategory.RENDER, "Breadcrumbs", "Shows your taken path");
		this.registerSetting(new BooleanSetting("Fade Out", "Makes distant breadcrumbs fade out", true));
		this.registerSetting(new ColorSetting("Color", "The crumbs color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
	}
}
