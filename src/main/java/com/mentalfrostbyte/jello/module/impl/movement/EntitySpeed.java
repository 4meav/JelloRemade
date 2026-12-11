package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M2's.
 * Upstream: module.impl.movement.EntitySpeed.
 */
@InDevelopment
public class EntitySpeed extends Module {
	public EntitySpeed() {
		super(ModuleCategory.MOVEMENT, "EntitySpeed", "Speed up your rideable entities");
	}
}
