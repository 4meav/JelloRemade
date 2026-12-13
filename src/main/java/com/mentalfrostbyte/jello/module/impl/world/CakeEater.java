package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HigherPriority;

/**
 * 1.16 CakeEater: eats the nearest cake in reach every tick (Mineplex Cake Wars).
 * <p>Pre-motion picks the nearest cake (and, outside Mineplex mode, turns the sent rotation to it); post-motion uses it.
 * <p>Port notes:
 * <ul>
 * <li>The use goes through {@code MultiPlayerGameMode.useItemOn}, so the packet carries the prediction sequence 26.x
 * needs, instead of upstream's raw {@code CPlayerTryUseItemOnBlockPacket}.</li>
 * <li>26.x has no serverbound arm-swing packet for interactions (the server derives it), so "No Swing" now only skips
 * the local animation; upstream's extra {@code CAnimateHandPacket} has no counterpart.</li>
 * <li>Upstream paused while MineplexFly was boosting; MineplexFly is not ported yet (lane M2), so there is no pause.</li>
 * <li>The Mineplex "You cannot eat your own cake!" line is matched without colour codes (26.x components).</li>
 * <li>Reach outside Mineplex mode is the player's block interaction range (upstream: the controller's reach).</li>
 * </ul>
 */
public class CakeEater extends Module {
	private static final String OWN_CAKE_MESSAGE = "Game> You cannot eat your own cake!";
	private @Nullable BlockPos target;

	public CakeEater() {
		super(ModuleCategory.WORLD, "CakeEater", "Automatically eats cake");
		this.registerSetting(new BooleanSetting("No Swing", "Removes the swing animation.", true));
		this.registerSetting(new BooleanSetting("Mineplex", "Mineplex mode.", true));
	}

	@Override
	public void onDisable() {
		this.target = null;
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		if (event.packet instanceof ClientboundSystemChatPacket packet && !packet.overlay()
			&& OWN_CAKE_MESSAGE.equals(ChatFormatting.stripFormatting(packet.content().getString()))) {
			event.cancelled = true;
		}
	}

	@EventTarget
	@HigherPriority
	public void onMotion(EventMotion event) {
		if (mc.player == null || mc.level == null || mc.gameMode == null) {
			this.target = null;
			return;
		}
		boolean mineplex = this.getBooleanValueFromSettingName("Mineplex");
		if (event.isPre()) {
			this.target = this.nearestCake(mineplex ? 6.0 : mc.player.blockInteractionRange());
			if (this.target != null && !mineplex) {
				float[] rotations = RotationService.rotationToPos(this.target.getX() + 0.5, this.target.getZ() + 0.5, this.target.getY());
				event.setYaw(rotations[0]);
				event.setPitch(rotations[1]);
			}
		} else if (this.target != null) {
			BlockPos pos = this.target;
			Vec3 hit = new Vec3(pos.getX() + 0.4 + Math.random() * 0.2, pos.getY() + 0.5, pos.getZ() + 0.4 + Math.random() * 0.2);
			mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, pos, false));
			if (!this.getBooleanValueFromSettingName("No Swing")) {
				mc.player.swing(InteractionHand.MAIN_HAND, mc.player.getMainHandItem().getInteractAnimation(), false);
			}
		}
	}

	/** The nearest cake within {@code reach} (centre distance), scanning as upstream: y from reach+2 down to 1-reach. */
	private @Nullable BlockPos nearestCake(double reach) {
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		int range = (int) Math.ceil(reach);
		BlockPos origin = mc.player.blockPosition();
		for (int dy = range + 2; dy >= -range + 1; dy--) {
			for (int dx = -range; dx <= range; dx++) {
				for (int dz = -range; dz <= range; dz++) {
					BlockPos pos = origin.offset(dx, dy, dz);
					if (!(mc.level.getBlockState(pos).getBlock() instanceof CakeBlock)) {
						continue;
					}
					double distance = Math.sqrt(mc.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
					if (distance < reach && distance < bestDistance) {
						best = pos;
						bestDistance = distance;
					}
				}
			}
		}
		return best;
	}
}
