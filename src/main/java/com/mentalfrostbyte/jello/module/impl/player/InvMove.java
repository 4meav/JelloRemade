package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.player.InvMove.
 * <p>Renamed from "InvMove" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class InvMove extends Module {
	public InvMove() {
		super(ModuleCategory.PLAYER, "GUIMove", "Move freely in the inventory");
		this.addLegacyName("InvMove");
		this.registerSetting(new BooleanSetting("AACP", "Bypass for AACP", true));
		this.registerSetting(new BooleanSetting("Hypixel", "Bypass for Hypixel", false));
	}
}
