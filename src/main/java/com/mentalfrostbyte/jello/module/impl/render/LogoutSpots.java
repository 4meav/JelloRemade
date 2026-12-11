package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: port + extend Waypoints' "Unspawn Positions"; adds LOGOUT waypoints (C6)). There is no upstream code, so no settings yet:
 * lane M4 designs them.
 */
@InDevelopment
public class LogoutSpots extends Module {
	public LogoutSpots() {
		super(ModuleCategory.RENDER, "LogoutSpots", "Marks where players logged out");
	}
}
