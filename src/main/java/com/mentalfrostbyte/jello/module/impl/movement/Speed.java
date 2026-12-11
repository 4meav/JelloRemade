package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.speed.AACSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.BoostSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.CubecraftSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.GommeSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.HypixelNewSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.HypixelSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.InvadedSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.LegitSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.LowHopSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.MinemenSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.MineplexSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.NCPSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.OldAACSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.SlowHopSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.TestSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.UpdatedNCPSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.VanillaSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.VerusSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.ViperMCSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.VulcanSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.speed.YPortSpeed;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.Speed.
 */
@InDevelopment
public class Speed extends ModuleWithModuleSettings {
	public Speed() {
		super(ModuleCategory.MOVEMENT, "Speed", "Vroom vroom", new VanillaSpeed(), new UpdatedNCPSpeed(), new HypixelSpeed(), new HypixelNewSpeed(), new AACSpeed(), new OldAACSpeed(), new ViperMCSpeed(), new SlowHopSpeed(), new NCPSpeed(), new LegitSpeed(), new CubecraftSpeed(), new YPortSpeed(), new MinemenSpeed(), new BoostSpeed(), new VerusSpeed(), new VulcanSpeed(), new LowHopSpeed(), new InvadedSpeed(), new MineplexSpeed(), new GommeSpeed(), new TestSpeed());
		this.registerSetting(new BooleanSetting("Lag back checker", "Disable speed when you get lag back", true));
	}
}
