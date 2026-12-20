package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.hypixel.QuickplayScreen;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Quickplay: a key opens a Jello-styled menu of Hypixel games and modes that sends {@code /play <mode>}, and a second
 * key sends you back into the last game ("requeue"). The requeue target is the last mode picked in the menu, or the
 * "play again" command Hypixel offered at the end of your last game. Needs the module to stay enabled.
 */
public class Quickplay extends Module {
	private static final String MENU_KEY = "Menu key";
	private static final String REQUEUE_KEY = "Requeue key";
	private static @Nullable String lastCommand;

	static {
		// One listener for every instance (a mode switch or a new module builds new ones); it finds the live one.
		ChatFeed.listen(Quickplay::onChat);
	}

	public Quickplay() {
		super(ModuleCategory.GUI, "Quickplay", "Hypixel game menu and requeue key");
		this.registerSetting(new KeybindSetting(MENU_KEY, "Opens the game menu", "key.keyboard.k"));
		this.registerSetting(new KeybindSetting(REQUEUE_KEY, "Joins the last game again"));
	}

	private static void onChat(Component message) {
		Quickplay module = Client.getInstance().getModule(Quickplay.class);
		if (module == null || !module.isEnabled() || !Hypixel.isOnHypixel() || !Hypixel.plain(message).contains("Want to play again?")) {
			return;
		}
		for (String command : Hypixel.runCommands(message)) {
			if (command.toLowerCase(java.util.Locale.ROOT).startsWith("/play ")) {
				lastCommand = command.strip();
			}
		}
	}

	/** Remembers a command picked in the menu for the requeue key. */
	public static void remember(String command) {
		lastCommand = command;
	}

	@EventTarget
	public void onKey(EventKeyPress event) {
		if (event.isPressed() || mc.player == null || mc.gui.screen() != null) {
			return;
		}
		if (this.matches(MENU_KEY, event.getKey())) {
			Client.getInstance().guiManager.handleScreen(new QuickplayScreen());
		} else if (this.matches(REQUEUE_KEY, event.getKey())) {
			this.requeue();
		}
	}

	private boolean matches(String setting, int key) {
		String name = this.getStringSettingValueByName(setting);
		return name != null && !KeybindSetting.UNBOUND.equals(name) && KeyManager.toGlfwKey(name) == key;
	}

	private void requeue() {
		if (!Hypixel.isOnHypixel()) {
			return;
		}
		if (lastCommand == null) {
			mc.gui.hud.getChat().addClientSystemMessage(Component.literal(JelloText.t("modtext.quickplay.noGame", "Quickplay: no game to requeue yet.")));
			return;
		}
		Hypixel.send(lastCommand);
	}
}
