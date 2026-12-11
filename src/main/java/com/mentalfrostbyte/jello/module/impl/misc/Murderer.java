package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.Murderer.
 */
@InDevelopment
public class Murderer extends Module {
	public Murderer() {
		super(ModuleCategory.MISC, "Murderer", "Detects murderer in murder mystery minigame on hypixel");
		this.registerSetting(new BooleanSetting("GUI", "Shows a GUI with info on the murderer", true));
		this.registerSetting(new BooleanSetting("Chat Message", "Sends a message with the murderer's name", true));
	}
}
