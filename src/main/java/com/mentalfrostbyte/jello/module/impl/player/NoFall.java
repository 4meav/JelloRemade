package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.player.nofall.AACNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.CancelNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.Hypixel2NoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.HypixelNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.NCPSpigotNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.OldHypixelNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.VanillaLegitNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.VanillaNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.VerusNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.VulcanPhaseNoFall;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.player.NoFall.
 */
@InDevelopment
public class NoFall extends ModuleWithModuleSettings {
	public NoFall() {
		super(ModuleCategory.PLAYER, "NoFall", "Avoid you from getting fall damages", "Mode", new VanillaNoFall(), new CancelNoFall(), new HypixelNoFall(), new Hypixel2NoFall(), new AACNoFall(), new NCPSpigotNoFall(), new OldHypixelNoFall(), new VanillaLegitNoFall(), new VerusNoFall(), new VulcanPhaseNoFall());
	}
}
