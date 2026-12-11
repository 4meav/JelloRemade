package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.player.NoViewReset.
 * <p>Renamed from "NoViewReset" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class NoViewReset extends Module {
	public NoViewReset() {
		super(ModuleCategory.PLAYER, "NoRotate", "Prevents the server from resetting your client yaw/pitch");
		this.addLegacyName("NoViewReset");
	}
}
