package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.combat.criticals.AAC4Criticals;
import com.mentalfrostbyte.jello.module.impl.combat.criticals.HoverCriticals;
import com.mentalfrostbyte.jello.module.impl.combat.criticals.MinemenCriticals;
import com.mentalfrostbyte.jello.module.impl.combat.criticals.NoGroundCriticals;
import com.mentalfrostbyte.jello.module.impl.combat.criticals.PacketCriticals;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.Criticals.
 * <p>Stub note: dropped mode MinisCriticals.
 */
@InDevelopment
public class Criticals extends ModuleWithModuleSettings {
	public Criticals() {
		super(ModuleCategory.COMBAT, "Criticals", "Automatically does criticals without jumping", new PacketCriticals(), new NoGroundCriticals(), new HoverCriticals(), new MinemenCriticals(), new AAC4Criticals());
	}
}
