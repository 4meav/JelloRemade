package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.FakeForge.
 */
@InDevelopment
public class FakeForge extends Module {
	public FakeForge() {
		super(ModuleCategory.MISC, "FakeForge", "Fakes client mod type on connection");
		this.registerSetting(new InputSetting("Client Brand", "Client brand to set", "fml,forge"));
	}
}
