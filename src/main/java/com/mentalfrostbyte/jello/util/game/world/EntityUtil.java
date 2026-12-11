package com.mentalfrostbyte.jello.util.game.world;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Entity targeting, raytrace and attack helpers (11 dependents upstream). C4 facade.
 * <p>Renamed: {@code method17714} → {@link #rayTraceEntity(Entity, float, float, Predicate, double)}.
 * Sigma's own {@code EntityRayTraceResult} is replaced by Mojang's {@link EntityHitResult}.
 * <p>26.3 notes for lane D: attacks are {@code ServerboundAttackPacket(entityId)} (send it through
 * {@code mc.gameMode.attack(player, target)}, never by hand); {@code getEntitiesInAABBexcluding} →
 * {@code level.getEntities(Entity, AABB, Predicate)}; {@code AxisAlignedBB.rayTrace} → {@code AABB.clip};
 * reach comes from {@code player.entityInteractionRange()}.
 */
public class EntityUtil implements MinecraftUtil {

	/** Target sorter by KillAura "Sort mode": "Health", "Armor", "Ticks", anything else = distance. */
	public static Comparator<LivingEntity> sortEntities(String mode) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Attacks {@code target} and optionally swings. 1.9+ order: attack, reset the attack strength ticker, then swing
	 * only when the cooldown allows. TODO(D): the 1.8 (ViaMCP) branch is dropped; upstream also sent a raw
	 * {@code CUseEntityPacket} before {@code attackEntity}, which double-attacked. Use {@code mc.gameMode.attack} only.
	 */
	public static void swing(Entity target, boolean swing) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Entity hit by a ray from the eye at {@code yaw/pitch}; null on miss. */
	public static Entity getEntityFromRayTrace(float yaw, float pitch, float reachDistanceModifier, double boundingBoxExpansion) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Ray from the eye at {@code yaw/pitch} against entities matching {@code filter}; when {@code target} is non-null
	 * only that entity counts. Was {@code method17714}.
	 * TODO(D): upstream squared {@code range} before using it as the ray length (ray was range² long). Use range.
	 */
	public static EntityHitResult rayTraceEntity(Entity target, float yaw, float pitch, Predicate<Entity> filter, double range) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Every loaded entity matching {@code filter} (name kept from upstream, typo included). */
	public static <T extends Entity> List<T> getEntitesInWorld(Predicate<T> filter) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Ray from the eye at {@code yaw/pitch} against living and falling-block entities.
	 * TODO(D): upstream used {@code reachDistanceModifier²} as the max distance even when the modifier was 0 (then
	 * the reach fell back to block reach for the ray but the distance cap was 0, so nothing ever hit). Use the
	 * effective reach for both.
	 */
	public static EntityHitResult rayTraceFromPlayer(float yaw, float pitch, float reachDistanceModifier, double boundingBoxExpansion) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static boolean isVecWithinBox(Vec3 vec, AABB box) {
		return vec.x >= box.minX
				&& vec.x <= box.maxX
				&& vec.y >= box.minY
				&& vec.y <= box.maxY
				&& vec.z >= box.minZ
				&& vec.z <= box.maxZ;
	}

	/** Closest entity (by squared distance) whose expanded box the segment hits; an entity containing the source wins. */
	public static EntityHitResult traceEntityRay(Level world, Entity sourceEntity, Vec3 startPos, Vec3 endPos, AABB searchBox,
	                                             Predicate<Entity> entityFilter, double maxDistance, double boundingBoxExpansion) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Point inside {@code box} (95% shrunk) closest to the player's eye. Same as {@code PlayerUtil.getBoundingBoxCenter}. */
	public static Vec3 getCenteredPosition(AABB box) {
		Vec3 center = box.getCenter();
		double minY = box.minY;
		double height = (box.maxY - minY) * 0.95;
		double width = (box.maxX - box.minX) * 0.95;
		double depth = (box.maxZ - box.minZ) * 0.95;
		double y = Math.max(minY, Math.min(minY + height, mc.player.getY() + mc.player.getEyeHeight()));
		double x = Math.max(center.x - width / 2.0, Math.min(center.x + width / 2.0, mc.player.getX()));
		double z = Math.max(center.z - depth / 2.0, Math.min(center.z + depth / 2.0, mc.player.getZ()));
		return new Vec3(x, y, z);
	}

	/** True when the player's look ray reaches {@code entity}'s box (grown 0.3) with no block in between. */
	public static boolean rayTraceEntity(Player player, Entity entity) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static Vec3 getCenteredHitbox(Entity entity) {
		return getCenteredPosition(entity.getBoundingBox());
	}

	/** Every player entity in the client level, including the local player. */
	public static List<Player> getPlayerEntities() {
		throw new UnsupportedOperationException("TODO(D)");
	}
}
