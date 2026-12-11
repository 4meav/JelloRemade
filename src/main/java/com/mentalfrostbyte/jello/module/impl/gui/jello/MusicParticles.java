package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M6's.
 * Upstream: module.impl.gui.jello.MusicParticles.
 */
@InDevelopment
public class MusicParticles extends Module {
	public MusicParticles() {
		super(ModuleCategory.GUI, "MusicParticles", "Shows nice particles when music is playing");
		this.setAvailableOnClassic(false);
	}
}
