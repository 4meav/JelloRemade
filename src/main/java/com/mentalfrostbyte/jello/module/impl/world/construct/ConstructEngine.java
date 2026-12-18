package com.mentalfrostbyte.jello.module.impl.world.construct;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventSafeWalk;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.util.game.player.constructor.Rotation;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * The step logic HighwayBuilder and Tunneler share: each tick it looks at the slices around the player, picks the
 * next job in safety order and does it, and decides whether the player may walk on.
 * <p>Order of work:
 * <ol>
 *   <li>Fluids: any fluid in the clear area, and any fluid above or beside an already-clear block, gets a filler
 *   block (it is mined again later). Before a block is mined, a fluid above or beside it is sealed first, so mining
 *   never opens a path for lava or water.</li>
 *   <li>Then slice by slice, nearest first: the clear area top-down (so gravel falls into blocks still to be mined),
 *   the floor (holes filled; with {@link BuildSpec.FloorMode#REPLACE} other blocks mined and replaced), the rails,
 *   and torches.</li>
 * </ol>
 * One block is mined at a time ({@link BlockBreaker}); placements go through {@link BlockPlacer}. Rotations are aimed
 * in the Motion pre handler (event yaw/pitch and {@link RotationService}) and the action runs in Motion post, after
 * the movement packet that carries them.
 * <p>Walking: the player only walks while the first incomplete slice is far enough ahead that its box cannot reach
 * it, so it never steps onto a hole or into lava; with the Safe walk option the vanilla edge back-off is forced too.
 * Never a block under the player's feet is mined.
 */
public final class ConstructEngine {
	/** What the engine needs from its module. */
	public interface Host {
		/** Disable the module, telling the user why. */
		void stop(String reason);

		void notify(String text);
	}

	private static final Minecraft mc = Minecraft.getInstance();
	private static final Direction[] SEAL_SIDES = {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
	/** Ticks with nothing to do (and no walking) before giving up. */
	private static final int STUCK_TICKS = 200;
	/** Ticks without a needed item or tool before stopping. */
	private static final int MISSING_TICKS = 30;

	private final Host host;
	private final BlockBreaker breaker = new BlockBreaker();
	private final ConstructStats stats = new ConstructStats();
	private final Set<BlockPos> plannedPlacements = new HashSet<>();
	private final java.util.List<Runnable> actions = new java.util.ArrayList<>();

	private @Nullable BuildFrame frame;
	private BuildSpec spec;
	private int[] band = {0, 0};

	private @Nullable Rotation aim;
	private boolean busy;
	private boolean walking;
	private double walkLimit;
	private int ticks;
	private int idleTicks;
	private int settleUntil;
	private int lastPlaceTick = -1000;
	private int lastBreakTick = -1000;
	private int lastSwapTick = -1000;
	private int lastTorchTick = -1000;
	private int placeBudget;
	private @Nullable String blocker;
	private @Nullable String missing;
	private int missingTicks;
	private int baritoneGoalA = Integer.MIN_VALUE;
	private boolean warnedBaritone;
	private boolean warnedTorches;

	public ConstructEngine(Host host) {
		this.host = host;
	}

	public @Nullable BuildFrame frame() {
		return this.frame;
	}

	public ConstructStats stats() {
		return this.stats;
	}

	/** Why the last tick could not do something, for messages and the dev harness; null when nothing was blocked. */
	public @Nullable String blocker() {
		return this.blocker;
	}

	/** Locks the direction from the player's yaw and the start block at the player's feet. */
	public void start(LocalPlayer player, BuildSpec spec) {
		this.start(player, spec, BuildDirection.fromYaw(player.getYRot()));
	}

	public void start(LocalPlayer player, BuildSpec spec, BuildDirection direction) {
		BlockPos feet = BlockPos.containing(player.getX(), player.getY() + 0.2, player.getZ());
		this.frame = new BuildFrame(feet, direction);
		this.spec = spec;
		this.stats.reset();
		this.breaker.abort(mc, null, null);
		this.ticks = 0;
		this.idleTicks = 0;
		this.settleUntil = 0;
		this.lastPlaceTick = -1000;
		this.lastBreakTick = -1000;
		this.lastSwapTick = -1000;
		this.lastTorchTick = -1000;
		this.missing = null;
		this.missingTicks = 0;
		this.baritoneGoalA = Integer.MIN_VALUE;
		this.warnedBaritone = false;
		this.warnedTorches = false;
		this.walking = false;
	}

	public void stop() {
		this.breaker.abort(mc, mc.player, mc.level);
		if (this.spec != null && this.spec.walk() == BuildSpec.WalkMode.BARITONE && this.baritoneGoalA != Integer.MIN_VALUE) {
			PathingService.get().stop();
		}
		this.frame = null;
		this.walking = false;
		this.actions.clear();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Events (forwarded by the module)

	/** Motion pre: plans this tick's work and aims at it. Motion post: does it. */
	public void onMotion(EventMotion event, BuildSpec spec) {
		if (!event.isPre()) {
			this.execute();
			return;
		}
		this.spec = spec;
		this.actions.clear();
		this.plannedPlacements.clear();
		this.aim = null;
		this.walking = false;
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (player == null || level == null || mc.gameMode == null || this.frame == null) {
			return;
		}
		this.ticks++;
		this.plan(player, level);
		if (this.aim != null && spec.rotate()) {
			event.setYaw(this.aim.yaw);
			event.setPitch(this.aim.pitch);
			RotationService.setRotation(this.aim.yaw, this.aim.pitch);
		}
	}

	/** Own walking: drives the move input along the build, toward its centre line, or holds the player still. */
	public void onMoveInput(EventMoveInput event) {
		LocalPlayer player = mc.player;
		if (this.frame == null || this.spec == null || player == null || this.spec.walk() != BuildSpec.WalkMode.OWN) {
			return;
		}
		event.jumping = false;
		if (!this.walking) {
			event.forward = 0.0F;
			event.strafe = 0.0F;
			return;
		}
		BuildFrame f = this.frame;
		double units = f.unitsPerBlock();
		double remaining = (this.walkLimit - f.along(player.position())) / units;
		double offCentre = ((this.band[0] + this.band[1]) / 2.0 - f.lateral(player.position())) / units;
		double forward = MthCompat.clamp(remaining / 0.6, 0.0, 1.0);
		double side = MthCompat.clamp(offCentre * 2.5, -0.6, 0.6);
		double length = f.direction().stepLength();
		double ax = f.direction().dx / length;
		double az = f.direction().dz / length;
		double vx = ax * forward - az * side;
		double vz = az * forward + ax * side;
		double yaw = Math.toRadians(player.getYRot());
		double sin = Math.sin(yaw);
		double cos = Math.cos(yaw);
		event.forward = (float) (-vx * sin + vz * cos);
		event.strafe = (float) (vx * cos + vz * sin);
	}

	public void onSafeWalk(EventSafeWalk event) {
		if (this.frame != null && this.spec != null && this.spec.safeWalk() && event.isOnEdge() && mc.player != null && mc.player.onGround()) {
			event.setSafe(true);
		}
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Planning

	private void plan(LocalPlayer player, ClientLevel level) {
		BuildFrame f = this.frame;
		BuildSpec s = this.spec;
		this.band = s.band(f.diagonal());
		this.blocker = null;
		this.busy = false;
		this.placeBudget = Math.max(1, s.placesPerTick());

		float health = player.getHealth() + player.getAbsorptionAmount();
		if (s.minHealth() > 0.0F && health < s.minHealth()) {
			this.host.stop(JelloText.t("modtext.construct.health", "Health {0} is below {1}", String.format(Locale.ROOT, "%.1f", health), String.format(Locale.ROOT, "%.1f", s.minHealth())));
			return;
		}
		if (player.getY() < f.origin().getY() - 0.75 && player.onGround()) {
			this.host.stop(JelloText.t("modtext.construct.leftLevel", "Left the build level"));
			return;
		}

		double along = f.along(player.position());
		this.stats.reached(Math.max(0.0, f.distance(player.position())));
		int lengthA = s.length() > 0 ? s.length() * f.aPerStep() : Integer.MAX_VALUE;
		int back = f.diagonal() ? 2 : 1;
		int ahead = f.diagonal() ? 10 : 6;
		int playerA = (int) Math.floor(along + 0.5);
		int aStart = Math.max(0, playerA - back);
		int aEnd = (int) Math.min((long) lengthA, (long) Math.ceil(along) + ahead);

		int frontier = this.frontier(level, player, Math.max(0, playerA), aEnd);
		if (s.length() > 0 && frontier > lengthA) {
			this.host.stop(JelloText.t("modtext.construct.done", "Done"));
			return;
		}

		boolean containerOpen = player.containerMenu != player.inventoryMenu;
		if (player.isUsingItem() || containerOpen) {
			// Eating (AutoEat) or a chest open: neither swap slots nor click blocks now.
			this.breaker.abort(mc, player, level);
			this.idleTicks = 0;
			return;
		}

		if (!this.continueBreaking(player, level)) {
			for (int a = aStart; a <= aEnd && !this.done(); a++) {
				this.planFluids(player, level, a);
			}
			for (int a = aStart; a <= aEnd && !this.done(); a++) {
				this.planSlice(player, level, a, frontier);
			}
		}

		this.decideWalking(player, level, along, frontier, aEnd);
		this.trackIdle();
	}

	/** True once a mine action or the whole placement budget is planned (or something holds this tick). */
	private boolean done() {
		return this.busy;
	}

	private boolean continueBreaking(LocalPlayer player, ClientLevel level) {
		BlockPos pos = this.breaker.pos();
		if (pos == null) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		boolean keep = !state.isAir() && this.inReach(player, pos) && this.fluidSide(level, pos) == null
				&& ConstructInventory.usable(player.getMainHandItem(), this.spec.minDurability())
				&& !(state.requiresCorrectToolForDrops() && !player.getMainHandItem().isCorrectToolForDrops(state));
		if (!keep) {
			this.breaker.abort(mc, player, level);
			return false;
		}
		this.aimAt(player, Vec3.atCenterOf(pos));
		this.actions.add(() -> {
			if (this.breaker.tick(mc, player, level)) {
				this.onBroken(level, pos);
			}
		});
		this.busy = true;
		return true;
	}

	private void planFluids(LocalPlayer player, ClientLevel level, int a) {
		BuildFrame f = this.frame;
		for (int b = this.band[0] - 1; b <= this.band[1] + 1 && !this.done(); b++) {
			if (!f.valid(a, b)) {
				continue;
			}
			for (int y = 0; y < this.spec.height() && !this.done(); y++) {
				if (!this.isClearRole(b, y)) {
					continue;
				}
				BlockPos pos = f.pos(a, b, y);
				BlockState state = level.getBlockState(pos);
				if (!state.getFluidState().isEmpty()) {
					this.tryPlace(player, level, pos, false);
				} else if (isClear(state)) {
					for (Direction side : SEAL_SIDES) {
						BlockPos neighbour = pos.relative(side);
						if (!level.getFluidState(neighbour).isEmpty() && this.tryPlace(player, level, neighbour, false)) {
							break;
						}
					}
				}
			}
		}
	}

	private void planSlice(LocalPlayer player, ClientLevel level, int a, int frontier) {
		BuildFrame f = this.frame;
		BuildSpec s = this.spec;
		int lo = this.band[0];
		int hi = this.band[1];

		if (s.mineAhead()) {
			for (int b = lo - 1; b <= hi + 1 && !this.done(); b++) {
				if (!f.valid(a, b)) {
					continue;
				}
				for (int y = s.height() - 1; y >= 0 && !this.done(); y--) {
					if (!this.isClearRole(b, y)) {
						continue;
					}
					BlockPos pos = f.pos(a, b, y);
					BlockState state = level.getBlockState(pos);
					if (!isClear(state) && state.getFluidState().isEmpty()) {
						this.tryMine(player, level, pos);
					}
				}
			}
		}

		if (s.floor() != BuildSpec.FloorMode.NONE) {
			int railLo = s.rails() ? lo - 1 : lo;
			int railHi = s.rails() ? hi + 1 : hi;
			for (int b = railLo; b <= railHi && !this.done(); b++) {
				if (f.valid(a, b)) {
					this.planSolid(player, level, f.pos(a, b, -1), s.floor() == BuildSpec.FloorMode.REPLACE);
				}
			}
		}

		if (s.rails()) {
			for (int b : new int[]{lo - 1, hi + 1}) {
				if (!this.done() && f.valid(a, b)) {
					this.planSolid(player, level, f.pos(a, b, 0), s.floor() == BuildSpec.FloorMode.REPLACE);
				}
			}
		}

		if (!this.done() && s.torches() != BuildSpec.TorchMode.OFF && a < frontier + 1) {
			this.planTorch(player, level, a);
		}
	}

	/** A floor or rail block: holes and fluids get the material; with {@code replace} other blocks are mined first. */
	private void planSolid(LocalPlayer player, ClientLevel level, BlockPos pos, boolean replace) {
		BlockState state = level.getBlockState(pos);
		if (this.solidOk(level, pos, state)) {
			return;
		}
		// Floor material (the Tunneler's falls back to its filler blocks).
		if (state.canBeReplaced()) {
			this.tryPlace(player, level, pos, true);
		} else if (replace && !this.supportsPlayer(player, pos)) {
			if (ConstructInventory.find(player, this.floorFilter()) < 0) {
				this.markMissing(JelloText.t("modtext.construct.noFloor", "Out of floor blocks"));
				return;
			}
			this.tryMine(player, level, pos);
		}
	}

	private void planTorch(LocalPlayer player, ClientLevel level, int a) {
		BuildFrame f = this.frame;
		BuildSpec s = this.spec;
		if (this.ticks - this.lastTorchTick < 10 || !this.sliceClear(level, a)) {
			return;
		}
		boolean wanted;
		if (s.torches() == BuildSpec.TorchMode.SPACING) {
			wanted = this.spacedTorchMissing(level, player, a);
		} else {
			BlockPos probe = this.centreColumn(a, 0);
			wanted = level.getBrightness(LightLayer.BLOCK, probe) < s.torchLight() && !this.torchWithin(level, a, 2 * f.aPerStep());
		}
		if (!wanted) {
			return;
		}
		int slot = ConstructInventory.find(player, ConstructInventory::isTorch);
		if (slot < 0) {
			if (!this.warnedTorches) {
				this.warnedTorches = true;
				this.host.notify(JelloText.t("modtext.construct.noTorches", "Out of torches"));
			}
			return;
		}
		int y = Math.min(1, s.height() - 1);
		for (int b = this.band[0]; b <= this.band[1]; b++) {
			if (!f.valid(a, b)) {
				continue;
			}
			BlockPos pos = f.pos(a, b, y);
			if (!level.getBlockState(pos).isAir()) {
				continue;
			}
			BlockPlacer.Target target = BlockPlacer.findTorch(level, player.getEyePosition(), pos, s.range(), this::insideBuild);
			if (target != null) {
				if (this.needsSwap(player, slot)) {
					return;
				}
				this.aimAt(player, target.hit());
				int hotbar = slot;
				this.actions.add(() -> {
					ConstructInventory.select(player, hotbar);
					if (BlockPlacer.place(mc, player, target)) {
						this.stats.placed();
						this.lastTorchTick = this.ticks;
					}
				});
				this.busy = true;
				return;
			}
		}
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Actions

	private boolean tryMine(LocalPlayer player, ClientLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		boolean creative = player.getAbilities().instabuild;
		if (!creative && state.getDestroySpeed(level, pos) < 0.0F) {
			this.blocker = JelloText.t("modtext.construct.unbreakable", "Unbreakable {0} at {1}", name(state), format(pos));
			return false;
		}
		if (!this.inReach(player, pos) || this.supportsPlayer(player, pos)) {
			return false;
		}
		BlockPos fluid = this.fluidSide(level, pos);
		if (fluid != null) {
			// Seal first, so the opening is not flooded.
			if (!this.tryPlace(player, level, fluid, false)) {
				this.blocker = JelloText.t("modtext.construct.fluid", "Fluid next to {0}", format(pos));
			}
			return this.busy;
		}
		if (this.ticks - this.lastBreakTick <= this.spec.breakDelay()) {
			this.aimAt(player, Vec3.atCenterOf(pos));
			this.busy = true;
			return true;
		}
		int tool = creative ? ConstructInventory.KEEP_SELECTED : ConstructInventory.toolFor(player, state, this.spec.minDurability());
		if (tool == ConstructInventory.NO_USABLE_TOOL) {
			this.markMissing(JelloText.t("modtext.construct.noTool", "No usable tool for {0} (durability limit {1})", name(state), this.spec.minDurability()));
			return false;
		}
		if (tool >= 0 && this.needsSwap(player, tool)) {
			return true;
		}
		Direction face = Direction.getApproximateNearest(player.getEyePosition().subtract(Vec3.atCenterOf(pos)));
		this.aimAt(player, Vec3.atCenterOf(pos));
		this.actions.add(() -> {
			if (tool >= 0) {
				ConstructInventory.select(player, tool);
			}
			if (this.breaker.start(mc, player, level, pos, face)) {
				this.onBroken(level, pos);
			}
		});
		this.busy = true;
		return true;
	}

	/** Places floor material ({@code floor}) or a filler block (floor material only when no filler is left). */
	private boolean tryPlace(LocalPlayer player, ClientLevel level, BlockPos pos, boolean floor) {
		if (this.plannedPlacements.contains(pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		if (!state.canBeReplaced()) {
			return false;
		}
		int slot = floor ? -1 : ConstructInventory.find(player, stack -> ConstructInventory.isBlockOf(stack, this.spec.fillerBlocks()));
		if (slot < 0) {
			slot = ConstructInventory.find(player, this.floorFilter());
		}
		if (slot < 0) {
			this.markMissing(floor ? JelloText.t("modtext.construct.noFloor", "Out of floor blocks") : JelloText.t("modtext.construct.noFiller", "Out of filler blocks"));
			return false;
		}
		Block block = ((BlockItem) player.getInventory().getItem(slot).getItem()).getBlock();
		if (!level.isUnobstructed(block.defaultBlockState(), pos, CollisionContext.empty())) {
			this.blocker = JelloText.t("modtext.construct.inTheWay", "Something is in the way at {0}", format(pos));
			return false;
		}
		boolean fluid = !state.getFluidState().isEmpty();
		BlockPlacer.Target target = BlockPlacer.find(level, player.getEyePosition(), pos, this.spec.range(), this.spec.airPlace() || fluid);
		if (target == null) {
			return false;
		}
		if (this.ticks - this.lastPlaceTick <= this.spec.placeDelay() && this.spec.placeDelay() > 0) {
			this.busy = true;
			return true;
		}
		if (this.needsSwap(player, slot)) {
			return true;
		}
		if (this.aim == null) {
			this.aimAt(player, target.hit());
		}
		this.plannedPlacements.add(pos.immutable());
		int hotbar = slot;
		this.actions.add(() -> {
			ConstructInventory.select(player, hotbar);
			if (BlockPlacer.place(mc, player, target)) {
				this.stats.placed();
				this.lastPlaceTick = this.ticks;
			}
		});
		if (--this.placeBudget <= 0 || this.spec.rotate()) {
			// With rotations, one aimed placement per tick.
			this.busy = true;
		}
		return true;
	}

	/**
	 * When {@code slot} is in the main inventory, plans the SWAP into the hotbar instead (and returns true: the
	 * action is taken). Swaps wait for the previous one to settle and never happen with a container open.
	 */
	private boolean needsSwap(LocalPlayer player, int slot) {
		if (slot < ConstructInventory.HOTBAR_SIZE) {
			return false;
		}
		this.busy = true;
		if (!ConstructInventory.canClick(player) || this.ticks - this.lastSwapTick < 3) {
			return true;
		}
		int target = ConstructInventory.swapTarget(player, this.ourItems(), -1);
		this.actions.add(() -> ConstructInventory.swapIntoHotbar(player, slot, target));
		this.lastSwapTick = this.ticks;
		return true;
	}

	private void execute() {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gameMode == null) {
			this.actions.clear();
			return;
		}
		for (Runnable action : this.actions) {
			action.run();
		}
		this.actions.clear();
	}

	private void onBroken(ClientLevel level, BlockPos pos) {
		this.stats.broken();
		this.lastBreakTick = this.ticks;
		// Gravel or sand above falls into the gap: hold the walk until it has landed.
		for (int up = 1; up <= 3; up++) {
			if (level.getBlockState(pos.above(up)).getBlock() instanceof FallingBlock) {
				this.settleUntil = this.ticks + 12;
				break;
			}
		}
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Walking

	private void decideWalking(LocalPlayer player, ClientLevel level, double along, int frontier, int aEnd) {
		BuildSpec s = this.spec;
		BuildFrame f = this.frame;
		if (s.walk() == BuildSpec.WalkMode.OFF) {
			return;
		}
		double margin = f.diagonal() ? 2.2 : 1.25;
		this.walkLimit = frontier - margin;
		boolean falling = this.ticks < this.settleUntil || !level.getEntitiesOfClass(FallingBlockEntity.class,
				new AABB(player.blockPosition()).inflate(8.0, 6.0, 8.0)).isEmpty();
		boolean canWalk = !falling && player.onGround() && along < this.walkLimit - 0.05;

		if (s.walk() == BuildSpec.WalkMode.BARITONE) {
			PathingService pathing = PathingService.get();
			if (!pathing.isAvailable()) {
				if (!this.warnedBaritone) {
					this.warnedBaritone = true;
					this.host.notify(JelloText.t("modtext.construct.noBaritone", "Baritone unavailable, walking on my own"));
				}
				this.spec = withWalk(s, BuildSpec.WalkMode.OWN);
				this.walking = canWalk;
				return;
			}
			int goalA = (int) Math.floor(this.walkLimit);
			if (canWalk && goalA >= this.baritoneGoalA + f.aPerStep()) {
				int b = this.nearestValidB(goalA);
				BlockPos goal = f.pos(goalA, b, 0);
				pathing.goTo(goal, level.dimension(), new GotoOptions(GotoOptions.Precision.EXACT, 0, true, false, "Build"));
				this.baritoneGoalA = goalA;
			}
			this.walking = canWalk;
			return;
		}
		this.walking = canWalk;
	}

	private static BuildSpec withWalk(BuildSpec s, BuildSpec.WalkMode walk) {
		return new BuildSpec(s.width(), s.height(), s.floor(), s.rails(), s.clearAboveRails(), s.mineAhead(), s.floorBlocks(),
				s.fillerBlocks(), s.torches(), s.torchSpacing(), s.torchLight(), s.airPlace(), s.rotate(), s.range(),
				s.placesPerTick(), s.placeDelay(), s.breakDelay(), s.minHealth(), s.minDurability(), walk, s.safeWalk(), s.length());
	}

	private void trackIdle() {
		boolean working = this.busy || this.walking || this.breaker.isActive();
		if (this.missing != null) {
			if (++this.missingTicks >= MISSING_TICKS && !working) {
				this.host.stop(this.missing);
				return;
			}
		} else {
			this.missingTicks = 0;
		}
		this.missing = null;
		if (working || this.spec.walk() == BuildSpec.WalkMode.OFF) {
			this.idleTicks = 0;
			return;
		}
		if (++this.idleTicks >= STUCK_TICKS) {
			this.host.stop(this.blocker != null ? JelloText.t("modtext.construct.stuckWhy", "Stuck: {0}", this.blocker) : JelloText.t("modtext.construct.stuck", "Stuck"));
		}
	}

	private void markMissing(String what) {
		if (this.missing == null) {
			this.missing = what;
		}
		if (this.blocker == null) {
			this.blocker = what;
		}
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Slice state

	/** First slice from {@code from} (the player's) that is not finished; {@code to + 1} if all are. */
	private int frontier(ClientLevel level, LocalPlayer player, int from, int to) {
		for (int a = from; a <= to; a++) {
			if (!this.sliceDone(level, player, a)) {
				return a;
			}
		}
		return to + 1;
	}

	private boolean sliceDone(ClientLevel level, LocalPlayer player, int a) {
		BuildFrame f = this.frame;
		BuildSpec s = this.spec;
		int lo = this.band[0];
		int hi = this.band[1];
		for (int b = lo - 1; b <= hi + 1; b++) {
			if (!f.valid(a, b)) {
				continue;
			}
			for (int y = 0; y < s.height(); y++) {
				if (!this.isClearRole(b, y)) {
					continue;
				}
				BlockState state = level.getBlockState(f.pos(a, b, y));
				if (!state.getFluidState().isEmpty() || (s.mineAhead() && !isClear(state))) {
					return false;
				}
			}
			boolean inRails = s.rails() && (b == lo - 1 || b == hi + 1);
			if (s.floor() != BuildSpec.FloorMode.NONE && (inRails || (b >= lo && b <= hi))) {
				BlockPos floor = f.pos(a, b, -1);
				if (!this.solidOk(level, floor, level.getBlockState(floor)) && !this.supportsPlayer(player, floor)) {
					return false;
				}
			}
			if (inRails) {
				BlockPos rail = f.pos(a, b, 0);
				if (!this.solidOk(level, rail, level.getBlockState(rail))) {
					return false;
				}
			}
		}
		return !this.spacedTorchMissing(level, player, a);
	}

	/** A torch slice (Torches every N) without its torch while torches are left. */
	private boolean spacedTorchMissing(ClientLevel level, LocalPlayer player, int a) {
		if (this.spec.torches() != BuildSpec.TorchMode.SPACING) {
			return false;
		}
		int every = Math.max(1, this.spec.torchSpacing()) * this.frame.aPerStep();
		return a > 0 && a % every == 0 && !this.torchWithin(level, a, 0) && ConstructInventory.find(player, ConstructInventory::isTorch) >= 0;
	}

	private boolean sliceClear(ClientLevel level, int a) {
		BuildFrame f = this.frame;
		for (int b = this.band[0]; b <= this.band[1]; b++) {
			if (!f.valid(a, b)) {
				continue;
			}
			for (int y = 0; y < this.spec.height(); y++) {
				if (!isClear(level.getBlockState(f.pos(a, b, y)))) {
					return false;
				}
			}
		}
		return true;
	}

	private boolean torchWithin(ClientLevel level, int a, int radius) {
		BuildFrame f = this.frame;
		for (int i = a - radius; i <= a + radius; i++) {
			for (int b = this.band[0]; b <= this.band[1]; b++) {
				if (!f.valid(i, b)) {
					continue;
				}
				for (int y = 0; y < this.spec.height(); y++) {
					if (level.getBlockState(f.pos(i, b, y)).getBlock() instanceof TorchBlock) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Whether {@code (b, y)} must be empty: the clear area, plus the space above the rails when that is cleared. */
	private boolean isClearRole(int b, int y) {
		if (y < 0 || y >= this.spec.height()) {
			return false;
		}
		if (b >= this.band[0] && b <= this.band[1]) {
			return true;
		}
		boolean railColumn = b == this.band[0] - 1 || b == this.band[1] + 1;
		return railColumn && this.spec.rails() && this.spec.clearAboveRails() && y >= 1;
	}

	/** A position inside the clear area or one of the rails (torches never go on those). */
	private boolean insideBuild(BlockPos pos) {
		BuildFrame f = this.frame;
		int a = f.along(pos);
		int b = f.lateral(pos);
		int y = pos.getY() - f.origin().getY();
		if (!f.valid(a, b)) {
			return false;
		}
		return this.isClearRole(b, y) || (this.spec.rails() && y == 0 && (b == this.band[0] - 1 || b == this.band[1] + 1));
	}

	/** A finished floor or rail block. */
	private boolean solidOk(ClientLevel level, BlockPos pos, BlockState state) {
		if (!state.getFluidState().isEmpty()) {
			return false;
		}
		if (this.spec.floor() == BuildSpec.FloorMode.REPLACE && !this.spec.floorMaterial().isEmpty()) {
			if (this.spec.floorMaterial().contains(state.getBlock())) {
				return true;
			}
			// Unbreakable blocks (bedrock) stay; they are solid enough.
			return state.getDestroySpeed(level, pos) < 0.0F && state.isFaceSturdy(level, pos, Direction.UP);
		}
		return state.isFaceSturdy(level, pos, Direction.UP);
	}

	/** Air, or a torch left by the Tunneler. */
	private static boolean isClear(BlockState state) {
		return state.isAir() || state.getBlock() instanceof TorchBlock;
	}

	private @Nullable BlockPos fluidSide(ClientLevel level, BlockPos pos) {
		for (Direction side : SEAL_SIDES) {
			BlockPos neighbour = pos.relative(side);
			if (!level.getFluidState(neighbour).isEmpty()) {
				return neighbour;
			}
		}
		return null;
	}

	private boolean inReach(LocalPlayer player, BlockPos pos) {
		double range = this.spec.range();
		return new AABB(pos).distanceToSqr(player.getEyePosition()) <= range * range;
	}

	/** The block is (part of) what the player stands on. */
	private boolean supportsPlayer(LocalPlayer player, BlockPos pos) {
		AABB box = player.getBoundingBox();
		if (Math.abs(box.minY - (pos.getY() + 1)) > 0.6) {
			return false;
		}
		return box.maxX + 0.05 > pos.getX() && box.minX - 0.05 < pos.getX() + 1
				&& box.maxZ + 0.05 > pos.getZ() && box.minZ - 0.05 < pos.getZ() + 1;
	}

	private BlockPos centreColumn(int a, int y) {
		return this.frame.pos(a, this.nearestValidB(a), y);
	}

	private int nearestValidB(int a) {
		int centre = (int) Math.floor((this.band[0] + this.band[1]) / 2.0);
		return this.frame.valid(a, centre) ? centre : centre + 1;
	}

	private void aimAt(LocalPlayer player, Vec3 point) {
		Rotation rotation = RotationService.getRotationsToVector(point);
		float yaw = player.getYRot() + Mth.wrapDegrees(rotation.yaw - player.getYRot());
		this.aim = new Rotation(yaw, MthCompat.clamp(rotation.pitch, -90.0F, 90.0F));
	}

	private Predicate<ItemStack> floorFilter() {
		return stack -> ConstructInventory.isBlockOf(stack, this.spec.floorMaterial());
	}

	private Predicate<ItemStack> fillerFilter() {
		return stack -> ConstructInventory.isBlockOf(stack, this.spec.fillerBlocks()) || ConstructInventory.isBlockOf(stack, this.spec.floorMaterial());
	}

	private Predicate<ItemStack> ourItems() {
		return stack -> this.fillerFilter().test(stack) || ConstructInventory.isTorch(stack);
	}

	private static String name(BlockState state) {
		return state.getBlock().getName().getString();
	}

	private static String format(BlockPos pos) {
		return pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}
}
