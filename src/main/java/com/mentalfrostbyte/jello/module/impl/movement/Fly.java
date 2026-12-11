package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.fly.ACRFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.AGCFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.BowFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.Cubecraft2Fly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.CubecraftFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.HawkFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.HorizonFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.HypixelFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.JetpackFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.LibreCraftFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.MineplexFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.NCPFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.OmegaCraftFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.OmegaCraftTestFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.SpartanFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.VClipFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.VanillaFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.VeltPvPFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.VerusFly;
import com.mentalfrostbyte.jello.module.impl.movement.fly.ViperMCFly;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.Fly.
 */
@InDevelopment
public class Fly extends ModuleWithModuleSettings {
	public Fly() {
		super(ModuleCategory.MOVEMENT, "Fly", "Allows you to fly like a bird", new VanillaFly(), new VClipFly(), new HypixelFly(), new MineplexFly(), new JetpackFly(), new BowFly(), new OmegaCraftFly(), new ViperMCFly(), new VeltPvPFly(), new HawkFly(), new LibreCraftFly(), new ACRFly(), new NCPFly(), new AGCFly(), new HorizonFly(), new SpartanFly(), new CubecraftFly(), new Cubecraft2Fly(), new OmegaCraftTestFly(), new VerusFly());
	}
}
