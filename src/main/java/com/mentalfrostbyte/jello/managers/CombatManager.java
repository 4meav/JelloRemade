package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.managers.data.Manager;
import net.minecraft.world.entity.Entity;

/**
 * Cross-module combat state. Upstream other modules and engine patches read KillAura's statics directly
 * ({@code KillAura.targetEntity}, {@code KillAura.attackCooldown}); research doc 02 §6.2 asks for a real API so that
 * M3 (AutoPotion, AutoGapple), M5 and lane A do not depend on M1's KillAura class.
 * <p>Writers: KillAura (M1). Readers: AutoPotion, InteractRange, the crosshair-pick hook, HUD target elements.
 * Threading: client thread only.
 */
public class CombatManager extends Manager {
	private Entity target;
	private int attackCooldown;

	/** Upstream {@code KillAura.targetEntity}; null when the aura has no target. */
	public Entity getTarget() {
		return this.target;
	}

	public void setTarget(Entity target) {
		this.target = target;
	}

	public boolean hasTarget() {
		return this.target != null;
	}

	/** Upstream {@code KillAura.attackCooldown}: ticks before the aura may attack again (AutoPotion bumps it). */
	public int getAttackCooldown() {
		return this.attackCooldown;
	}

	public void setAttackCooldown(int ticks) {
		this.attackCooldown = ticks;
	}

	/** Clears the target and cooldown (aura disabled, world change). */
	public void reset() {
		this.target = null;
		this.attackCooldown = 0;
	}
}
