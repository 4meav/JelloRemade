package com.mentalfrostbyte.jello.module.impl.world.util;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.impl.world.construct.ConstructInventory;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * Shared helpers for the Jello 6 world modules (lane j6-world). Built on lane W's {@code construct} helpers
 * ({@link BlockPlacer}, {@link ConstructInventory}) so placing and item handling work the same way as Printer,
 * HighwayBuilder and Tunneler: aim in the Motion pre event, act in {@link EventMotion#attackPost} so the server sees
 * the rotation first, and every use goes through {@code MultiPlayerGameMode} (block-prediction sequence numbers).
 */
public final class WorldActions {
	private static final Minecraft mc = Minecraft.getInstance();

	private WorldActions() {
	}

	/** Server-side ("silent") rotation to {@code target} for this tick's movement packet, as KillAura and AutoFarm aim. */
	public static void aim(EventMotion event, Vec3 target) {
		LocalPlayer player = mc.player;
		float[] rotation = RotationService.getRotationsToVector(player.getEyePosition(), target);
		float yaw = RotationService.calculate(player.getYRot(), rotation[0], 360.0F);
		float pitch = Math.max(-90.0F, Math.min(90.0F, rotation[1]));
		RotationService.setRotation(yaw, pitch);
		event.setYaw(yaw);
		event.setPitch(pitch);
	}

	/** Aims straight up or down (buckets, pillaring), keeping the yaw. */
	public static void aimPitch(EventMotion event, float pitch) {
		float yaw = mc.player.getYRot();
		RotationService.setRotation(yaw, pitch);
		event.setYaw(yaw);
		event.setPitch(pitch);
	}

	/**
	 * Makes the main hand hold a stack matching {@code filter}: selects it in the hotbar, or swaps it in from the main
	 * inventory when no container is open. Returns true when the main hand holds one now.
	 */
	public static boolean hold(LocalPlayer player, Predicate<ItemStack> filter) {
		if (filter.test(player.getMainHandItem())) {
			return true;
		}
		int slot = ConstructInventory.find(player, filter);
		if (slot < 0) {
			return false;
		}
		if (slot >= ConstructInventory.HOTBAR_SIZE) {
			if (player.containerMenu != player.inventoryMenu) {
				return false;
			}
			int hotbar = ConstructInventory.swapTarget(player, filter, -1);
			ConstructInventory.swapIntoHotbar(player, slot, hotbar);
			slot = hotbar;
		}
		ConstructInventory.select(player, slot);
		return filter.test(player.getMainHandItem());
	}

	/**
	 * Selects inventory slot {@code slot} (0-35): at once for the hotbar, after a swap into the hotbar for the main
	 * inventory (only with no container open). Returns true when the main hand holds that stack now.
	 */
	public static boolean holdSlot(LocalPlayer player, int slot) {
		if (slot < 0) {
			return false;
		}
		if (slot >= ConstructInventory.HOTBAR_SIZE) {
			if (player.containerMenu != player.inventoryMenu) {
				return false;
			}
			ItemStack stack = player.getInventory().getItem(slot);
			int hotbar = ConstructInventory.swapTarget(player, candidate -> ItemStack.isSameItem(candidate, stack), -1);
			ConstructInventory.swapIntoHotbar(player, slot, hotbar);
			slot = hotbar;
		}
		ConstructInventory.select(player, slot);
		return true;
	}

	/** True if the hotbar, or the main inventory with no container open, has a matching stack. */
	public static boolean has(LocalPlayer player, Predicate<ItemStack> filter) {
		return ConstructInventory.find(player, filter) >= 0;
	}

	public static int count(LocalPlayer player, Predicate<ItemStack> filter) {
		return ConstructInventory.count(player, filter);
	}

	/** A block item whose block is in {@code blocks}; any full solid block item when the list is empty. */
	public static Predicate<ItemStack> blockItem(List<net.minecraft.world.level.block.Block> blocks) {
		return stack -> !stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem
				&& (blocks.isEmpty() ? blockItem.getBlock().defaultBlockState().isCollisionShapeFullBlock(mc.level, BlockPos.ZERO)
				&& !(blockItem.getBlock() instanceof net.minecraft.world.level.block.FallingBlock)
				&& blockItem.getBlock().defaultBlockState().getMenuProvider(mc.level, BlockPos.ZERO) == null
				: blocks.contains(blockItem.getBlock()));
	}

	/** True when a block can go at {@code pos}: the space is replaceable and no entity is in the way. */
	public static boolean canPlaceAt(ClientLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!state.canBeReplaced() || !level.getWorldBorder().isWithinBounds(pos)
				|| pos.getY() < level.getMinY() || pos.getY() > level.getMaxY()) {
			return false;
		}
		return level.isUnobstructed(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), pos, CollisionContext.empty());
	}

	/** Where to click to put a block at {@code pos} within the player's reach, or null. */
	public static BlockPlacer.@Nullable Target placeTarget(LocalPlayer player, BlockPos pos, boolean airPlace) {
		return BlockPlacer.find(mc.level, player.getEyePosition(), pos, player.blockInteractionRange(), airPlace);
	}

	/** Clicks {@code target} with the held item; true when the use went through. */
	public static boolean place(LocalPlayer player, BlockPlacer.Target target) {
		return BlockPlacer.place(mc, player, target);
	}

	/** {@link #placeSome}: no block to build with. */
	public static final int NO_BLOCKS = -1;

	/**
	 * Builds part of a structure: places up to {@code perTick} blocks matching {@code filler} at the first positions
	 * of {@code positions} (in order) that are still empty, can take a block and have something to click against.
	 * Aims at the first one and places after the movement packet. Returns how many positions are still empty
	 * (0 = done), or {@link #NO_BLOCKS}.
	 */
	public static int placeSome(EventMotion event, LocalPlayer player, List<BlockPos> positions, Predicate<ItemStack> filler,
			int perTick, boolean rotate) {
		ClientLevel level = mc.level;
		int missing = 0;
		List<BlockPlacer.Target> batch = new java.util.ArrayList<>();
		for (BlockPos pos : positions) {
			if (!level.getBlockState(pos).canBeReplaced()) {
				continue;
			}
			missing++;
			if (batch.size() < perTick && canPlaceAt(level, pos)) {
				BlockPlacer.Target target = placeTarget(player, pos, false);
				if (target != null) {
					batch.add(target);
				}
			}
		}
		if (batch.isEmpty()) {
			return missing;
		}
		if (!hold(player, filler)) {
			return NO_BLOCKS;
		}
		if (rotate) {
			aim(event, batch.getFirst().hit());
		}
		event.attackPost(() -> {
			for (BlockPlacer.Target target : batch) {
				if (!filler.test(player.getMainHandItem()) && !hold(player, filler)) {
					break;
				}
				place(player, target);
			}
		});
		return missing;
	}

	/** Uses the held item in the air (buckets, eyes of ender): vanilla's {@code useItem} with the main hand. */
	public static boolean useItem(LocalPlayer player) {
		InteractionResult result = mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
		if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
			player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
		}
		return result.consumesAction();
	}

	/**
	 * Uses the held item facing {@code yaw}/{@code pitch}. 26.3's use packet carries the player's rotation, which the
	 * server snaps to before the use (buckets ray-trace from it), so the rotation is set around the call and restored
	 * in the same tick, as AutoPotion does.
	 */
	public static boolean useItemFacing(LocalPlayer player, float yaw, float pitch) {
		float oldYaw = player.getYRot();
		float oldPitch = player.getXRot();
		player.setYRot(yaw);
		player.setXRot(pitch);
		try {
			return useItem(player);
		} finally {
			player.setYRot(oldYaw);
			player.setXRot(oldPitch);
		}
	}

	/** Uses the held item facing {@code target} (see {@link #useItemFacing}). */
	public static boolean useItemToward(LocalPlayer player, Vec3 target) {
		Vec3 delta = target.subtract(player.getEyePosition());
		double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
		float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
		float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
		return useItemFacing(player, yaw, Math.max(-90.0F, Math.min(90.0F, pitch)));
	}

	/** Right click on an entity with the main hand, as vanilla's {@code startUseItem} does it. */
	public static boolean interact(LocalPlayer player, Entity entity) {
		ItemStack stack = player.getMainHandItem();
		EntityHitResult hit = new EntityHitResult(entity, closestPoint(player, entity.getBoundingBox()));
		InteractionResult result = mc.gameMode.interact(player, entity, hit, InteractionHand.MAIN_HAND);
		if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
			player.swing(InteractionHand.MAIN_HAND, stack.getInteractAnimation(), false);
		}
		return result.consumesAction();
	}

	/** Point of {@code box} closest to the player's eye. */
	public static Vec3 closestPoint(LocalPlayer player, AABB box) {
		Vec3 eye = player.getEyePosition();
		return new Vec3(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y, box.minY, box.maxY), Math.clamp(eye.z, box.minZ, box.maxZ));
	}

	/** Within {@code range} of the eye and the server's entity interaction range. */
	public static boolean canReach(LocalPlayer player, Entity entity, double range) {
		return player.isWithinEntityInteractionRange(entity, 0.0)
				&& closestPoint(player, entity.getBoundingBox()).distanceToSqr(player.getEyePosition()) <= range * range;
	}

	/** The block face that points at the player's eye. */
	public static Direction faceToward(LocalPlayer player, BlockPos pos) {
		return Direction.getApproximateNearest(player.getEyePosition().subtract(Vec3.atCenterOf(pos)));
	}

	/** Within the server's block interaction range of the eye. */
	public static boolean inReach(LocalPlayer player, BlockPos pos) {
		return player.isWithinBlockInteractionRange(pos, 0.0);
	}

	/** Hotbar slot count, for loops over the hotbar. */
	public static int hotbarSize() {
		return Inventory.getSelectionSize();
	}

	/** A client-only chat line, "Module: text". */
	public static void chat(String module, String text) {
		if (mc.gui != null && mc.level != null) {
			MinecraftUtil.addChatMessage(module + ": " + text);
		}
	}
}
