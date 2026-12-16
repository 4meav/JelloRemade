package com.mentalfrostbyte.jello.module.impl.world.mining;

import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockBreaker;
import com.mentalfrostbyte.jello.module.impl.world.construct.ConstructInventory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Mines the whole vein when you break one block of it (Jello 6, lane j6-world). When a block in the list that you
 * started mining is gone, every connected block of the same kind (faces, or faces and edges with "Diagonal") up to
 * "Max blocks" is queued and mined nearest first with lane W's {@link BlockBreaker}, using the best tool from the
 * inventory. Blocks out of reach are skipped. Holding the attack key while the vein is mined lets vanilla mine what is
 * under the crosshair at the same time, so let go of it.
 */
public class VeinMiner extends Module {
	private static final int MIN_DURABILITY = 2;
	private static final int TIMEOUT_TICKS = 200;

	private final BlockListSetting blocks;
	private final NumberSetting<Float> maxBlocks;
	private final BooleanSetting diagonal;
	private final BooleanSetting rotate;

	private final BlockBreaker breaker = new BlockBreaker();
	private final List<BlockPos> queue = new ArrayList<>();
	private @Nullable BlockPos started;
	private @Nullable Block startedBlock;
	private @Nullable Block veinBlock;
	private boolean ownPacket;
	private int ticksOnBlock;

	public VeinMiner() {
		super(ModuleCategory.WORLD, "VeinMiner", "Mines the whole vein when you break one block of it");
		this.registerSetting(this.blocks = new BlockListSetting("Blocks", "Blocks whose veins are mined",
				Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE, Blocks.COPPER_ORE,
				Blocks.DEEPSLATE_COPPER_ORE, Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.REDSTONE_ORE,
				Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE, Blocks.DIAMOND_ORE,
				Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE, Blocks.NETHER_QUARTZ_ORE,
				Blocks.NETHER_GOLD_ORE, Blocks.ANCIENT_DEBRIS));
		this.registerSetting(this.maxBlocks = new NumberSetting<>("Max blocks", "Most blocks mined per vein", 32.0F, 2.0F, 128.0F, 1.0F));
		this.registerSetting(this.diagonal = new BooleanSetting("Diagonal", "Also follow blocks that touch at an edge or corner", true));
		this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Face each block while mining it", true));
	}

	@Override
	public void onDisable() {
		this.breaker.abort(mc, mc.player, mc.level);
		this.queue.clear();
		this.started = null;
		this.startedBlock = null;
		this.veinBlock = null;
	}

	@EventTarget
	public void onSend(EventSendPacket event) {
		if (this.ownPacket || !(event.getPacket() instanceof ServerboundPlayerActionPacket packet)
				|| packet.getAction() != ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK || mc.level == null) {
			return;
		}
		Block block = mc.level.getBlockState(packet.getPos()).getBlock();
		if (this.blocks.contains(block)) {
			this.started = packet.getPos().immutable();
			this.startedBlock = block;
		}
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null) {
			return;
		}

		// The block the player was mining is gone: queue its vein.
		if (this.started != null && this.startedBlock != null && !level.getBlockState(this.started).is(this.startedBlock)) {
			if (this.queue.isEmpty() && !this.breaker.isActive()) {
				this.veinBlock = this.startedBlock;
				this.queue.addAll(this.findVein(level, this.started, this.startedBlock));
			}
			this.started = null;
			this.startedBlock = null;
		}

		if (this.breaker.isActive()) {
			BlockPos pos = this.breaker.pos();
			if (pos == null || ++this.ticksOnBlock > TIMEOUT_TICKS || !WorldActions.inReach(player, pos)) {
				this.breaker.abort(mc, player, level);
				return;
			}
			if (this.rotate.getCurrentValue()) {
				WorldActions.aim(event, Vec3.atCenterOf(pos));
			}
			event.attackPost(() -> this.breaker.tick(mc, player, level));
			return;
		}

		BlockPos next = this.nextTarget(player, level);
		if (next == null) {
			return;
		}
		BlockState state = level.getBlockState(next);
		int tool = ConstructInventory.toolFor(player, state, MIN_DURABILITY);
		if (tool == ConstructInventory.NO_USABLE_TOOL) {
			this.queue.remove(next);
			return;
		}
		WorldActions.holdSlot(player, tool);
		if (this.rotate.getCurrentValue()) {
			WorldActions.aim(event, Vec3.atCenterOf(next));
		}
		this.queue.remove(next);
		this.ticksOnBlock = 0;
		event.attackPost(() -> {
			this.ownPacket = true;
			try {
				this.breaker.start(mc, player, level, next, WorldActions.faceToward(player, next));
			} finally {
				this.ownPacket = false;
			}
		});
	}

	/** The nearest queued block that is still part of the vein and in reach; drops the rest. */
	private @Nullable BlockPos nextTarget(LocalPlayer player, ClientLevel level) {
		this.queue.removeIf(pos -> this.veinBlock == null || !level.getBlockState(pos).is(this.veinBlock) || !WorldActions.inReach(player, pos));
		Vec3 eye = player.getEyePosition();
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos pos : this.queue) {
			double distance = Vec3.atCenterOf(pos).distanceToSqr(eye);
			if (distance < bestDistance) {
				best = pos;
				bestDistance = distance;
			}
		}
		return best;
	}

	/** Breadth-first search for connected blocks of {@code block}, not counting {@code origin} itself. */
	private List<BlockPos> findVein(ClientLevel level, BlockPos origin, Block block) {
		int max = Math.round(this.maxBlocks.getCurrentValue());
		boolean diagonals = this.diagonal.getCurrentValue();
		List<BlockPos> found = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>();
		ArrayDeque<BlockPos> open = new ArrayDeque<>();
		seen.add(origin);
		open.add(origin);
		while (!open.isEmpty() && found.size() < max) {
			BlockPos current = open.poll();
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						int steps = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
						if (steps == 0 || !diagonals && steps > 1) {
							continue;
						}
						BlockPos next = current.offset(dx, dy, dz);
						if (seen.add(next) && level.getBlockState(next).is(block)) {
							found.add(next);
							open.add(next);
							if (found.size() >= max) {
								return found;
							}
						}
					}
				}
			}
		}
		return found;
	}
}
