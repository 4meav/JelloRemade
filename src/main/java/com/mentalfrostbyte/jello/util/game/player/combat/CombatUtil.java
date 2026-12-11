package com.mentalfrostbyte.jello.util.game.player.combat;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.TeamColor;

import java.util.ArrayList;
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
		return mc.level == null ? new ArrayList<>() : new ArrayList<>(mc.level.players());
	}

	/** Starts using the item in both hands (autoblock). */
	public static void block() {
		if (mc.gameMode == null || mc.player == null) {
			return;
		}
		mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
		mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND);
	}

	/** Stops using the current item (autoblock release). */
	public static void unblock() {
		if (mc.gameMode != null && mc.player != null) {
			mc.gameMode.releaseUsingItem(mc.player);
		}
	}

	/** True when the local player and {@code player} share a team colour. */
	public static boolean arePlayersOnSameTeam(Player player) {
		return getPlayerTeamColorCode(mc.player) == getPlayerTeamColorCode(player);
	}

	/** RGB of the player's team colour, or {@code 0xFFFFFF} when none. */
	public static int getPlayerTeamColorCode(Player player) {
		PlayerTeam team = player.getTeam();
		return team == null ? 0xFFFFFF : team.getColor().map(TeamColor::rgb).orElse(0xFFFFFF);
	}
}
