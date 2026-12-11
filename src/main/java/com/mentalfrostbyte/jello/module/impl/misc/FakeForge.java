package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.FakeForge.
 * <p>Renamed from "FakeForge" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class FakeForge extends Module {
	public FakeForge() {
		super(ModuleCategory.MISC, "ServerSpoof", "Fakes client mod type on connection");
		this.addLegacyName("FakeForge");
		this.registerSetting(new InputSetting("Client Brand", "Client brand to set", "fml,forge"));
	}
}
