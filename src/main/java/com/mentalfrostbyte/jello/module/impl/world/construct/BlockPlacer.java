package com.mentalfrostbyte.jello.module.impl.world.construct;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Finds the face to click to put a block at a position, and places it through {@code gameMode.useItemOn} (which
 * predicts the block and sends the use packet with its sequence number).
 */
public final class BlockPlacer {
	/** Where to click: {@code clicked}'s {@code face}, at {@code hit} (the face centre). */
	public record Target(BlockPos pos, BlockPos clicked, Direction face, Vec3 hit) {
	}

	private BlockPlacer() {
	}

	/**
	 * The nearest face of a solid, non-interactive neighbour of {@code pos} within {@code range} of {@code eye};
	 * otherwise, with {@code airPlace}, {@code pos} itself (vanilla places into a replaceable clicked block, so this
	 * also fills fluids that touch no solid block). Null when there is nothing to click.
	 */
	public static @Nullable Target find(ClientLevel level, Vec3 eye, BlockPos pos, double range, boolean airPlace) {
		Target best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Direction direction : Direction.values()) {
			BlockPos neighbour = pos.relative(direction);
			if (!isClickable(level, neighbour, level.getBlockState(neighbour))) {
				continue;
			}
			Direction face = direction.getOpposite();
			Vec3 hit = faceCentre(neighbour, face);
			double distance = eye.distanceTo(hit);
			if (distance <= range && distance < bestDistance) {
				best = new Target(pos, neighbour, face, hit);
				bestDistance = distance;
			}
		}
		if (best == null && airPlace) {
			Vec3 centre = Vec3.atCenterOf(pos);
			if (eye.distanceTo(centre) <= range) {
				best = new Target(pos, pos, Direction.UP, centre);
			}
		}
		return best;
	}

	/**
	 * A wall face for a torch at {@code pos} (a horizontal neighbour sturdy on the side facing {@code pos} and not in
	 * {@code avoid}), else the top of the block below; null if neither.
	 */
	public static @Nullable Target findTorch(ClientLevel level, Vec3 eye, BlockPos pos, double range, java.util.function.Predicate<BlockPos> avoid) {
		Target best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			BlockPos wall = pos.relative(direction);
			Direction face = direction.getOpposite();
			BlockState state = level.getBlockState(wall);
			if (avoid.test(wall) || !state.isFaceSturdy(level, wall, face) || !isClickable(level, wall, state)) {
				continue;
			}
			Vec3 hit = faceCentre(wall, face);
			double distance = eye.distanceTo(hit);
			if (distance <= range && distance < bestDistance) {
				best = new Target(pos, wall, face, hit);
				bestDistance = distance;
			}
		}
		if (best == null) {
			BlockPos below = pos.below();
			BlockState state = level.getBlockState(below);
			if (Block.canSupportCenter(level, below, Direction.UP) && isClickable(level, below, state)) {
				Vec3 hit = faceCentre(below, Direction.UP);
				if (eye.distanceTo(hit) <= range) {
					best = new Target(pos, below, Direction.UP, hit);
				}
			}
		}
		return best;
	}

	/** Clicks the target with the selected item. Returns true when the server-side use was predicted to succeed. */
	public static boolean place(Minecraft mc, LocalPlayer player, Target target) {
		BlockHitResult hit = new BlockHitResult(target.hit(), target.face(), target.clicked(), false);
		InteractionResult result = mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
		if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
			player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
		}
		return result.consumesAction();
	}

	/** A block that can be clicked to place against: solid, not replaceable, not a fluid, and opens nothing. */
	public static boolean isClickable(ClientLevel level, BlockPos pos, BlockState state) {
		if (state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty()
				|| state.getCollisionShape(level, pos).isEmpty()) {
			return false;
		}
		Block block = state.getBlock();
		return !(block instanceof BaseEntityBlock) && state.getMenuProvider(level, pos) == null
				&& !(block instanceof NoteBlock) && !(block instanceof LeverBlock) && !(block instanceof DiodeBlock)
				&& !(block instanceof CakeBlock) && !state.is(BlockTags.DOORS) && !state.is(BlockTags.TRAPDOORS)
				&& !state.is(BlockTags.FENCE_GATES) && !state.is(BlockTags.BUTTONS) && !state.is(BlockTags.BEDS);
	}

	public static Vec3 faceCentre(BlockPos pos, Direction face) {
		return new Vec3(pos.getX() + 0.5 + face.getStepX() * 0.5, pos.getY() + 0.5 + face.getStepY() * 0.5,
				pos.getZ() + 0.5 + face.getStepZ() * 0.5);
	}
}
