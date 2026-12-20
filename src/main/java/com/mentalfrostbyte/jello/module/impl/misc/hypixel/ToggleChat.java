package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Toggle Chat: hides categories of Hypixel chat by pattern (lobby joins, party, guild, shout and spectator chat,
 * friend and guild join/leave, the guild message of the day, line separators) and can shorten channel names.
 * Only active on Hypixel. Hidden lines never reach the chat window; nothing is sent to the server.
 */
public class ToggleChat extends Module {
	private static final Pattern LOBBY_JOIN = Pattern.compile("^(?:>>> )?(?:\\S+ )?(?:\\[[^\\]]+\\] ?)?\\w{1,16} .*\\bthe lobby!(?: <<<)?$");
	private static final Pattern PARTY = Pattern.compile("^Party > .*");
	private static final Pattern GUILD = Pattern.compile("^(?:Guild|Officer) > .*");
	private static final Pattern SHOUT = Pattern.compile("^\\[SHOUT\\] .*");
	private static final Pattern SPECTATOR = Pattern.compile("^\\[SPECTATOR\\] .*");
	private static final Pattern JOIN_LEAVE = Pattern.compile("^(?:Friend|Guild) > \\w{1,16} (?:joined|left)\\.$");
	private static final Pattern MOTD = Pattern.compile("^Guild: Message of the Day.*", Pattern.CASE_INSENSITIVE);
	private static final Pattern SEPARATOR = Pattern.compile("^[\\-=_▬\\s]{10,}$");
	private static final long MOTD_WINDOW_MS = 1500L;

	private long motdUntil;

	static {
		// One filter for every instance (a mode switch or a new module builds new ones); it finds the live one.
		ChatFeed.filter(ToggleChat::allow);
	}

	public ToggleChat() {
		super(ModuleCategory.MISC, "Toggle Chat", "Hide categories of Hypixel chat");
		this.registerSetting(new BooleanSetting("Lobby joins", "Hide \"X joined the lobby!\"", true));
		this.registerSetting(new BooleanSetting("Party chat", "Hide party chat", false));
		this.registerSetting(new BooleanSetting("Guild chat", "Hide guild and officer chat", false));
		this.registerSetting(new BooleanSetting("Shout", "Hide shout messages", false));
		this.registerSetting(new BooleanSetting("Spectator chat", "Hide spectator chat", false));
		this.registerSetting(new BooleanSetting("Friend/guild join and leave", "Hide \"Friend > X joined.\" lines", true));
		this.registerSetting(new BooleanSetting("Guild MOTD", "Hide the guild message of the day", true));
		this.registerSetting(new BooleanSetting("Line separators", "Hide the lines of dashes around messages", false));
		this.registerSetting(new BooleanSetting("Abbreviate channels", "Party > becomes P >, Guild > becomes G >", false));
	}

	private static @Nullable ToggleChat active() {
		ToggleChat module = Client.getInstance().getModule(ToggleChat.class);
		return module != null && module.isEnabled() && Hypixel.isOnHypixel() ? module : null;
	}

	private static boolean allow(Component message) {
		ToggleChat module = active();
		return module == null || !module.hides(Hypixel.plain(message).strip());
	}

	private boolean hides(String text) {
		if (text.isEmpty()) {
			return false;
		}
		long now = System.currentTimeMillis();
		if (this.getBooleanValueFromSettingName("Line separators") && SEPARATOR.matcher(text).matches()) {
			return true;
		}
		if (this.getBooleanValueFromSettingName("Guild MOTD")) {
			if (MOTD.matcher(text).matches()) {
				this.motdUntil = now + MOTD_WINDOW_MS;
				return true;
			}
			// The MOTD body follows its header as plain lines and ends at the next separator.
			if (now < this.motdUntil) {
				if (SEPARATOR.matcher(text).matches()) {
					this.motdUntil = 0L;
				}
				return !isChannelLine(text);
			}
		}
		if (this.getBooleanValueFromSettingName("Lobby joins") && !text.startsWith("You ") && LOBBY_JOIN.matcher(text).matches()) {
			return true;
		}
		if (this.getBooleanValueFromSettingName("Friend/guild join and leave") && JOIN_LEAVE.matcher(text).matches()) {
			return true;
		}
		if (this.getBooleanValueFromSettingName("Party chat") && PARTY.matcher(text).matches()) {
			return true;
		}
		if (this.getBooleanValueFromSettingName("Guild chat") && GUILD.matcher(text).matches()) {
			return true;
		}
		if (this.getBooleanValueFromSettingName("Shout") && SHOUT.matcher(text).matches()) {
			return true;
		}
		return this.getBooleanValueFromSettingName("Spectator chat") && SPECTATOR.matcher(text).matches();
	}

	/** Lines that must never be swallowed as part of the MOTD. */
	private static boolean isChannelLine(String text) {
		return PARTY.matcher(text).matches() || GUILD.matcher(text).matches() || text.startsWith("[") || text.contains(": ");
	}

	// ---- channel abbreviation ----

	/** Shortens the channel name at the start of a line when the module is on; otherwise the message unchanged. */
	public static Component abbreviate(Component message) {
		ToggleChat module = active();
		if (module == null || !module.getBooleanValueFromSettingName("Abbreviate channels")) {
			return message;
		}
		String text = Hypixel.plain(message);
		String from;
		String to;
		if (text.startsWith("Party > ")) {
			from = "Party >";
			to = "P >";
		} else if (text.startsWith("Guild > ")) {
			from = "Guild >";
			to = "G >";
		} else if (text.startsWith("Officer > ")) {
			from = "Officer >";
			to = "O >";
		} else if (text.startsWith("[SHOUT]")) {
			from = "[SHOUT]";
			to = "[S]";
		} else if (text.startsWith("[SPECTATOR]")) {
			from = "[SPECTATOR]";
			to = "[SPEC]";
		} else {
			return message;
		}

		MutableComponent result = Component.empty();
		boolean[] done = {false};
		message.visitUnbounded((style, piece) -> {
			String content = piece;
			if (!done[0] && content.toLowerCase(Locale.ROOT).contains(from.toLowerCase(Locale.ROOT))) {
				int at = content.toLowerCase(Locale.ROOT).indexOf(from.toLowerCase(Locale.ROOT));
				content = content.substring(0, at) + to + content.substring(at + from.length());
				done[0] = true;
			}
			result.append(Component.literal(content).withStyle(style));
			return Optional.empty();
		}, net.minecraft.network.chat.Style.EMPTY);
		return done[0] ? result : message;
	}
}
