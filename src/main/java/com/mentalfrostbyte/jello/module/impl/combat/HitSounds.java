package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.HitSounds.
 */
@InDevelopment
public class HitSounds extends Module {
	public HitSounds() {
		super(ModuleCategory.COMBAT, "HitSounds", "Changes the player hurting sounds client side.");
		this.registerSetting(new BooleanSetting("Hypixel", "Replicate hypixel hit onDamage.", false));
		this.registerSetting(new BooleanSetting("Criticals", "Play critical sound onDamage.", false));
		this.registerSetting(new NumberSetting<Float>("Sound Pitch", "Reproduced sound pitch.", 1, 1, 4, 0.1f));
	}
}
