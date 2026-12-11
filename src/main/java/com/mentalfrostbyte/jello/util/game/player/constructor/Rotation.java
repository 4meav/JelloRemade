package com.mentalfrostbyte.jello.util.game.player.constructor;

import net.minecraft.world.entity.Entity;

/**
 * Yaw/pitch value type. Ported from upstream ({@code entity.getYaw(pt)} → {@code getViewYRot(pt)},
 * {@code prevRotationYaw} → {@code yRotO}).
 * <p>The {@code of(EventRenderEntity)} factory is added when F1's events land on main.
 */
public class Rotation {
	public float yaw, pitch;
	public float lastYaw, lastPitch;

	public Rotation(float yaw, float pitch) {
		this.lastYaw = yaw;
		this.lastPitch = pitch;
		this.yaw = yaw;
		this.pitch = pitch;
	}

	public Rotation(float yaw, float pitch, float lastYaw, float lastPitch) {
		this.lastYaw = lastYaw;
		this.lastPitch = lastPitch;
		this.yaw = yaw;
		this.pitch = pitch;
	}

	public static Rotation of(Entity entity, float partialTicks) {
		return new Rotation(entity.getViewYRot(partialTicks), entity.getViewXRot(partialTicks), entity.yRotO, entity.xRotO);
	}

	public static Rotation of(Entity entity) {
		return of(entity, 1.0F);
	}
}
