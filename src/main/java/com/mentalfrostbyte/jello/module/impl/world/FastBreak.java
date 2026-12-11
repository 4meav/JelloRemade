package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.mixin.misc.MultiPlayerGameModeAccessor;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.level.GameType;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * FastBreak, under its 1.16 name (parity; configs saved as "SpeedMine" load through that legacy name, CR-1):
 * finishes blocks early.
 * <p>Upstream bug fixed: it set the progress to 1.0 above 0.7 and then <b>always</b> to 0, so it reset the progress
 * every tick and slowed or prevented breaking. Here the progress is pushed to 1.0 once it reaches {@code Break at};
 * the next {@code continueDestroyBlock} then sends STOP_DESTROY_BLOCK with its prediction sequence (vanilla path, so
 * the sequence numbers stay right). Vanilla servers accept a break from 70% of the expected time, counted in server
 * ticks; the client can be a tick or two ahead, so exactly 0.7 is refused (the server then finishes the block at full
 * time). Default 0.8, and nothing below 0.7 (it never works on vanilla).
 * <p>Upstream refused to enable outside survival (and NPE'd with no world); now it just does nothing there.
 * <p>Order: {@code EventUpdate} (player tick) runs after {@code Minecraft.continueAttack} in the same client tick.
 */
public class FastBreak extends Module {
	private final NumberSetting<Float> breakAt;
	private final BooleanSetting noDelay;

	public FastBreak() {
		super(ModuleCategory.WORLD, "FastBreak", "Break blocks faster");
		this.addLegacyName("SpeedMine");
		this.registerSetting(this.breakAt = new NumberSetting<>("Break at", "Break progress at which the block is finished (vanilla servers accept from 0.7)", 0.8F, 0.7F, 1.0F, 0.05F));
		this.registerSetting(this.noDelay = new BooleanSetting("No delay", "Removes the 5 tick cooldown between blocks", false));
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		MultiPlayerGameMode gameMode = mc.gameMode;
		if (gameMode == null || mc.player == null || gameMode.getPlayerMode() != GameType.SURVIVAL) {
			return;
		}

		MultiPlayerGameModeAccessor accessor = (MultiPlayerGameModeAccessor) gameMode;
		if (this.noDelay.getCurrentValue() && accessor.sigmaMisc$getDestroyDelay() > 0) {
			accessor.sigmaMisc$setDestroyDelay(0);
		}
		// Not gated on isDestroying(): vanilla leaves it false when the next block sits where the last one was (it keeps
		// the old destroyBlockPos and only "continues"). The progress is above 0 only while a block is being mined.
		if (accessor.sigmaMisc$getDestroyProgress() >= this.breakAt.getCurrentValue()) {
			accessor.sigmaMisc$setDestroyProgress(1.0F);
		}
	}
}
