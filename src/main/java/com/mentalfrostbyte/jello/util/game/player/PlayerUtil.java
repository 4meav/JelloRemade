package com.mentalfrostbyte.jello.util.game.player;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.world.EntityUtil;
import com.mentalfrostbyte.jello.util.system.other.SimpleEntryPair;
import com.mentalfrostbyte.mixin.commands.EntityInvoker;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Entity lists, collision probes and liquid/void checks (19 dependents upstream). C4 facade.
 * <p>26.3 notes for lane D: {@code world.entitiesById} → {@code level.entitiesForRendering()};
 * {@code getAllowedMovement} → {@code Entity.collide(Vec3)} (private: {@code EntityInvoker}); void checks use
 * {@code level.getMinY()}, not {@code y < 1}.
 */
public class PlayerUtil implements MinecraftUtil {

	/** Scratch arrays used by {@code RenderUtil.worldToScreen} (lane B). Names kept verbatim for the render port. */
	public static final float[] field24951 = new float[4];
	public static final float[] field24952 = new float[4];

	/** Point inside {@code box} (95% shrunk) closest to the player's eye. */
	public static Vec3 getBoundingBoxCenter(AABB box) {
		return EntityUtil.getCenteredPosition(box);
	}

	/**
	 * Owner names for a tamed mob's owner UUID: the owner's tab-list name, or "Unknown owner" when the owner is not
	 * online (or {@code uuid} is malformed). Upstream asked the third-party {@code api.ashcon.app} over HTTP; the port
	 * makes no network call and never blocks.
	 */
	public static List<String> getMobOwners(String uuid) throws Exception {
		List<String> names = new ArrayList<>();
		PlayerInfo info = null;
		if (mc.getConnection() != null) {
			try {
				info = mc.getConnection().getPlayerInfo(UUID.fromString(uuid));
			} catch (IllegalArgumentException ignored) {
			}
		}
		names.add(info != null ? info.getProfile().name() : JelloText.t("util.player.unknownOwner", "Unknown owner"));
		return names;
	}

	/** Every entity in the client level. */
	public static List<Entity> getEntitesInWorld() {
		List<Entity> entities = new ArrayList<>();
		if (mc.level != null) {
			mc.level.entitiesForRendering().forEach(entities::add);
		}
		return entities;
	}

	/**
	 * First horizontal direction (E, W, S, N) with a collision within {@code distance}, paired with the position the
	 * player can reach by moving one block that way; null when free. Used by Phase/Spider.
	 */
	public static SimpleEntryPair<Direction, Vec3> findCollisionDirection(double distance) {
		AABB box = mc.player.getBoundingBox();
		for (Direction direction : new Direction[]{Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH}) {
			AABB probe = box.expandTowards(distance * direction.getStepX(), 0.0, distance * direction.getStepZ());
			if (mc.level.getCollisions(mc.player, probe).iterator().hasNext()) {
				Vec3 allowed = ((EntityInvoker) mc.player).sigmaD$collide(new Vec3(direction.getStepX(), 0.0, direction.getStepZ()));
				return new SimpleEntryPair<>(direction, mc.player.position().add(allowed));
			}
		}
		return null;
	}

	/** True when the player's box, grown by 1e-7 horizontally, touches any collision. */
	public static boolean isCollidingWithSurroundingBlocks() {
		double buffer = 1.0E-7;
		AABB box = mc.player.getBoundingBox().expandTowards(buffer, 0.0, buffer).expandTowards(-buffer, 0.0, -buffer);
		return mc.level.getCollisions(mc.player, box).iterator().hasNext();
	}

	public static List<Entity> getAllEntitiesInWorld() {
		return getEntitesInWorld();
	}

	/**
	 * PLAYER, MONSTER (hostile mobs), NON_PLAYER (other living entities) or AIRBORNE (anything not living).
	 * <p>Bug fixed: upstream tested {@code MobEntity} first, so every animal and villager counted as a monster and ESP's
	 * "Show Passives" only ever showed armor stands. Hostility is {@link Enemy} (monsters, slimes, ghasts, phantoms).
	 */
	public static EntityTypeCategory getEntityCategory(Entity entity) {
		if (!(entity instanceof LivingEntity)) {
			return EntityTypeCategory.AIRBORNE;
		}
		if (entity instanceof Player) {
			return EntityTypeCategory.PLAYER;
		}
		return entity instanceof Enemy ? EntityTypeCategory.MONSTER : EntityTypeCategory.NON_PLAYER;
	}

	/** Distance from the player's eye to {@code position}. */
	public static double getDistanceTo(Vec3 position) {
		double deltaX = mc.player.getX() - position.x;
		double deltaY = mc.player.getY() + mc.player.getEyeHeight() - position.y;
		double deltaZ = mc.player.getZ() - position.z;
		return Math.sqrt(deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ);
	}

	public static double getDistanceToBoundingBox(AABB boundingBox) {
		return getDistanceTo(getBoundingBoxCenter(boundingBox));
	}

	/** True when there is ground within one block below the player (or below the ridden vehicle's path). */
	public static boolean isPlayerInCollision() {
		AABB box = mc.player.getBoundingBox().move(0.0, -1.0, 0.0);
		Entity vehicle = mc.player.getVehicle();
		if (vehicle != null) {
			double deltaX = vehicle.xo - vehicle.getX();
			double deltaZ = vehicle.zo - vehicle.getZ();
			box = vehicle.getBoundingBox().expandTowards(Math.abs(deltaX), 1.0, Math.abs(deltaZ));
		}
		return mc.level.getCollisions(mc.player, box).iterator().hasNext();
	}

	public static boolean inLiquid(Entity entity) {
		return entity.level().containsAnyLiquid(entity.getBoundingBox());
	}

	/**
	 * True when {@code entity} is below the world bottom, or airborne with nothing below it down to the bottom (void
	 * test). Upstream used {@code y < 1} and searched down to y = 0, both wrong since 1.18; this uses
	 * {@code level.getMinY()}.
	 */
	public static boolean isEntityAboveGround(Entity entity) {
		int minY = entity.level().getMinY();
		if (entity.getY() < minY + 1.0) {
			return true;
		}
		if (entity.onGround()) {
			return false;
		}
		AABB below = entity.getBoundingBox().expandTowards(0.0, minY - entity.getY(), 0.0);
		return !entity.level().getCollisions(entity, below).iterator().hasNext();
	}

	public enum EntityTypeCategory {
		MONSTER,
		PLAYER,
		NON_PLAYER,
		AIRBORNE
	}
}
