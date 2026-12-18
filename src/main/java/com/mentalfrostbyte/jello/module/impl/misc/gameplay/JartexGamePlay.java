package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.misc.GamePlay;
import com.mentalfrostbyte.jello.util.client.logger.TimedMessage;
import net.minecraft.network.chat.Component;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;
import java.util.Locale;

/**
 * GamePlay on Jartex: AutoL on kill lines, AutoGG and Auto Join on "Play Again? Click here!".
 * <p>Fixes vs upstream: colour codes are stripped before matching (upstream matched "§r§7 ... §r§a§l" sequences, which
 * only appear when the server sends legacy-coded text); the notification always said 3 seconds.
 */
public class JartexGamePlay extends Module {
	private static final String[] KILL_LINES = {" has been killed by ", " was shot by ", " was killed with dynamite by "};

	public JartexGamePlay() {
		super(ModuleCategory.MISC, "Jartex", "Gameplay for Jartex network");
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		Component message = GamePlayChat.systemChat(event.packet);
		if (message != null && mc.player != null) {
			mc.execute(() -> this.onChat(message));
		}
	}

	private void onChat(Component message) {
		if (mc.player == null || !this.isEnabled()) {
			return;
		}
		GamePlay parent = (GamePlay) this.access();
		String text = message.getString().replaceAll("§.", "");
		String lower = text.toLowerCase(Locale.ROOT);
		String playerName = mc.player.getName().getString().toLowerCase(Locale.ROOT);

		if (parent.getBooleanValueFromSettingName("AutoL")) {
			for (String line : KILL_LINES) {
				if (lower.contains(line + playerName)) {
					parent.processAutoLMessage(text);
					break;
				}
			}
		}

		if (text.contains("Play Again? Click here!")) {
			if (parent.getBooleanValueFromSettingName("AutoGG")) {
				parent.initializeAutoL();
			}
			if (parent.getBooleanValueFromSettingName("Auto Join")) {
				List<String> commands = GamePlayChat.runCommands(message);
				if (!commands.isEmpty()) {
					float delay = parent.getNumberValueBySettingName("Auto Join delay");
					parent.updateTimedMessage(new TimedMessage(commands.get(0), (long) delay * 1000L));
					Client.getInstance().notificationManager.send(new Notification("Auto Join",
						delay > 1 ? JelloText.t("modtext.gameplay.joining.many", "Joining a new game in {0} seconds.", (int) delay)
					: JelloText.t("modtext.gameplay.joining.one", "Joining a new game in {0} second.", (int) delay), Math.max(1000, (int) (delay - 1.0F) * 1000)));
				}
			}
		}
	}
}
