package com.mentalfrostbyte.jello.module.impl.render.classic.esp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of ESP): name, category, description and settings from upstream; behaviour is lane M4's.
 * Upstream: module.impl.render.classic.esp.BoxOutlineESP.
 */
@InDevelopment
public class BoxOutlineESP extends Module {
	public BoxOutlineESP() {
		super(ModuleCategory.RENDER, "Box Outline", "Draws a line arround players");
		this.registerSetting(new ColorSetting("Color", "The tracers color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
	}
}
