package com.mentalfrostbyte.jello.module.impl.world.farming;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockBreaker;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.impl.world.construct.ConstructInventory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Chops down trees near you and replants them (Jello 6, lane j6-world). A tree is a column of logs standing on dirt
 * with leaves near its top, so log houses are left alone. Its logs are mined lowest first with the best axe in the
 * inventory (lane W's {@link BlockBreaker}); logs out of reach are skipped. With "Walk", the pathing service (Baritone)
 * walks to the next tree. "Replant" puts a sapling on the stump's dirt.
 */
public class TreeBot extends Module {
	private static final int MIN_DURABILITY = 2;
	private static final int MAX_LOGS = 256;
	private static final int IGNORE_TICKS = 1200;
	private static final int TREE_TIMEOUT_TICKS = 600;
	private static final int GOTO_INTERVAL_TICKS = 40;

	private final NumberSetting<Float> searchRadius;
	private final BooleanSetting walk;
	private final BooleanSetting replant;
	private final BooleanSetting rotate;

	private final BlockBreaker breaker = new BlockBreaker();
	private final List<BlockPos> logs = new ArrayList<>();
	private final Map<BlockPos, Integer> ignored = new HashMap<>();
	private @Nullable BlockPos treeBase;
	private int ticks;
	private int treeStartTick;
	private int lastGotoTick = -GOTO_INTERVAL_TICKS;
	private boolean walking;

	public TreeBot() {
		super(ModuleCategory.WORLD, "TreeBot", "Chops down trees near you and replants them");
		this.registerSetting(this.searchRadius = new NumberSetting<>("Search radius", "How far to look for trees", 16.0F, 4.0F, 48.0F, 1.0F));
		this.registerSetting(this.walk = new BooleanSetting("Walk", "Walk to trees out of reach (uses Baritone)", false));
		this.registerSetting(this.replant = new BooleanSetting("Replant", "Plant a sapling where the tree stood", true));
		this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Face each log while chopping it", true));
	}

	@Override
	public void onDisable() {
		this.breaker.abort(mc, mc.player, mc.level);
		this.logs.clear();
		this.ignored.clear();
		this.treeBase = null;
		this.stopWalking();
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null || player.isSpectator()) {
			return;
		}
		this.ticks++;
		this.ignored.values().removeIf(until -> until <= this.ticks);

		if (this.breaker.isActive()) {
			BlockPos pos = this.breaker.pos();
			if (pos == null || !WorldActions.inReach(player, pos)) {
				this.breaker.abort(mc, player, level);
				return;
			}
			if (this.rotate.getCurrentValue()) {
				WorldActions.aim(event, Vec3.atCenterOf(pos));
			}
			event.attackPost(() -> this.breaker.tick(mc, player, level));
			return;
		}

		if (this.treeBase == null) {
			this.treeBase = this.findTree(player, level);
			if (this.treeBase == null) {
				return;
			}
			this.logs.clear();
			this.logs.addAll(this.collectLogs(level, this.treeBase));
			this.treeStartTick = this.ticks;
		}

		BlockPos base = this.treeBase;
		this.logs.removeIf(pos -> !level.getBlockState(pos).is(BlockTags.LOGS));
		if (this.logs.isEmpty()) {
			if (this.tryReplant(event, player, level, base)) {
				return;
			}
			this.finishTree(base);
			return;
		}
		if (this.ticks - this.treeStartTick > TREE_TIMEOUT_TICKS) {
			this.ignored.put(base, this.ticks + IGNORE_TICKS);
			this.finishTree(base);
			return;
		}

		BlockPos next = null;
		for (BlockPos pos : this.logs) {
			if (WorldActions.inReach(player, pos)) {
				next = pos;
				break;
			}
		}
		if (next == null) {
			if (!this.walkTo(level, base)) {
				// Nothing left in reach and no way to get closer: forget this tree for a while.
				this.ignored.put(base, this.ticks + IGNORE_TICKS);
				this.finishTree(base);
			}
			return;
		}
		this.stopWalking();

		BlockState state = level.getBlockState(next);
		int tool = ConstructInventory.toolFor(player, state, MIN_DURABILITY);
		WorldActions.holdSlot(player, tool);
		if (this.rotate.getCurrentValue()) {
			WorldActions.aim(event, Vec3.atCenterOf(next));
		}
		BlockPos target = next;
		event.attackPost(() -> this.breaker.start(mc, player, level, target, WorldActions.faceToward(player, target)));
	}

	/** Puts a sapling on the stump's dirt; true while it is doing so. */
	private boolean tryReplant(EventMotion event, LocalPlayer player, ClientLevel level, BlockPos base) {
		if (!this.replant.getCurrentValue() || !level.getBlockState(base).canBeReplaced()
				|| !level.getBlockState(base.below()).is(BlockTags.DIRT)
				|| !WorldActions.has(player, stack -> stack.is(ItemTags.SAPLINGS))) {
			return false;
		}
		if (!WorldActions.inReach(player, base)) {
			return this.walkTo(level, base);
		}
		if (!WorldActions.hold(player, stack -> stack.is(ItemTags.SAPLINGS))) {
			return false;
		}
		BlockPlacer.Target target = new BlockPlacer.Target(base, base.below(), Direction.UP, BlockPlacer.faceCentre(base.below(), Direction.UP));
		if (this.rotate.getCurrentValue()) {
			WorldActions.aim(event, target.hit());
		}
		event.attackPost(() -> WorldActions.place(player, target));
		this.finishTree(base);
		return true;
	}

	private void finishTree(BlockPos base) {
		this.treeBase = null;
		this.logs.clear();
		this.ignored.putIfAbsent(base, this.ticks + 40);
	}

	/** Starts (or keeps) walking next to {@code pos}; false when walking is off or the pathing service is missing. */
	private boolean walkTo(ClientLevel level, BlockPos pos) {
		if (!this.walk.getCurrentValue() || !PathingService.get().isAvailable()) {
			return false;
		}
		PathStatus.State state = PathingService.get().status().state();
		boolean pathing = state == PathStatus.State.PLANNING || state == PathStatus.State.PATHING;
		if (!pathing && this.ticks - this.lastGotoTick >= GOTO_INTERVAL_TICKS) {
			this.lastGotoTick = this.ticks;
			PathingService.get().goTo(pos, level.dimension(), new GotoOptions(GotoOptions.Precision.NEAR, 2, true, false, "TreeBot"));
			this.walking = true;
		}
		return true;
	}

	private void stopWalking() {
		if (this.walking) {
			this.walking = false;
			PathingService.get().stop();
		}
	}

	/** The base log of the nearest tree within the search radius, or null. */
	private @Nullable BlockPos findTree(LocalPlayer player, ClientLevel level) {
		int radius = Math.round(this.searchRadius.getCurrentValue());
		if (!this.walk.getCurrentValue()) {
			radius = Math.min(radius, (int) Math.ceil(player.blockInteractionRange()) + 1);
		}
		BlockPos feet = player.blockPosition();
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos mutable : BlockPos.betweenClosed(feet.offset(-radius, -4, -radius), feet.offset(radius, 8, radius))) {
			BlockState state = level.getBlockState(mutable);
			if (!state.is(BlockTags.LOGS) || !level.getBlockState(mutable.below()).is(BlockTags.DIRT)) {
				continue;
			}
			double distance = mutable.distSqr(feet);
			if (distance >= bestDistance || this.ignored.containsKey(mutable) || !this.hasCanopy(level, mutable)) {
				continue;
			}
			best = mutable.immutable();
			bestDistance = distance;
		}
		return best;
	}

	/** True when leaves sit within two blocks of the top of the log column at {@code base}. */
	private boolean hasCanopy(ClientLevel level, BlockPos base) {
		BlockPos top = base;
		for (int i = 0; i < 32 && level.getBlockState(top.above()).is(BlockTags.LOGS); i++) {
			top = top.above();
		}
		for (BlockPos pos : BlockPos.betweenClosed(top.offset(-2, -1, -2), top.offset(2, 2, 2))) {
			if (level.getBlockState(pos).is(BlockTags.LEAVES)) {
				return true;
			}
		}
		return false;
	}

	/** The tree's logs (connected through faces, edges and corners), lowest first. */
	private List<BlockPos> collectLogs(ClientLevel level, BlockPos base) {
		List<BlockPos> found = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>();
		ArrayDeque<BlockPos> open = new ArrayDeque<>();
		seen.add(base);
		open.add(base);
		while (!open.isEmpty() && found.size() < MAX_LOGS) {
			BlockPos current = open.poll();
			found.add(current);
			for (BlockPos next : BlockPos.betweenClosed(current.offset(-1, 0, -1), current.offset(1, 1, 1))) {
				if (next.getY() >= base.getY() && !seen.contains(next) && level.getBlockState(next).is(BlockTags.LOGS)) {
					BlockPos immutable = next.immutable();
					seen.add(immutable);
					open.add(immutable);
				}
			}
		}
		found.sort((a, b) -> Integer.compare(a.getY(), b.getY()));
		return found;
	}
}
