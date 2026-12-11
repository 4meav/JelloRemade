package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M5's.
 * Upstream: module.impl.render.NameProtect.
 */
@InDevelopment
public class NameProtect extends Module {
	public NameProtect() {
		super(ModuleCategory.RENDER, "NameProtect", "Useful for recording/streaming");
		this.registerSetting(new InputSetting("Username", "The name which your username is replaced with", "Me"));
	}
}
