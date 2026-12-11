package com.mentalfrostbyte.jello.util.game.world.blocks;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.world.pathing.BlockCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/**
 * Block placement, raytrace and face-rotation helpers (53 dependents upstream). C4 facade.
 * <p>Generated names renamed (docs/renames/F3.md): {@code method34564}→{@link #rayTracePos},
 * {@code method34573}→{@link #getStateIndex}, {@code method34581}→{@link #getFaceCenterRotations},
 * {@code method34580}→{@link #getPlacementFacing}, {@code method34549}→{@link #sortPlayersFarthestFirst},
 * {@code method34569}→{@link #rayTraceFromOffset}, {@code method34570}→{@link #rayTraceToBlockCenter},
 * {@code method34542}→{@link #getRotationsToFace}, {@code method34538}→{@link #canPlaceBlockAt},
 * {@code method34566}→{@link #rayTraceBelowFeet}, {@code Class3583}→{@link PlayerDistanceComparator}.
 * <p>The {@code rayTrace(yaw, pitch, range, EventMotion)} overload is added when F1's events land on main.
 * <p>26.3 notes for lane D: {@code Material.isReplaceable()} → {@code BlockState.canBeReplaced()};
 * {@code RayTraceContext} → {@code ClipContext}, {@code world.rayTraceBlocks} → {@code level.clip};
 * {@code lastReportedPosX} → {@code LocalPlayer.xLast} (check name; private → accessor);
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
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Index of {@code state} among its block's possible states (snow layers: 0 = one layer). Was {@code method34573}. */
	public static int getStateIndex(BlockState state) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Solid or non-replaceable block that can be clicked on (single snow layer excluded). */
	public static boolean isValidBlockPosition(BlockPos blockPos) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** {yaw in [0,360), pitch} from the player's eye to the centre of a face. Was {@code method34581}. */
	public static float[] getFaceCenterRotations(BlockPos pos, Direction face) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** A random point on the {@code dir} face of {@code pos}. */
	public static Vec3 getRandomlyOffsettedPos(Direction dir, BlockPos pos) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static boolean canPlaceAt(Player player, BlockPos placeAt) {
		return getDistance(player, placeAt) < getBlockReachDistance();
	}

	/** Sorts in place, nearest first, and returns the same list. */
	public static List<BlockPos> sortPositionsByDistance(List<BlockPos> positions) {
		throw new UnsupportedOperationException("TODO(D)");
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
		throw new UnsupportedOperationException("TODO(D)");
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
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Block ray from the last reported (server-side) eye position. {@code range == 0} uses the block reach.
	 * TODO(D): upstream returns {@code BlockRayTraceResult} even on MISS; keep returning the MISS result (non-null).
	 */
	public static BlockHitResult rayTrace(float yaw, float pitch, float range) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Randomised rotations to a face of {@code bp}, relative to the player's current rotation (scaffold).
	 * TODO(D): upstream's switch falls through from UP into DOWN (UP behaves like DOWN). Keep that behaviour until a
	 * scaffold mode is verified in-game, then decide.
	 */
	public static float[] rotationsToBlock(BlockPos bp, Direction dir) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Block ray starting {@code forwardOffset} blocks ahead along the movement yaw. Was {@code method34569}. */
	public static HitResult rayTraceFromOffset(float yaw, float pitch, float range, float forwardOffset) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Block ray from the eye to the (jittered) bottom centre of {@code pos}. Was {@code method34570}. */
	public static HitResult rayTraceToBlockCenter(BlockPos pos) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Non-random rotations to a face of {@code pos}, relative to the player's rotation. Was {@code method34542}.
	 * Same UP→DOWN fall-through as {@link #rotationsToBlock}.
	 */
	public static float[] getRotationsToFace(BlockPos pos, Direction face) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** {@code pos} is free, no entity blocks {@code block}'s shape there, and it is not above the player. Was {@code method34538}. */
	public static boolean canPlaceBlockAt(Block block, BlockPos pos) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static Block getBlockFromPosition(BlockPos blockPos) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Upstream: {@code playerController.getBlockReachDistance()}. TODO(D): {@code (float) mc.player.blockInteractionRange()}. */
	public static float getBlockReachDistance() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Short ray 2.3 blocks ahead at feet level along {@code yaw} (scaffold support search). Was {@code method34566}. */
	public static BlockHitResult rayTraceBelowFeet(float yaw) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Rotations to the support block ahead of the player's feet, or null when there is none. */
	public static float[] getRotationsToBlock() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Every position in a cube of half-size {@code range} around the player (y outermost, as upstream). */
	public static List<BlockPos> getBlockPositionsInRange(float range) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** True when any collision exists within {@code yBounds} below the entity's box ("grounded" test). */
	public static boolean isAboveBounds(Entity entity, float yBounds) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Farthest-first player comparator. Was {@code Class3583}. */
	public static final class PlayerDistanceComparator implements Comparator<Player> {
		@Override
		public int compare(Player a, Player b) {
			return Float.compare(mc.player.distanceTo(b), mc.player.distanceTo(a));
		}
	}
}
