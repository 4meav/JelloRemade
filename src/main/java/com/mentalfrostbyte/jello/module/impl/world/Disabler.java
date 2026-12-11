package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.world.disabler.CustomDisabler;
import com.mentalfrostbyte.jello.module.impl.world.disabler.GhostlyDisabler;
import com.mentalfrostbyte.jello.module.impl.world.disabler.HypixelDisabler;
import com.mentalfrostbyte.jello.module.impl.world.disabler.HypixelPredictionDisabler;
import com.mentalfrostbyte.jello.module.impl.world.disabler.MinibloxDisabler;
import com.mentalfrostbyte.jello.module.impl.world.disabler.NullDisabler;
import com.mentalfrostbyte.jello.module.impl.world.disabler.PingSpoofDisabler;
import com.mentalfrostbyte.jello.module.impl.world.disabler.VeltPvPDisabler;
import com.mentalfrostbyte.jello.module.impl.world.disabler.VerusFlyDisabler;
import com.mentalfrostbyte.jello.module.impl.world.disabler.VerusTimerDisabler;
import com.mentalfrostbyte.jello.module.impl.world.disabler.ViperDisabler;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.Disabler.
 * <p>Stub note: dropped mode MinibloxDesyncDisabler.
 * <p>Stub note: dropped mode TPDisabler.
 * <p>Stub note: dropped mode VerusTestDisabler.
 */
@InDevelopment
public class Disabler extends ModuleWithModuleSettings {
	public Disabler() {
		super(ModuleCategory.WORLD, "Disabler", "Disables some anticheats", new PingSpoofDisabler(), new NullDisabler(), new HypixelDisabler(), new HypixelPredictionDisabler(), new ViperDisabler(), new VeltPvPDisabler(), new GhostlyDisabler(), new MinibloxDisabler(), new CustomDisabler(), new VerusTimerDisabler(), new VerusFlyDisabler());
	}
}
