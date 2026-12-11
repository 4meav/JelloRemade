package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.player.constructor.Rotation;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Destroys blocks around the player.
 * <p>Breaking goes through {@code MultiPlayerGameMode} ({@code startDestroyBlock} / {@code continueDestroyBlock}),
 * which owns the 26.x block-prediction sequence numbers. Upstream sent raw START/STOP digging packets in creative and
 * called {@code onPlayerDamageBlock} in survival.
 * <p>Upstream bugs fixed:
 * <ul>
 *   <li>The effective radius was {@code Range / 2}; now it is {@code Range}, clamped to the player's block interaction
 *   range (the server rejects anything further).</li>
 *   <li>The "Blocks" list was registered but never used; it is now a block list with a {@code Filter} mode.</li>
 *   <li>In survival, vanilla's {@code continueAttack} aborted the block every tick unless the attack key was held, so
 *   only instant-break blocks ever broke; {@code mixin.misc.MinecraftMixin} skips that abort while
 *   {@link #isHoldingBreak()}.</li>
 *   <li>Creative sent START to every block in range every tick (hundreds of packets); now capped by
 *   {@code Max per tick}.</li>
 * </ul>
 * New: {@code Shape} (Sphere default, Cube, Flatten = nothing below the feet). Targets are taken top-down, then
 * nearest first (avoids gravel/sand falling into the hole). A synthetic {@code EventKeyPress(0, false, pos)} is still
 * fired for the current target so AutoTool can pick the right tool, as upstream.
 */
public class Nuker extends Module {
	private static volatile boolean holdingBreak;

	private final NumberSetting<Float> range;
	private final ModeSetting mode;
	private final BooleanSetting noSwing;
	private final BlockListSetting blocks;
	private final ModeSetting filter;
	private final ModeSetting shape;
	private final NumberSetting<Float> maxPerTick;

	public @Nullable BlockPos targetPos;
	public List<BlockPos> blocksToDestroy = new ArrayList<>();

	public Nuker() {
		super(ModuleCategory.WORLD, "Nuker", "Destroys blocks around you");
		this.registerSetting(this.range = new NumberSetting<>("Range", "Range value for nuker", 6.0F, 2.0F, 10.0F, 1.0F));
		this.registerSetting(this.mode = new ModeSetting("Mode", "Mode", 0, "All", "One hit", "Bed", "Egg"));
		this.registerSetting(this.noSwing = new BooleanSetting("NoSwing", "Removes the swing animation.", false));
		// Upstream "Blocks" was an unused BooleanListSetting; same name so the option keeps its place in configs.
		this.registerSetting(this.blocks = new BlockListSetting("Blocks", "Blocks to destroy"));
		this.registerSetting(new ColorSetting("Color", "The rendered block color", ClientColors.MID_GREY.getColor(), true));
		this.registerSetting(this.filter = new ModeSetting("Filter", "How the Blocks list is used", 0, "None", "Whitelist", "Blacklist"));
		this.registerSetting(this.shape = new ModeSetting("Shape", "Area to destroy", 0, "Sphere", "Cube", "Flatten"));
		this.registerSetting(this.maxPerTick = new NumberSetting<>("Max per tick", "Instant breaks per tick (creative and One hit)", 8.0F, 1.0F, 64.0F, 1.0F));
	}

	/** {@code MinecraftMixin}: true while Nuker is mining a non-instant block in survival. */
	public static boolean isHoldingBreak() {
		return holdingBreak;
	}

	@Override
	public void onDisable() {
		holdingBreak = false;
		if (this.targetPos != null && mc.gameMode != null) {
			mc.gameMode.stopDestroyBlock();
		}
		this.targetPos = null;
		this.blocksToDestroy.clear();
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null) {
			return;
		}

		GameType gameType = mc.gameMode.getPlayerMode();
		if (gameType == GameType.SPECTATOR || gameType == GameType.ADVENTURE) {
			this.reset();
			return;
		}

		this.blocksToDestroy = this.collectTargets(player, level);
		if (this.blocksToDestroy.isEmpty()) {
			this.reset();
			return;
		}

		if (player.getAbilities().instabuild || this.mode.getCurrentValue().equals("One hit")) {
			holdingBreak = false;
			this.breakInstantly(player);
			return;
		}

		if (this.targetPos == null || !this.blocksToDestroy.contains(this.targetPos)) {
			this.targetPos = this.blocksToDestroy.getFirst();
		}

		BlockPos pos = this.targetPos;
		Direction face = faceToward(player, pos);
		Rotation rotation = RotationService.getRotationsToVector(Vec3.atCenterOf(pos));
		event.setYaw(rotation.yaw);
		event.setPitch(rotation.pitch);
		EventBus.call(new EventKeyPress(0, false, pos));

		holdingBreak = true;
		if (mc.gameMode.continueDestroyBlock(pos, face)) {
			this.swing(player);
		}
	}

	/** Creative and "One hit": every target breaks on the first hit, so break several per tick. */
	private void breakInstantly(LocalPlayer player) {
		int budget = Math.max(1, Math.round(this.maxPerTick.getCurrentValue()));
		for (BlockPos pos : this.blocksToDestroy) {
			if (budget-- <= 0) {
				break;
			}
			this.targetPos = pos;
			EventBus.call(new EventKeyPress(0, false, pos));
			mc.gameMode.startDestroyBlock(pos, faceToward(player, pos));
			this.swing(player);
		}
	}

	private void swing(LocalPlayer player) {
		if (!this.noSwing.getCurrentValue()) {
			player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
		}
		// 26.x: the server-side swing comes from the punch packet, so NoSwing still shows the swing to others (as upstream).
		player.connection.send(ServerboundPunchPacket.INSTANCE);
	}

	private void reset() {
		if (holdingBreak && mc.gameMode != null) {
			mc.gameMode.stopDestroyBlock();
		}
		holdingBreak = false;
		this.targetPos = null;
	}

	private List<BlockPos> collectTargets(LocalPlayer player, ClientLevel level) {
		double radius = Math.min(this.range.getCurrentValue(), player.blockInteractionRange());
		boolean creative = player.getAbilities().instabuild;
		String shapeMode = this.shape.getCurrentValue();
		Vec3 eye = player.getEyePosition();
		BlockPos feet = player.blockPosition();
		int r = (int) Math.ceil(radius);

		List<BlockPos> targets = new ArrayList<>();
		for (BlockPos mutable : BlockPos.betweenClosed(feet.offset(-r, -r, -r), feet.offset(r, r + 1, r))) {
			BlockPos pos = mutable.immutable();
			Vec3 center = Vec3.atCenterOf(pos);
			if (shapeMode.equals("Sphere") ? center.distanceTo(eye) > radius : !player.isWithinBlockInteractionRange(pos, 0.0)) {
				continue;
			}
			if (shapeMode.equals("Flatten") && pos.getY() < feet.getY()) {
				continue;
			}
			if (this.canDestroy(player, level, pos, creative)) {
				targets.add(pos);
			}
		}

		targets.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).reversed()
			.thenComparingDouble(pos -> Vec3.atCenterOf(pos).distanceToSqr(eye)));
		return targets;
	}

	private boolean canDestroy(LocalPlayer player, ClientLevel level, BlockPos pos, boolean creative) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || !state.getFluidState().isEmpty() || !level.getWorldBorder().isWithinBounds(pos)) {
			return false;
		}
		if (!creative && state.getDestroySpeed(level, pos) < 0.0F) {
			return false; // bedrock, barriers, end portal frames...
		}
		if (player.blockActionRestricted(level, pos, mc.gameMode.getPlayerMode())) {
			return false;
		}

		switch (this.mode.getCurrentValue()) {
			case "One hit" -> {
				if (!creative && state.getDestroyProgress(player, level, pos) < 1.0F) {
					return false;
				}
			}
			case "Bed" -> {
				if (!(state.getBlock() instanceof BedBlock)) {
					return false;
				}
			}
			case "Egg" -> {
				if (!(state.getBlock() instanceof DragonEggBlock)) {
					return false;
				}
			}
			default -> {
			}
		}

		return switch (this.filter.getCurrentValue()) {
			case "Whitelist" -> this.blocks.contains(state.getBlock());
			case "Blacklist" -> !this.blocks.contains(state.getBlock());
			default -> true;
		};
	}

	private static Direction faceToward(LocalPlayer player, BlockPos pos) {
		Vec3 toEye = player.getEyePosition().subtract(Vec3.atCenterOf(pos));
		return Direction.getApproximateNearest(toEye);
	}

	@EventTarget
	public void onRender(EventRender3D event) {
		BlockPos pos = this.targetPos;
		if (pos == null || mc.level == null || mc.level.getBlockState(pos).isAir()) {
			return;
		}

		VoxelShape shape = mc.level.getBlockState(pos).getShape(mc.level, pos);
		if (shape.isEmpty()) {
			return;
		}
		Camera camera = mc.gameRenderer.mainCamera();
		AABB box = shape.bounds().move(pos).move(camera.position().reverse());
		int color = RenderUtil.applyAlpha(this.parseSettingValueToIntBySettingName("Color"), 0.4F);
		// TODO(B): C3 3D helper; upstream render3DColoredBox(BoundingBox, int) with depth test off.
		RenderUtil.render3DColoredBox(box, color);
	}
}
