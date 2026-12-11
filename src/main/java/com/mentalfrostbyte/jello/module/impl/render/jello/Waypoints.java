package com.mentalfrostbyte.jello.module.impl.render.jello;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane W1's.
 * Upstream: module.impl.render.jello.Waypoints.
 */
@InDevelopment
public class Waypoints extends Module {
	public Waypoints() {
		super(ModuleCategory.RENDER, "Waypoints", "Renders waypoints you added in Jello maps");
		this.registerSetting(new BooleanSetting("Unspawn Positions", "Adds a waypoint when a player unspawns", false));
		this.setAvailableOnClassic(false);
	}
}
