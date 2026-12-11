package com.mentalfrostbyte.jello.util.game.world;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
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
		return switch (mode) {
			case "Health" -> Comparator.comparingDouble(LivingEntity::getHealth);
			case "Armor" -> Comparator.comparingDouble(LivingEntity::getArmorValue);
			case "Ticks" -> Comparator.comparingDouble(entity -> entity.tickCount);
			default -> Comparator.comparingDouble(entity -> entity.distanceTo(mc.player));
		};
	}

	/**
	 * Attacks {@code target} and, when {@code swing} is set, swings like vanilla {@code startAttack}: the arm animation
	 * plus {@code ServerboundPunchPacket}. {@code gameMode.attack} already resets the attack strength ticker.
	 * <p>Upstream bugs not ported: the 1.8 (ViaMCP) branch; a raw {@code CUseEntityPacket} sent before
	 * {@code attackEntity}, which attacked twice; and a swing gated on the cooldown read after the reset, so it never
	 * swung.
	 */
	public static void swing(Entity target, boolean swing) {
		if (target == null || mc.player == null || mc.gameMode == null) {
			return;
		}
		mc.gameMode.attack(mc.player, target);
		if (swing) {
			mc.player.swing(InteractionHand.MAIN_HAND, mc.player.getMainHandItem().getAttackAnimation(), false);
			mc.player.connection.send(ServerboundPunchPacket.INSTANCE);
		}
	}

	/** Entity hit by a ray from the eye at {@code yaw/pitch}; null on miss. */
	public static Entity getEntityFromRayTrace(float yaw, float pitch, float reachDistanceModifier, double boundingBoxExpansion) {
		EntityHitResult result = rayTraceFromPlayer(yaw, pitch, reachDistanceModifier, boundingBoxExpansion);
		return result == null ? null : result.getEntity();
	}

	/**
	 * Ray from the eye at {@code yaw/pitch} against entities matching {@code filter}; when {@code target} is non-null
	 * only that entity counts. The result's location is relative to the hit entity's position, which is what
	 * {@code ServerboundInteractPacket} takes (InteractAutoBlock passes it straight through). Was {@code method17714}.
	 * <p>Bug fixed: upstream squared {@code range} before using it as the ray length (the ray was range² long).
	 */
	public static EntityHitResult rayTraceEntity(Entity target, float yaw, float pitch, Predicate<Entity> filter, double range) {
		if (mc.player == null || mc.level == null) {
			return null;
		}
		Vec3 eye = mc.player.getEyePosition();
		Vec3 look = RotationService.getLookVector(pitch, yaw);
		Vec3 end = eye.add(look.scale(range));
		double closest = range * range;
		Entity hitEntity = null;
		Vec3 hitOffset = null;

		AABB searchBox = mc.player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
		for (Entity entity : mc.level.getEntities(mc.player, searchBox, filter)) {
			Optional<Vec3> hit = entity.getBoundingBox().clip(eye, end);
			if (hit.isPresent() && (target == null || entity == target)) {
				double distance = eye.distanceToSqr(hit.get());
				if (distance < closest) {
					hitOffset = hit.get().subtract(entity.position());
					hitEntity = entity;
					closest = distance;
				}
			}
		}
		return hitEntity == null ? null : new EntityHitResult(hitEntity, hitOffset);
	}

	/** Every loaded entity matching {@code filter} (name kept from upstream, typo included). */
	public static <T extends Entity> List<T> getEntitesInWorld(Predicate<T> filter) {
		List<T> result = new ArrayList<>();
		if (mc.level == null) {
			return result;
		}
		for (Entity entity : mc.level.entitiesForRendering()) {
			@SuppressWarnings("unchecked")
			T candidate = (T) entity;
			if (filter.test(candidate)) {
				result.add(candidate);
			}
		}
		return result;
	}

	/**
	 * Ray from the eye at {@code yaw/pitch} against living and falling-block entities.
	 * A {@code reachDistanceModifier} of 0 means the player's entity interaction range.
	 * <p>Bug fixed: upstream used {@code reachDistanceModifier²} as the max distance even when the modifier was 0
	 * (the ray fell back to block reach but the distance cap was 0, so nothing ever hit). The effective reach is
	 * used for both.
	 */
	public static EntityHitResult rayTraceFromPlayer(float yaw, float pitch, float reachDistanceModifier, double boundingBoxExpansion) {
		Entity camera = mc.getCameraEntity();
		if (mc.player == null || mc.level == null || camera == null) {
			return null;
		}
		double reach = reachDistanceModifier != 0.0F ? reachDistanceModifier : mc.player.entityInteractionRange();
		Vec3 eye = mc.player.getEyePosition();
		Vec3 look = RotationService.getLookVector(pitch, yaw);
		Vec3 end = eye.add(look.scale(reach));
		AABB searchBox = camera.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0);
		return traceEntityRay(mc.level, camera, eye, end, searchBox,
				entity -> entity instanceof LivingEntity || entity instanceof FallingBlockEntity,
				reach * reach, boundingBoxExpansion);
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
		double closestDistance = maxDistance;
		Entity closestEntity = null;
		for (Entity entity : world.getEntities(sourceEntity, searchBox, entityFilter)) {
			AABB expandedBox = entity.getBoundingBox().inflate(boundingBoxExpansion);
			Optional<Vec3> hit = expandedBox.clip(startPos, endPos);
			if (hit.isEmpty()) {
				if (isVecWithinBox(sourceEntity.position(), expandedBox)) {
					closestEntity = entity;
					break;
				}
			} else {
				double distance = startPos.distanceToSqr(hit.get());
				if (distance < closestDistance) {
					closestEntity = entity;
					closestDistance = distance;
				}
			}
		}
		return closestEntity == null ? null : new EntityHitResult(closestEntity);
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

	/**
	 * True when the player's look ray reaches {@code entity}'s box (grown 0.3) within block reach with no block in
	 * between. Upstream returned false whenever any block lay within reach on the ray, even behind the entity; this
	 * port only checks the stretch up to the entity.
	 */
	public static boolean rayTraceEntity(Player player, Entity entity) {
		Vec3 eye = player.getEyePosition(1.0F);
		Vec3 end = eye.add(player.getViewVector(1.0F).scale(player.blockInteractionRange()));
		Optional<Vec3> hit = entity.getBoundingBox().inflate(0.3).clip(eye, end);
		if (hit.isEmpty()) {
			return false;
		}
		BlockHitResult blockHit = player.level().clip(new ClipContext(eye, hit.get(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return blockHit.getType() == HitResult.Type.MISS;
	}

	public static Vec3 getCenteredHitbox(Entity entity) {
		return getCenteredPosition(entity.getBoundingBox());
	}

	/** Every player entity in the client level, including the local player. */
	public static List<Player> getPlayerEntities() {
		return mc.level == null ? new ArrayList<>() : new ArrayList<>(mc.level.players());
	}
}
