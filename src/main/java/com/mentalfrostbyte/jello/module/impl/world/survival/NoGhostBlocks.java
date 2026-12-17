package com.mentalfrostbyte.jello.module.impl.world.survival;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import org.jspecify.annotations.Nullable;

/**
 * Stops ghost blocks from mining (Jello 6, lane j6-world): a block you break stays until the server says it is gone,
 * instead of vanishing on your side at once. When the server refuses the break (lag, plugins, anti-cheat) the block
 * simply stays, so you never walk into a hole that is not there. Hooked in {@code mixin.world.MultiPlayerGameModeWorldMixin}
 * (the client-side removal in {@code MultiPlayerGameMode.destroyBlock}).
 */
public class NoGhostBlocks extends Module {
	private final BooleanSetting breaking;

	public NoGhostBlocks() {
		super(ModuleCategory.WORLD, "NoGhostBlocks", "Waits for the server before a mined block disappears");
		this.registerSetting(this.breaking = new BooleanSetting("Breaking", "Keep mined blocks until the server removes them", true));
	}

	/** The enabled module, or null; read by the game-mode mixin. */
	public static @Nullable NoGhostBlocks active() {
		NoGhostBlocks module = Client.getInstance().getModule(NoGhostBlocks.class);
		return module != null && module.isEnabled() ? module : null;
	}

	/** True when the client should not remove a block it predicts broken. */
	public boolean waitsForServer() {
		return this.breaking.getCurrentValue();
	}
}
