package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M5's.
 * Upstream: module.impl.render.Streaming.
 */
@InDevelopment
public class Streaming extends Module {
	public Streaming() {
		super(ModuleCategory.RENDER, "Streaming", "Useful module when recording or streaming");
		this.registerSetting(new BooleanSetting("Hide skins", "Spoof all players skin", true));
		this.registerSetting(new BooleanSetting("Hide server name", "Spoof server name", false));
		this.registerSetting(new InputSetting("Server name", "The server name that you need to hide", "servernamehere"));
		this.registerSetting(new BooleanSetting("Hide date", "Hide date on scoreboard", false));
	}
}
