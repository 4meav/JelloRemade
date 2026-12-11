package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: new build). There is no upstream code, so no settings yet:
 * lane M1 designs them.
 */
@InDevelopment
public class AutoWeapon extends Module {
	public AutoWeapon() {
		super(ModuleCategory.COMBAT, "AutoWeapon", "Switches to your best weapon when you attack");
	}
}
