package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: new build on lane D's Discord RPC). There is no upstream code, so no settings yet:
 * lane M7 designs them.
 */
@InDevelopment
public class DiscordPresence extends Module {
	public DiscordPresence() {
		super(ModuleCategory.MISC, "DiscordPresence", "Shows Sigma in your Discord status");
	}
}
