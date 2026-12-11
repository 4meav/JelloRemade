package com.mentalfrostbyte.jello.util.game.player.combat;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Player lists, block/unblock and team checks (12 dependents upstream). C4 facade.
 * <p>26.3 notes for lane D: {@code CPlayerTryUseItemPacket} → {@code mc.gameMode.useItem(player, hand)} (it adds the
 * sequence id and rotation); {@code CPlayerDiggingPacket(RELEASE_USE_ITEM)} → {@code mc.gameMode.releaseUsingItem(player)};
 * {@code ScorePlayerTeam} → {@code PlayerTeam}, {@code TextFormatting.getColor()} → {@code ChatFormatting.getColor()}.
 * Blocking only does something with a shield or an item with the {@code blocks_attacks} component.
 */
public class CombatUtil implements MinecraftUtil {

	public static List<Player> getAllPlayersInWorld() {
		return getPlayers();
	}

	/** Every player in the client level, including the local player. */
	public static List<Player> getPlayers() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Starts using the item in both hands (autoblock). */
	public static void block() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Stops using the current item (autoblock release). */
	public static void unblock() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** True when the local player and {@code player} share a team colour. */
	public static boolean arePlayersOnSameTeam(Player player) {
		return getPlayerTeamColorCode(mc.player) == getPlayerTeamColorCode(player);
	}

	/** RGB of the player's team colour, or {@code 0xFFFFFF} when none. */
	public static int getPlayerTeamColorCode(Player player) {
		throw new UnsupportedOperationException("TODO(D)");
	}
}
