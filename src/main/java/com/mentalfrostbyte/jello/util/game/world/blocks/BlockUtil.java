package com.mentalfrostbyte.jello.util.game.world.blocks;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.world.pathing.BlockCache;
import com.mentalfrostbyte.mixin.commands.LocalPlayerAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Block placement, raytrace and face-rotation helpers (53 dependents upstream). C4 facade.
 * <p>Generated names renamed (docs/renames/F3.md): {@code method34564}→{@link #rayTracePos},
 * {@code method34573}→{@link #getStateIndex}, {@code method34581}→{@link #getFaceCenterRotations},
 * {@code method34580}→{@link #getPlacementFacing}, {@code method34549}→{@link #sortPlayersFarthestFirst},
 * {@code method34569}→{@link #rayTraceFromOffset}, {@code method34570}→{@link #rayTraceToBlockCenter},
 * {@code method34542}→{@link #getRotationsToFace}, {@code method34538}→{@link #canPlaceBlockAt},
 * {@code method34566}→{@link #rayTraceBelowFeet}, {@code Class3583}→{@link PlayerDistanceComparator}.
 * <p>26.3 notes for lane D: {@code Material.isReplaceable()} → {@code BlockState.canBeReplaced()};
 * {@code RayTraceContext} → {@code ClipContext}, {@code world.rayTraceBlocks} → {@code level.clip};
 * {@code lastReportedPosX} → {@code LocalPlayer.xLast} (private; read through {@code LocalPlayerAccessor});
 * {@code playerController.getBlockReachDistance()} → {@code player.blockInteractionRange()} (BLOCK_INTERACTION_RANGE attribute);
 * {@code world.getCollisionShapes} → {@code level.getBlockCollisions}; {@code checkNoEntityCollision} → {@code level.isUnobstructed}.
 */
public class BlockUtil implements MinecraftUtil {

	/** Blocks scaffold/InvManager never place. Data list, ported as is (duplicate TRAPPED_CHEST removed). */
	public static List<Block> blocksToNotPlace = List.of(
			Blocks.AIR,
			Blocks.WATER,
			Blocks.LAVA,
			Blocks.ENCHANTING_TABLE,
			Blocks.CARPET.pick(DyeColor.BLACK),
			Blocks.GLASS_PANE,
			Blocks.IRON_BARS,
			Blocks.ICE,
			Blocks.PACKED_ICE,
			Blocks.CHEST,
			Blocks.TRAPPED_CHEST,
			Blocks.TORCH,
			Blocks.ANVIL,
			Blocks.NOTE_BLOCK,
			Blocks.JUKEBOX,
			Blocks.TNT,
			Blocks.REDSTONE_WIRE,
			Blocks.LEVER,
			Blocks.COBBLESTONE_WALL,
			Blocks.OAK_FENCE,
			Blocks.TALL_GRASS,
			Blocks.TRIPWIRE,
			Blocks.TRIPWIRE_HOOK,
			Blocks.RAIL,
			Blocks.LILY_PAD,
			Blocks.RED_MUSHROOM,
			Blocks.BROWN_MUSHROOM,
			Blocks.VINE,
			Blocks.ACACIA_TRAPDOOR,
			Blocks.LADDER,
			Blocks.FURNACE,
			Blocks.SAND,
			Blocks.CACTUS,
			Blocks.DISPENSER,
			Blocks.DROPPER,
			Blocks.CRAFTING_TABLE,
			Blocks.COBWEB,
			Blocks.PUMPKIN,
			Blocks.ACACIA_SAPLING);

	/** Block position hit by a ray from the last reported eye position; null on miss. Was {@code method34564}. */
	public static BlockPos rayTracePos(float yaw, float pitch, float range) {
		BlockHitResult hit = rayTrace(yaw, pitch, range);
		return hit.getType() == HitResult.Type.MISS ? null : hit.getBlockPos();
	}

	/** Index of {@code state} among its block's possible states (snow layers: 0 = one layer). Was {@code method34573}. */
	public static int getStateIndex(BlockState state) {
		return state.getBlock().getStateDefinition().getPossibleStates().indexOf(state);
	}

	/** Solid or non-replaceable block that can be clicked on (single snow layer excluded). */
	public static boolean isValidBlockPosition(BlockPos blockPos) {
		if (blockPos == null || mc.level == null) {
			return false;
		}
		BlockState state = mc.level.getBlockState(blockPos);
		Block block = state.getBlock();
		BlockState defaultState = block.defaultBlockState();
		return (defaultState.isSolid() || !defaultState.canBeReplaced())
				&& (!(block instanceof SnowLayerBlock) || getStateIndex(state) != 0);
	}

	/** {yaw in [0,360), pitch} from the player's eye to the centre of a face. Was {@code method34581}. */
	public static float[] getFaceCenterRotations(BlockPos pos, Direction face) {
		double deltaX = pos.getX() + 0.5 - mc.player.getX() + face.getStepX() / 2.0;
		double deltaZ = pos.getZ() + 0.5 - mc.player.getZ() + face.getStepZ() / 2.0;
		double deltaY = mc.player.getY() + mc.player.getEyeHeight() - (pos.getY() + 0.5);
		double horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
		float yaw = (float) (Math.atan2(deltaZ, deltaX) * 180.0 / Math.PI) - 90.0F;
		float pitch = (float) (Math.atan2(deltaY, horizontalDistance) * 180.0 / Math.PI);
		if (yaw < 0.0F) {
			yaw += 360.0F;
		}
		return new float[]{yaw, pitch};
	}

	/**
	 * A random point on the {@code dir} face of {@code pos}.
	 * <p>Bug fixed: upstream never added the Y step, so the UP face gave a point on the bottom face.
	 */
	public static Vec3 getRandomlyOffsettedPos(Direction dir, BlockPos pos) {
		double x = pos.getX() + Math.max(0, dir.getStepX()) + (dir.getStepX() != 0 ? 0.0 : Math.random());
		double y = pos.getY() + Math.max(0, dir.getStepY()) + (dir.getStepY() != 0 ? 0.0 : Math.random());
		double z = pos.getZ() + Math.max(0, dir.getStepZ()) + (dir.getStepZ() != 0 ? 0.0 : Math.random());
		return new Vec3(x, y, z);
	}

	public static boolean canPlaceAt(Player player, BlockPos placeAt) {
		return getDistance(player, placeAt) < getBlockReachDistance();
	}

	/** Sorts in place, nearest first, and returns the same list. */
	public static List<BlockPos> sortPositionsByDistance(List<BlockPos> positions) {
		positions.sort(Comparator.comparingDouble(pos -> getDistance(mc.player, pos)));
		return positions;
	}

	public static float getDistance(Entity entity, BlockPos pos) {
		return getDistance(entity, pos.getX(), pos.getY(), pos.getZ());
	}

	public static float getDistance(Entity entity, double x, double y, double z) {
		float xDist = (float) (entity.getX() - x);
		float yDist = (float) (entity.getY() - y);
		float zDist = (float) (entity.getZ() - z);
		return getDistance(xDist, yDist, zDist);
	}

	/** Distance to a block centre given feet-to-corner deltas (each shifted by 0.5). Pure math. */
	public static float getDistance(float xD, float yD, float zD) {
		return Mth.sqrt((xD - 0.5F) * (xD - 0.5F) + (yD - 0.5F) * (yD - 0.5F) + (zD - 0.5F) * (zD - 0.5F));
	}

	/** Horizontal face the player looks at {@code pos} from, or UP when steeper than 75°. Was {@code method34580}. */
	public static Direction getPlacementFacing(BlockPos pos) {
		float[] rotations = getFaceCenterRotations(pos, Direction.UP);
		float yaw = Mth.wrapDegrees(rotations[0]);
		Direction facing = Direction.UP;
		if (yaw >= 45.0F && yaw <= 135.0F) {
			facing = Direction.EAST;
		} else if (yaw >= 135.0F && yaw <= 180.0F || yaw <= -135.0F && yaw >= -180.0F) {
			facing = Direction.SOUTH;
		} else if (yaw <= -45.0F && yaw >= -135.0F) {
			facing = Direction.WEST;
		} else if (yaw >= -45.0F && yaw <= 45.0F) {
			facing = Direction.NORTH;
		}
		float pitch = Mth.wrapDegrees(rotations[1]);
		if (pitch > 75.0F || pitch < -75.0F) {
			facing = Direction.UP;
		}
		return facing;
	}

	/** Sorts in place, farthest first (render order for SimsESP/NameTags). Was {@code method34549}. */
	public static List<Player> sortPlayersFarthestFirst(List<Player> players) {
		players.sort(new PlayerDistanceComparator());
		return players;
	}

	/**
	 * Scaffold neighbour search around {@code basePos}: returns the first valid neighbour and the face to click.
	 * {@code excludeDown} skips {@link Direction#DOWN}.
	 */
	public static BlockCache findValidBlockCache(BlockPos basePos, boolean excludeDown) {
		Vec3i[] relativePositions = {
				new Vec3i(0, 0, 0),
				new Vec3i(-1, 0, 0),
				new Vec3i(1, 0, 0),
				new Vec3i(0, 0, 1),
				new Vec3i(0, 0, -1)
		};
		// {x, y, z, additive}: scaled neighbours at distance 1..4, then the same neighbours one block lower.
		int[][] patterns = {{1, 1, 1, 0}, {2, 1, 2, 0}, {3, 1, 3, 0}, {4, 1, 4, 0}, {0, -1, 0, 1}};
		for (int[] pattern : patterns) {
			for (Vec3i offset : relativePositions) {
				Vec3i check = pattern[3] == 0
						? new Vec3i(offset.getX() * pattern[0], offset.getY() * pattern[1], offset.getZ() * pattern[2])
						: new Vec3i(offset.getX() + pattern[0], offset.getY() + pattern[1], offset.getZ() + pattern[2]);
				for (Direction direction : Direction.values()) {
					if (direction == Direction.DOWN && excludeDown) {
						continue;
					}
					BlockPos neighbour = basePos.offset(check).relative(direction, -1);
					if (isValidBlockPosition(neighbour)) {
						return new BlockCache(neighbour, direction);
					}
				}
			}
		}
		return null;
	}

	/**
	 * Block ray from the last reported (server-side) eye position. {@code range == 0} uses the block reach.
	 * Never null: a miss is a MISS result, as upstream.
	 */
	public static BlockHitResult rayTrace(float yaw, float pitch, float range) {
		Vec3 start = lastReportedPosition().add(0.0, mc.player.getEyeHeight(), 0.0);
		return clipAlong(start, yaw, pitch, range);
	}

	/**
	 * Block ray from the eye at the position of a pre-motion {@code event} (the one about to be sent).
	 * {@code range == 0} uses the block reach.
	 * <p>Bug fixed: upstream started the ray at the event position but ended it relative to the last reported one.
	 */
	public static BlockHitResult rayTrace(float yaw, float pitch, float range, EventMotion event) {
		Vec3 start = new Vec3(event.getX(), event.getY() + mc.player.getEyeHeight(), event.getZ());
		return clipAlong(start, yaw, pitch, range);
	}

	/**
	 * Randomised rotations to a face of {@code bp}, relative to the player's current rotation (scaffold).
	 * TODO(D): upstream's switch falls through from UP into DOWN (UP behaves like DOWN). Keep that behaviour until a
	 * scaffold mode is verified in-game, then decide.
	 */
	public static float[] rotationsToBlock(BlockPos bp, Direction dir) {
		float offsetX = 0.0F;
		float offsetZ = 0.0F;
		float offsetY = (float) (0.4F + Math.random() * 0.1F);
		switch (dir) {
			case EAST:
				offsetX += 0.49F;
				break;
			case NORTH:
				offsetZ -= 0.49F;
				break;
			case SOUTH:
				offsetZ += 0.49F;
				break;
			case WEST:
				offsetX -= 0.49F;
				break;
			case UP:
				offsetY = 0.0F;
				offsetX = 0.26F - (float) (Math.random() * 0.2F);
				offsetZ = 0.26F - (float) (Math.random() * 0.2F);
				// fall through (upstream behaviour, see above)
			case DOWN:
				offsetY = 1.0F;
				offsetX = 0.26F - (float) (Math.random() * 0.2F);
				offsetZ = 0.26F - (float) (Math.random() * 0.2F);
		}
		long time = System.currentTimeMillis() - 500L;
		if (offsetX == 0.0F) {
			offsetX = (float) (0.1F - Math.sin(time / 1200.0) * 0.2);
		}
		if (offsetZ == 0.0F) {
			offsetZ = (float) (0.1F - Math.sin(time / 1000.0) * 0.2);
		}
		if (offsetY == 0.0F) {
			offsetY = (float) (0.6F - Math.sin(time / 1600.0) * 0.2);
		}
		return rotationsRelativeToPlayer(bp, offsetX, offsetY, offsetZ);
	}

	/** Block ray starting {@code forwardOffset} blocks ahead along the movement yaw. Was {@code method34569}. */
	public static HitResult rayTraceFromOffset(float yaw, float pitch, float range, float forwardOffset) {
		double moveYaw = MovementUtil.getYaw() * Math.PI / 180.0;
		Vec3 start = new Vec3(
				mc.player.getX() + Math.cos(moveYaw) * forwardOffset,
				mc.player.getY() + mc.player.getEyeHeight(),
				mc.player.getZ() + Math.sin(moveYaw) * forwardOffset);
		Vec3 end = lastReportedPosition().add(0.0, mc.player.getEyeHeight(), 0.0).add(lookVector(yaw, pitch).scale(effectiveRange(range)));
		return mc.level.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, cameraEntity()));
	}

	/** Block ray from the eye to the (jittered) bottom centre of {@code pos}. Was {@code method34570}. */
	public static HitResult rayTraceToBlockCenter(BlockPos pos) {
		ThreadLocalRandom random = ThreadLocalRandom.current();
		Vec3 eye = mc.player.getEyePosition();
		Vec3 target = new Vec3(pos.getX() + 0.5 + random.nextDouble(0.01, 0.04), pos.getY(), pos.getZ() + 0.5 + random.nextDouble(0.01, 0.04));
		return mc.level.clip(new ClipContext(eye, target, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, cameraEntity()));
	}

	/**
	 * Non-random rotations to a face of {@code pos}, relative to the player's rotation. Was {@code method34542}.
	 * Same UP→DOWN fall-through as {@link #rotationsToBlock}.
	 */
	public static float[] getRotationsToFace(BlockPos pos, Direction face) {
		float offsetX = 0.0F;
		float offsetZ = 0.0F;
		float offsetY = 0.0F;
		switch (face) {
			case EAST:
				offsetX += 0.49F;
				break;
			case NORTH:
				offsetZ -= 0.49F;
				break;
			case SOUTH:
				offsetZ += 0.49F;
				break;
			case WEST:
				offsetX -= 0.49F;
				break;
			case UP:
				// fall through (upstream behaviour, see rotationsToBlock)
			case DOWN:
				offsetY++;
		}
		return rotationsRelativeToPlayer(pos, offsetX, offsetY, offsetZ);
	}

	/**
	 * {@code pos} is free, no entity blocks {@code block}'s shape there, and it is not above the player. Was
	 * {@code method34538}.
	 * <p>Bug fixed: upstream tested the shape at the world origin (never moved to {@code pos}).
	 */
	public static boolean canPlaceBlockAt(Block block, BlockPos pos) {
		VoxelShape shape = block.defaultBlockState().getCollisionShape(mc.level, pos).move(pos);
		return !isValidBlockPosition(pos)
				&& mc.level.isUnobstructed(mc.player, shape)
				&& pos.getY() <= mc.player.blockPosition().getY();
	}

	public static Block getBlockFromPosition(BlockPos blockPos) {
		return mc.level.getBlockState(blockPos).getBlock();
	}

	/** The player's block interaction range (upstream {@code playerController.getBlockReachDistance()}). */
	public static float getBlockReachDistance() {
		return (float) mc.player.blockInteractionRange();
	}

	/** Short ray 2.3 blocks ahead at feet level along {@code yaw} (scaffold support search). Was {@code method34566}. */
	public static BlockHitResult rayTraceBelowFeet(float yaw) {
		Vec3 last = lastReportedPosition();
		Vec3 start = new Vec3(last.x, last.y - 0.8F, last.z);
		double yawRad = Math.toRadians(yaw);
		double reach = 2.3F;
		Vec3 end = new Vec3(
				last.x - Math.sin(yawRad) * reach,
				last.y - 0.8F - (mc.player.input.keyPresses.jump() ? 0.6F : 0.0F),
				last.z + Math.cos(yawRad) * reach);
		return mc.level.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, cameraEntity()));
	}

	/** Rotations to the support block ahead of the player's feet, or null when there is none. */
	public static float[] getRotationsToBlock() {
		BlockHitResult hit = rayTraceBelowFeet(MovementUtil.getYaw() - 270.0F);
		if (hit.getType() == HitResult.Type.MISS) {
			return null;
		}
		Vec3 location = hit.getLocation();
		double deltaX = location.x - mc.player.getX();
		double deltaY = location.y - (mc.player.getY() + mc.player.getEyeHeight());
		double deltaZ = location.z - mc.player.getZ();
		return relativeRotations(deltaX, deltaY, deltaZ);
	}

	/** Every position in a cube of half-size {@code range} around the player (y outermost, as upstream). */
	public static List<BlockPos> getBlockPositionsInRange(float range) {
		List<BlockPos> positions = new ArrayList<>();
		for (float y = -range; y <= range; y++) {
			for (float x = -range; x <= range; x++) {
				for (float z = -range; z <= range; z++) {
					positions.add(BlockPos.containing(mc.player.getX() + x, mc.player.getY() + y, mc.player.getZ() + z));
				}
			}
		}
		return positions;
	}

	/** True when any collision exists within {@code yBounds} below the entity's box ("grounded" test). */
	public static boolean isAboveBounds(Entity entity, float yBounds) {
		AABB box = entity.getBoundingBox();
		AABB below = new AABB(box.minX, box.minY - yBounds, box.minZ, box.maxX, box.maxY, box.maxZ);
		return entity.level().getCollisions(entity, below).iterator().hasNext();
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Helpers

	private static Vec3 lastReportedPosition() {
		LocalPlayerAccessor player = (LocalPlayerAccessor) mc.player;
		return new Vec3(player.sigmaD$getXLast(), player.sigmaD$getYLast(), player.sigmaD$getZLast());
	}

	private static Entity cameraEntity() {
		Entity camera = mc.getCameraEntity();
		return camera != null ? camera : mc.player;
	}

	private static float effectiveRange(float range) {
		return range == 0.0F ? getBlockReachDistance() : range;
	}

	/** Unit look vector for {@code yaw/pitch} in degrees (upstream's inline sin/cos). */
	private static Vec3 lookVector(float yaw, float pitch) {
		float yawRad = (float) Math.toRadians(yaw);
		float pitchRad = (float) Math.toRadians(pitch);
		return new Vec3(-Mth.sin(yawRad) * Mth.cos(pitchRad), -Mth.sin(pitchRad), Mth.cos(yawRad) * Mth.cos(pitchRad));
	}

	private static BlockHitResult clipAlong(Vec3 start, float yaw, float pitch, float range) {
		Vec3 end = start.add(lookVector(yaw, pitch).scale(effectiveRange(range)));
		return mc.level.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, cameraEntity()));
	}

	/** Rotations to {@code pos} + (0.5 + offsetX, offsetY - 0.02, 0.5 + offsetZ), relative to the player's rotation. */
	private static float[] rotationsRelativeToPlayer(BlockPos pos, float offsetX, float offsetY, float offsetZ) {
		double deltaX = pos.getX() + 0.5 - mc.player.getX() + offsetX;
		double deltaY = pos.getY() - 0.02 - (mc.player.getY() + mc.player.getEyeHeight()) + offsetY;
		double deltaZ = pos.getZ() + 0.5 - mc.player.getZ() + offsetZ;
		return relativeRotations(deltaX, deltaY, deltaZ);
	}

	/** {yaw, pitch} towards the delta, written as the player's rotation plus the wrapped difference. */
	private static float[] relativeRotations(double deltaX, double deltaY, double deltaZ) {
		double horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
		float yaw = (float) (Math.atan2(deltaZ, deltaX) * 180.0 / Math.PI) - 90.0F;
		float pitch = (float) (-(Math.atan2(deltaY, horizontalDistance) * 180.0 / Math.PI));
		return new float[]{
				mc.player.getYRot() + Mth.wrapDegrees(yaw - mc.player.getYRot()),
				mc.player.getXRot() + Mth.wrapDegrees(pitch - mc.player.getXRot())
		};
	}

	/** Farthest-first player comparator. Was {@code Class3583}. */
	public static final class PlayerDistanceComparator implements Comparator<Player> {
		@Override
		public int compare(Player a, Player b) {
			return Float.compare(mc.player.distanceTo(b), mc.player.distanceTo(a));
		}
	}
}
