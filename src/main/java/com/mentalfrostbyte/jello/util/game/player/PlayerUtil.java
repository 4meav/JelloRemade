package com.mentalfrostbyte.jello.util.game.player;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.system.other.SimpleEntryPair;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Entity lists, collision probes and liquid/void checks (19 dependents upstream). C4 facade.
 * <p>26.3 notes for lane D: {@code world.entitiesById} → {@code level.entitiesForRendering()};
 * {@code getAllowedMovement} → {@code Entity.collide(Vec3)} (private: invoker); {@code FlyingEntity/SlimeEntity/MonsterEntity}
 * → {@code FlyingMob/Slime/Monster}; void checks must use {@code level.getMinY()}, not {@code y < 1}.
 */
public class PlayerUtil implements MinecraftUtil {

	/** Scratch arrays used by {@code RenderUtil.worldToScreen} (lane B). Names kept verbatim for the render port. */
	public static final float[] field24951 = new float[4];
	public static final float[] field24952 = new float[4];

	/** Point inside {@code box} (95% shrunk) closest to the player's eye. */
	public static Vec3 getBoundingBoxCenter(AABB box) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Owner names for a tamed mob's owner UUID. Upstream called the third-party {@code api.ashcon.app}.
	 * TODO(D): resolve through the tab list / Mojang session server (or drop the feature). Never block the caller thread.
	 */
	public static List<String> getMobOwners(String uuid) throws Exception {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Every entity in the client level. */
	public static List<Entity> getEntitesInWorld() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * First horizontal direction (E, W, S, N) with a collision within {@code distance}, paired with the position the
	 * player can reach by moving one block that way; null when free. Used by Phase/Spider.
	 */
	public static SimpleEntryPair<Direction, Vec3> findCollisionDirection(double distance) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** True when the player's box (shrunk 1e-7 horizontally) intersects any block collision. */
	public static boolean isCollidingWithSurroundingBlocks() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static List<Entity> getAllEntitiesInWorld() {
		return getEntitesInWorld();
	}

	public static EntityTypeCategory getEntityCategory(Entity entity) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Distance from the player's eye to {@code position}. */
	public static double getDistanceTo(Vec3 position) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static double getDistanceToBoundingBox(AABB boundingBox) {
		return getDistanceTo(getBoundingBoxCenter(boundingBox));
	}

	/** True when there is ground within one block below the player (or below the ridden vehicle's path). */
	public static boolean isPlayerInCollision() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static boolean inLiquid(Entity entity) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * True when {@code entity} is airborne with nothing below it down to the world bottom (void test).
	 * TODO(D): upstream used {@code posY < 1.0}; use {@code level.getMinY()}.
	 */
	public static boolean isEntityAboveGround(Entity entity) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public enum EntityTypeCategory {
		MONSTER,
		PLAYER,
		NON_PLAYER,
		AIRBORNE
	}
}
