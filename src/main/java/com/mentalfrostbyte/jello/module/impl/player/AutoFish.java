package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: new build). There is no upstream code, so no settings yet:
 * lane M3 designs them.
 */
@InDevelopment
public class AutoFish extends Module {
	public AutoFish() {
		super(ModuleCategory.PLAYER, "AutoFish", "Reels in and recasts your fishing rod");
	}
}
