package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.regex.Pattern;

/**
 * AutoGG: says one configurable line (default "gg") when a Hypixel game ends, after a delay, at most once per game
 * and never more often than every 30 seconds. "Anti GG" hides other players' "gg" chat. Game-end detection reuses
 * the lines GamePlay's Hypixel mode watches for.
 */
public class AutoGG extends Module {
	private static final long COOLDOWN_MS = 30_000L;
	private static final Pattern OTHERS_GG = Pattern.compile(
		"^(?:\\S+ )?(?:\\[[^\\]]+\\] ?)*(\\w{1,16}): (?:g+g+(?: ?wp| ?everyone)?|good ?game|gf|good fight|ggs|gg wp)[ .!]*$",
		Pattern.CASE_INSENSITIVE);

	private int pendingTicks = -1;
	private long lastSent;
	private boolean sentThisGame;

	static {
		// One listener for every instance (a mode switch or a new module builds new ones); it finds the live one.
		ChatFeed.listen(AutoGG::onChat);
		ChatFeed.filter(AutoGG::allow);
	}

	public AutoGG() {
		super(ModuleCategory.MISC, "AutoGG", "Say gg when a Hypixel game ends");
		this.registerSetting(new InputSetting("Message", "What to say (a leading / sends a command, e.g. /ac gg)", "gg"));
		this.registerSetting(new NumberSetting<Float>("Delay", "Seconds to wait after the game ends", 1.0F, 0.0F, 5.0F, 0.5F));
		this.registerSetting(new BooleanSetting("Anti GG", "Hide other players' gg messages", false));
	}

	private static @Nullable AutoGG active() {
		AutoGG module = Client.getInstance().getModule(AutoGG.class);
		return module != null && module.isEnabled() && Hypixel.isOnHypixel() ? module : null;
	}

	private static boolean allow(Component message) {
		AutoGG module = active();
		if (module == null || !module.getBooleanValueFromSettingName("Anti GG")) {
			return true;
		}
		java.util.regex.Matcher matcher = OTHERS_GG.matcher(Hypixel.plain(message).strip());
		if (!matcher.matches()) {
			return true;
		}
		// Your own gg stays visible.
		return mc.getUser() != null && matcher.group(1).equalsIgnoreCase(mc.getUser().getName());
	}

	private static void onChat(Component message) {
		AutoGG module = active();
		if (module != null && !module.sentThisGame) {
			module.heard(message);
		}
	}

	private void heard(Component message) {
		String text = Hypixel.plain(message);
		boolean ended = text.contains("Want to play again? Click here!") || text.contains("coins! (Win)") || text.contains("Reward Summary");
		if (ended && System.currentTimeMillis() - this.lastSent > COOLDOWN_MS) {
			this.sentThisGame = true;
			this.pendingTicks = Math.round(this.getNumberValueBySettingName("Delay") * 20.0F);
		}
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (this.pendingTicks < 0 || mc.player == null) {
			return;
		}
		if (this.pendingTicks-- > 0) {
			return;
		}
		this.pendingTicks = -1;
		String message = this.getStringSettingValueByName("Message");
		if (message != null && !message.isBlank() && Hypixel.isOnHypixel()) {
			this.lastSent = System.currentTimeMillis();
			Hypixel.send(message);
		}
	}

	@EventTarget
	public void onWorld(EventLoadWorld event) {
		this.pendingTicks = -1;
		this.sentThisGame = false;
	}

	@Override
	public void onDisable() {
		this.pendingTicks = -1;
		this.sentThisGame = false;
		super.onDisable();
	}
}
