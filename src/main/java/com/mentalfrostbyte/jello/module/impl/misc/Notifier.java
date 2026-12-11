package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub for a new P1 parity module (research 07 §B: new build; output through NotificationManager (C7)). There is no upstream code, so no settings yet:
 * lane M7 designs them.
 */
@InDevelopment
public class Notifier extends Module {
	public Notifier() {
		super(ModuleCategory.MISC, "Notifier", "Notifies you about players, totem pops and other events");
	}
}
