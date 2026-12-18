package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.misc.hypixel.ChatTweaks;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * ChatCleaner, under its 1.16 name and description (parity). Configs saved while it was called "BetterChat" still
 * load through that legacy name (CR-1).
 * <p>P0 (this draft): the old anarchy-server spam filter, unchanged word lists. Upstream cancelled {@code SChatPacket}
 * on the Netty thread; 26.x splits chat into signed player chat and system messages, so this uses Fabric's
 * {@code ClientReceiveMessageEvents.ALLOW_CHAT}/{@code ALLOW_GAME} on the main thread with the decorated text
 * ({@code "<name> message"}), which is what the old filter parsed. Overlay (action bar) messages are never filtered.
 * <p>P1: timestamps, stacking repeated lines as "(x2)", coordinate links that add a waypoint (C6), via a
 * {@code ChatComponent.addMessage} mixin in {@code sigma.misc.mixins.json}.
 * <p>Beta 5: Jello and Jello Legit have this filter as Chat's "Spam filter" ("ChatCleaner" is a legacy name of Chat
 * there); this module is in Classic only. Both use the hooks and the word lists here.
 */
public class ChatCleaner extends Module {
	/** The setting's name here and in Chat. */
	public static final String SPAM_FILTER = "Spam filter";
	private static final String[] SPAM_KEYWORDS = {
		"> ", "http://", "https://", "discord.gg", "www.", "ʳᵘˢʰᵉʳʰᵃᶜᵏ", "♿", "/ignore", "#TeamRusher",
		"Default Message", "wwe", "future", "iknowimez", "lol get gud"
	};
	private static final String[] SPAM_PHRASES = {
		": [", "] [", "!", "TPS: ", "Hey, ", "Hello, ", "Farewell, ", "Howdy, ", "Good evening, ",
		"Good bye, ", "Bye, ", "Later, ", "See you next time, ", "See you later, ",
		"Welcome to 2b2t.org, ", "Greetings, ", "Catch ya later, ", "Good to see you, ",
		"Hope you had a good time, ", "Aww, it's you ", "Well, It was nice to have you here, ",
		"Bye, Bye ", "I just "
	};
	private static boolean hooksRegistered;

	public ChatCleaner() {
		// Upstream's description, typo included: the ClickGUI shows it.
		super(ModuleCategory.MISC, "ChatCleaner", "Cleans chat in atempt to avoid spam on anarchy servers");
		this.addLegacyName("BetterChat");
		this.registerSetting(new BooleanSetting(SPAM_FILTER, "Hide common anarchy-server spam (the old ChatCleaner)", true));
		registerHooks();
	}

	/** Registers the chat hooks once; ChatCleaner and Chat both call this. */
	public static synchronized void registerHooks() {
		if (hooksRegistered) {
			return;
		}
		hooksRegistered = true;
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, timestamp) -> allow(message));
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || allow(message));
	}

	private static boolean allow(Component message) {
		return !filtering() || !isSpam(cleanChatMessage(message.getString()));
	}

	/** True while this module (Classic) or Chat (Jello, Jello Legit) is on with its spam filter on. */
	private static boolean filtering() {
		Client client = Client.getInstance();
		ChatCleaner cleaner = client.getModule(ChatCleaner.class);
		if (cleaner != null && cleaner.isEnabled() && cleaner.getBooleanValueFromSettingName(SPAM_FILTER)) {
			return true;
		}
		ChatTweaks chat = ChatTweaks.active();
		return chat != null && chat.getBooleanValueFromSettingName(SPAM_FILTER);
	}

	/** Strips the sender prefix ("<name> " or "name: ") and lower-cases, as upstream. */
	static String cleanChatMessage(String message) {
		if (!message.startsWith("<")) {
			message = message.replaceFirst("^(.*?): ", "");
		} else {
			message = message.replaceFirst("^(.*?)> ", "");
		}
		return message.toLowerCase(Locale.ROOT);
	}

	/**
	 * Upstream logic. Note: the input is lower-cased, so the mixed-case entries ("Default Message", "TPS: ", "Hey, "
	 * ...) never matched upstream either. Kept as-is for P0; P1 lower-cases the lists (changes what gets hidden, so it
	 * is a visible behaviour change to call out).
	 */
	static boolean isSpam(String input) {
		for (String keyword : SPAM_KEYWORDS) {
			if (input.contains(keyword)) {
				return true;
			}
		}
		for (String phrase : SPAM_PHRASES) {
			if (input.startsWith(phrase) && input.endsWith(".")) {
				return true;
			}
		}
		return false;
	}
}
