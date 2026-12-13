package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.misc.GamePlay;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.client.logger.TimedMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import org.apache.commons.lang3.StringUtils;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * GamePlay on Hypixel: AutoL on "KILL!" lines, friend-request accept, Auto Join and AutoGG on "play again"/win lines,
 * and "Hide infos", which drops the scoreboard team updates that write the server id and date.
 * <p>Dropped: upstream also matched "was killed by &lt;you&gt;" lines and counted "players left" from the sidebar, but
 * never used the result.
 */
public class HypixelGamePlay extends Module {
	private static final String[] KILL_TYPES = {"MULTI ", "PENTA ", "QUADRA ", "TRIPLE ", "DOUBLE ", ""};

	public HypixelGamePlay() {
		super(ModuleCategory.MISC, "Hypixel", "Gameplay for Hypixel");
		this.registerSetting(new BooleanSetting("FriendAccept", "Automatically accept friend requests", false));
		this.registerSetting(new BooleanSetting("Hide infos", "Hide scoreboard server informations & date when ingame", false));
	}

	private GamePlay parent() {
		return (GamePlay) this.access();
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		if (mc.player == null) {
			return;
		}
		Component message = GamePlayChat.systemChat(event.packet);
		if (message != null) {
			mc.execute(() -> this.onChat(message));
		} else if (event.packet instanceof ClientboundSetPlayerTeamPacket teams && this.getBooleanValueFromSettingName("Hide infos")
			&& isServerInfoLine(teams)) {
			event.cancelled = true;
		}
	}

	/** A sidebar team update ("team_..." changed, not created) whose text starts with a date like 12/13/26. */
	private static boolean isServerInfoLine(ClientboundSetPlayerTeamPacket teams) {
		if (teams.getTeamAction() != null || teams.getParameters().isEmpty() || !teams.getName().startsWith("team_")) {
			return false;
		}
		ClientboundSetPlayerTeamPacket.Parameters parameters = teams.getParameters().get();
		String[] words = (parameters.playerPrefix().getString() + parameters.playerSuffix().getString()).split(" ");
		return words.length > 1 && StringUtils.countMatches(words[0], "/") == 2;
	}

	private void onChat(Component message) {
		if (mc.player == null || !this.isEnabled()) {
			return;
		}
		GamePlay parent = this.parent();
		String text = message.getString().replaceAll("§.", "");

		if (parent.getBooleanValueFromSettingName("AutoL")) {
			for (String killType : KILL_TYPES) {
				if (text.startsWith(killType + "KILL! ")) {
					String[] words = text.split(" ");
					if (words.length > 3) {
						parent.processAutoLMessage(words[3]);
					}
					break;
				}
			}
		}

		if (this.getBooleanValueFromSettingName("FriendAccept") && text.contains("[ACCEPT] - [DENY] - [IGNORE]")) {
			for (String command : GamePlayChat.runCommands(message)) {
				if (command.contains("/f accept")) {
					GamePlayChat.send(command);
				}
			}
		}

		if (text.contains("Want to play again? Click here! ") || text.contains("coins! (Win)")) {
			if (parent.getBooleanValueFromSettingName("Auto Join")) {
				for (String command : GamePlayChat.runCommands(message)) {
					parent.updateTimedMessage(new TimedMessage(command, (long) parent.getNumberValueBySettingName("Auto Join delay") * 1000L));
				}
			}
			if (parent.getBooleanValueFromSettingName("AutoGG")) {
				parent.initializeAutoL();
			}
		}
	}
}
