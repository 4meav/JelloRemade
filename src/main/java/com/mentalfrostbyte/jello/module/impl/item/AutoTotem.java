package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M3's.
 * Upstream: module.impl.item.AutoTotem.
 */
@InDevelopment
public class AutoTotem extends Module {
	public AutoTotem() {
		super(ModuleCategory.ITEM, "AutoTotem", "Automatically equips a totem in your second hand");
	}
}
