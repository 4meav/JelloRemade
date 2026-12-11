package com.mentalfrostbyte.jello.module.impl.combat.criticals;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Criticals): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.criticals.PacketCriticals.
 */
@InDevelopment
public class PacketCriticals extends Module {
	public PacketCriticals() {
		super(ModuleCategory.COMBAT, "Packet", "Packet criticals");
		this.registerSetting(new NumberSetting<Integer>("HurtTime", "The hurtTime to crit at", 15.0F, 0.0F, 20.0F, 1.0F));
		this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Hypixel"));
	}
}
