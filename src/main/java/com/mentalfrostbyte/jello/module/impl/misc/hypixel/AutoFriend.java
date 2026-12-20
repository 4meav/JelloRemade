package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.network.chat.Component;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.regex.Pattern;

/**
 * AutoFriend: accepts Hypixel friend requests by running the accept command the server put in its own message
 * (a click event on the [ACCEPT] button), after a short delay. Only commands of the form {@code /friend accept <name>}
 * or {@code /f accept <name>} are run.
 */
public class AutoFriend extends Module {
	private static final Pattern ACCEPT = Pattern.compile("^/?(?:f|friend) accept \\w{1,16}$", Pattern.CASE_INSENSITIVE);

	private String pending;
	private int pendingTicks;

	static {
		// One listener for every instance (a mode switch or a new module builds new ones); it finds the live one.
		ChatFeed.listen(AutoFriend::onChat);
	}

	public AutoFriend() {
		super(ModuleCategory.MISC, "AutoFriend", "Accept incoming Hypixel friend requests");
		this.registerSetting(new NumberSetting<Float>("Delay", "Seconds to wait before accepting", 1.0F, 0.0F, 5.0F, 0.5F));
	}

	private static void onChat(Component message) {
		AutoFriend module = Client.getInstance().getModule(AutoFriend.class);
		if (module != null && module.isEnabled() && Hypixel.isOnHypixel() && module.pending == null) {
			module.heard(message);
		}
	}

	private void heard(Component message) {
		String text = Hypixel.plain(message);
		if (!text.contains("Friend request from") || !text.contains("[ACCEPT]")) {
			return;
		}
		for (String command : Hypixel.runCommands(message)) {
			if (ACCEPT.matcher(command.strip()).matches()) {
				this.pending = command.strip();
				this.pendingTicks = Math.round(this.getNumberValueBySettingName("Delay") * 20.0F);
				return;
			}
		}
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (this.pending == null || mc.player == null) {
			return;
		}
		if (this.pendingTicks-- > 0) {
			return;
		}
		String command = this.pending;
		this.pending = null;
		if (Hypixel.isOnHypixel()) {
			Hypixel.send(command.startsWith("/") ? command : "/" + command);
		}
	}

	@EventTarget
	public void onWorld(EventLoadWorld event) {
		this.pending = null;
	}

	@Override
	public void onDisable() {
		this.pending = null;
		super.onDisable();
	}
}
