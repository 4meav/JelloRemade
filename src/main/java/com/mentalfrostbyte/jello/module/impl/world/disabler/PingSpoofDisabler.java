package com.mentalfrostbyte.jello.module.impl.world.disabler;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of Disabler): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.world.disabler.PingSpoofDisabler.
 */
@InDevelopment
public class PingSpoofDisabler extends Module {
	public PingSpoofDisabler() {
		super(ModuleCategory.EXPLOIT, "PingSpoof", "Makes you lagggy.");
		this.registerSetting(new NumberSetting<Float>("Lag", "Your ping (ms)", 1000.0F, 50.0F, 2000.0F, 10.0F));
		this.registerSetting(new BooleanSetting("Inv Bypass", "Avoid inventory glitchs on some servers", false));
	}
}
