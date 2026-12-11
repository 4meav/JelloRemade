package com.mentalfrostbyte.jello.module.impl.world.construct;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Mines one block at a time with the dig packets, outside {@code MultiPlayerGameMode}'s own destroy state.
 * <p>Why not {@code gameMode.continueDestroyBlock}: vanilla's {@code Minecraft.continueAttack} calls
 * {@code stopDestroyBlock()} (ABORT, progress reset) on every tick the attack key is not held, before the player tick
 * where modules run, so a non-instant block would restart every tick. This keeps the same timeline as vanilla
 * instead: START, one {@link BlockState#getDestroyProgress} per tick (the START tick included), STOP once the sum
 * reaches 1, and the client-side removal through {@code gameMode.destroyBlock}. Instant blocks (and creative) break
 * on START. The server checks the timing itself (STOP needs 70% of the progress) and resends the block if it
 * disagrees.
 * <p>The packets use sequence 0: the prediction handler ({@code ClientLevel.getBlockStatePredictionHandler}) is not
 * public, and an unpredicted change is simply corrected by the server's block update.
 */
public final class BlockBreaker {
	private @Nullable BlockPos pos;
	private Direction face = Direction.UP;
	private float progress;

	public boolean isActive() {
		return this.pos != null;
	}

	public @Nullable BlockPos pos() {
		return this.pos;
	}

	public float progress() {
		return this.progress;
	}

	/**
	 * Starts mining {@code target}; the right tool must already be selected (and sent). Returns true when the block
	 * broke at once (instant block or creative).
	 */
	public boolean start(Minecraft mc, LocalPlayer player, ClientLevel level, BlockPos target, Direction side) {
		if (this.pos != null && !this.pos.equals(target)) {
			this.abort(mc, player, level);
		}
		BlockState state = level.getBlockState(target);
		player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, target, side));
		float delta = state.getDestroyProgress(player, level, target);
		swing(player);
		if (player.getAbilities().instabuild || delta >= 1.0F) {
			mc.gameMode.destroyBlock(target);
			this.pos = null;
			return true;
		}
		this.pos = target.immutable();
		this.face = side;
		this.progress = delta;
		level.destroyBlockProgress(player.getId(), this.pos, this.stage());
		return false;
	}

	/** One tick of mining. Returns true when the block is gone (broken now, or removed by something else). */
	public boolean tick(Minecraft mc, LocalPlayer player, ClientLevel level) {
		if (this.pos == null) {
			return false;
		}
		BlockPos target = this.pos;
		BlockState state = level.getBlockState(target);
		if (state.isAir()) {
			level.destroyBlockProgress(player.getId(), target, -1);
			this.pos = null;
			return true;
		}
		this.progress += state.getDestroyProgress(player, level, target);
		swing(player);
		if (this.progress >= 1.0F) {
			player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, target, this.face));
			mc.gameMode.destroyBlock(target);
			level.destroyBlockProgress(player.getId(), target, -1);
			this.pos = null;
			return true;
		}
		level.destroyBlockProgress(player.getId(), target, this.stage());
		return false;
	}

	/** Gives up the current block (ABORT), if any. */
	public void abort(Minecraft mc, @Nullable LocalPlayer player, @Nullable ClientLevel level) {
		if (this.pos != null && player != null && level != null) {
			player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, this.pos, this.face));
			level.destroyBlockProgress(player.getId(), this.pos, -1);
		}
		this.pos = null;
		this.progress = 0.0F;
	}

	private int stage() {
		return this.progress > 0.0F ? Math.min(9, (int) (this.progress * 10.0F)) : -1;
	}

	/** The swing vanilla's {@code continueAttack} does while mining; the punch packet makes the server show it. */
	private static void swing(LocalPlayer player) {
		player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
		player.connection.send(ServerboundPunchPacket.INSTANCE);
	}
}
