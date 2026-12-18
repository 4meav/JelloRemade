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
 * GamePlay on Cubecraft: AutoL on kill lines, Auto Join on the "Play Again • Auto Mode • Leave" line, AutoGG on a win.
 * <p>Fixes vs upstream: it scheduled the first sibling's click action whatever it was (and threw when it had none)
 * instead of the "playagain" one; the notification always said 3 seconds; colour codes are stripped before matching,
 * so the lines match whether the server colours them with styles or with section signs.
 */
public class CubecraftGamePlay extends Module {
	private static final String[] KILL_LINES = {
		"was slain by ", "burned to death while fighting ", "was shot by ", "burnt to a crisp while fighting ",
		"couldn't fly while escaping ", "thought they could survive in the void while escaping ",
		"fell to their death while escaping ", "died in the void while escaping "
	};

	public CubecraftGamePlay() {
		super(ModuleCategory.MISC, "Cubecraft", "Gameplay for Cubecraft");
	}

	private GamePlay parent() {
		return (GamePlay) this.access();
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
		GamePlay parent = this.parent();
		String raw = message.getString();
		String text = raw.replaceAll("§.", "");
		String lower = text.toLowerCase(Locale.ROOT);
		String playerName = mc.player.getName().getString();

		if (parent.getBooleanValueFromSettingName("AutoL")) {
			for (String line : KILL_LINES) {
				if (lower.contains(line + playerName.toLowerCase(Locale.ROOT))) {
					parent.processAutoLMessage(text);
					break;
				}
			}
		}

		if (text.contains("Play Again • Auto Mode • Leave") && parent.getBooleanValueFromSettingName("Auto Join")) {
			List<String> commands = GamePlayChat.runCommands(message);
			String command = commands.stream().filter(c -> c.contains("playagain")).findFirst()
				.orElse(commands.isEmpty() ? null : commands.get(0));
			if (command != null) {
				float delay = parent.getNumberValueBySettingName("Auto Join delay");
				parent.updateTimedMessage(new TimedMessage(command, (long) delay * 1000L));
				Client.getInstance().notificationManager.send(new Notification("Auto Join",
					delay > 1 ? JelloText.t("modtext.gameplay.joining.many", "Joining a new game in {0} seconds.", (int) delay)
					: JelloText.t("modtext.gameplay.joining.one", "Joining a new game in {0} second.", (int) delay), Math.max(1000, (int) (delay - 1.0F) * 1000)));
			}
		}

		if (parent.getBooleanValueFromSettingName("AutoGG") && text.equalsIgnoreCase(playerName + " won the game!")) {
			parent.initializeAutoL();
		}
	}
}
