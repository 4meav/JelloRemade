package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.AutoLData;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.CubecraftGamePlay;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.FuncraftGameplay;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.GamePlayChat;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.HypixelGamePlay;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.JartexGamePlay;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.MineplexGamePlay;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.MinibloxGamePlay;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.client.logger.TimedMessage;
import com.mentalfrostbyte.jello.util.system.math.counter.TimerUtil;
import net.minecraft.client.gui.screens.ChatScreen;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Server helpers: AutoL after a kill, AutoGG at the end of a game, and Auto Join (runs the server's "play again"
 * command after a delay, cancelled by opening chat). The modes parse each server's chat and call back in here.
 * <p>The modes read system chat on the Netty thread and hand the work to the main thread, so everything here runs
 * on the main thread.
 * <p>Fixes vs upstream: messages are sanitised before sending (see {@link GamePlayChat#send}); the AutoL queue can no
 * longer be read while empty; a kill line with too few words no longer throws.
 * <p>Jello rename: the "Sigmeme" AutoL mode is gone (a saved "Sigmeme" loads as Basic, the default), and with it the
 * Cubecraft rewrite of "Sigma" to full-width letters that only its lines needed.
 */
public class GamePlay extends ModuleWithModuleSettings {
	private final List<String> autoLQueue = new ArrayList<>();
	private final List<String> autoLMessages = new ArrayList<>();
	private final TimerUtil timer = new TimerUtil();
	private @Nullable TimedMessage timedMessage;
	private int seconds;

	public GamePlay() {
		super(ModuleCategory.MISC, "GamePlay", "Manage your gameplay experience just for you.", new HypixelGamePlay(), new CubecraftGamePlay(), new MineplexGamePlay(), new MinibloxGamePlay(), new FuncraftGameplay(), new JartexGamePlay());
		this.registerSetting(new BooleanSetting("AutoL", "Automatically says L when you kill a player", true));
		this.registerSetting(new ModeSetting("AutoL Mode", "AutoL Mode", 0, "Basic", "Miniblox", "Penshen")
			.addObserver(setting -> this.autoLQueue.clear()));
		this.registerSetting(new InputSetting("First character", "The characters your sentences will start with.", ""));
		this.registerSetting(new BooleanSetting("AutoGG", "Automatically say gg at the end of the game", true));
		this.registerSetting(new BooleanSetting("Auto Join", "Automatically joins another game", true));
		this.registerSetting(new NumberSetting<>("Auto Join delay", "Seconds before joining a new game", 4.0F, 1.0F, 10.0F, 1.0F));
	}

	@Override
	public void onEnable() {
		this.timer.reset();
		this.timer.start();
		this.timedMessage = null;
		this.autoLQueue.clear();
		this.autoLMessages.clear();
		super.onEnable();
	}

	@Override
	public void onDisable() {
		this.timer.reset();
		this.timer.stop();
		this.timedMessage = null;
		super.onDisable();
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (mc.player == null) {
			return;
		}

		if (this.timedMessage != null) {
			if (mc.gui.screen() instanceof ChatScreen) {
				this.updateTimedMessage(null);
				Client.getInstance().notificationManager.send(new Notification("Auto Join", JelloText.t("modtext.gameplay.canceled", "Auto join was canceled."), 2500));
			} else if (this.timedMessage.hasExpired()) {
				GamePlayChat.send(this.timedMessage.getMessage());
				this.updateTimedMessage(null);
			} else if ((int) (this.timedMessage.getRemainingTime() / 1000L) + 1 < this.seconds) {
				this.seconds = (int) (this.timedMessage.getRemainingTime() / 1000L) + 1;
				Client.getInstance().notificationManager.send(new Notification("Auto Join",
					this.seconds > 1 ? JelloText.t("modtext.gameplay.joining.many", "Joining a new game in {0} seconds.", this.seconds)
					: JelloText.t("modtext.gameplay.joining.one", "Joining a new game in {0} second.", this.seconds), 2000));
			}
		}

		if (!this.timer.isEnabled()) {
			this.timer.start();
		}

		if (!this.autoLMessages.isEmpty()) {
			if (mc.player.tickCount <= 3) {
				this.autoLMessages.clear();
				return;
			}
			if (this.timer.getElapsedTime() > this.messageDelay()) {
				this.timer.reset();
				GamePlayChat.send(this.autoLMessages.remove(0));
			}
		}
	}

	/** Gap between AutoL/AutoGG lines, per server (upstream values). */
	private long messageDelay() {
		return switch (this.getStringSettingValueByName(this.customModeName)) {
			case "Hypixel", "Jartex" -> 3200L;
			case "Mineplex" -> 300L;
			case "Funcraft" -> 1000L;
			default -> 0L;
		};
	}

	/** Schedules (or with null cancels) a delayed Auto Join command. */
	public void updateTimedMessage(@Nullable TimedMessage timedMessage) {
		this.timedMessage = timedMessage;
		if (timedMessage != null) {
			this.seconds = (int) (timedMessage.getRemainingTime() / 1000L) + 1;
		}
	}

	/** Queues AutoGG's "gg" (upstream name). */
	public void initializeAutoL() {
		this.autoLMessages.add("gg");
	}

	/** Queues an AutoL line for the kill message {@code input}; the victim is its first word (second on Mineplex and Funcraft). */
	public void processAutoLMessage(String input) {
		String[] parts = input.trim().split(" ");
		String serverType = this.getStringSettingValueByName(this.customModeName);
		int nameIndex = "Mineplex".equals(serverType) || "Funcraft".equals(serverType) ? 1 : 0;
		if (parts.length <= nameIndex) {
			return;
		}
		String playerName = parts[nameIndex];
		String firstCharacter = this.getStringSettingValueByName("First character");

		String mode = this.getStringSettingValueByName("AutoL Mode");
		// "Penshen" (kept for 1.16 settings parity) sends the Basic line: its upstream list is not ported (AutoLData).
		if ("Basic".equals(mode) || "Penshen".equals(mode)) {
			this.autoLMessages.add(firstCharacter + "L " + playerName);
			return;
		}

		if (this.autoLQueue.isEmpty()) {
			switch (mode) {
				case "Miniblox" -> this.autoLQueue.addAll(AutoLData.MINIBLOX_QUOTES);
				default -> {
					return;
				}
			}
			Collections.shuffle(this.autoLQueue);
		}

		String message = this.autoLQueue.remove(0);
		if ("Miniblox".equals(serverType)) {
			message = message.replaceAll("suck", "s​uck");
		}
		this.autoLMessages.add(firstCharacter + message);
	}
}
