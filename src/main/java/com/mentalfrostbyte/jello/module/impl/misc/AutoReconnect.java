package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.AutoReconnect.
 */
@InDevelopment
public class AutoReconnect extends Module {
	public AutoReconnect() {
		super(ModuleCategory.MISC, "AutoReconnect", "Automatically reconnects you to the server if you got disconnected");
		this.registerSetting(new BooleanSetting("One time", "Reconnect only once before disabling AutoReconnect", false));
		this.registerSetting(new BooleanSetting("Reconnect button", "Show reconnect button on the disconnected screen", true));
	}
}
