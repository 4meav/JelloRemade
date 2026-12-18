package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderChat;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.misc.ChatCleaner;
import com.mentalfrostbyte.jello.module.legacy.LegacyEntry;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * Chat: spam stacking ("(x2)"), player heads before messages, timestamps, a longer history, a sound and a highlight when your name is mentioned,
 * custom highlight words, click-to-copy, a short slide when chat opens, and the chat background opacity.
 * <p>The text work happens in {@link #process}, called by {@code ChatComponentChatMixin} on the main thread for every
 * line that enters chat (client or server). Nothing is ever sent to the server.
 * <p>Beta 5: "Spam filter" is ChatCleaner's filter (its hooks and word lists stay in {@link ChatCleaner}, which is
 * Classic-only now). "ChatCleaner" and its older name "BetterChat" are legacy names of this module.
 */
public class ChatTweaks extends Module {
	private static final String[] COLOR_NAMES = {"Gold", "Yellow", "Green", "Aqua", "Red", "Pink"};
	private static final int[] COLORS = {0xFFAA00, 0xFFFF55, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF};
	private static final DateTimeFormatter TIME_24 = DateTimeFormatter.ofPattern("HH:mm");
	private static final DateTimeFormatter TIME_12 = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
	private static final float ANIMATION_MS = 160.0F;
	private static final int ANIMATION_DISTANCE = 14;
	/** Chat's parts that are on by default: a profile that had only ChatCleaner on gets Chat with these off. */
	private static final String[] DEFAULT_ON = {"Stack spam", "Timestamps", "Long history", "Mention sound",
			"Highlight mentions", "Player heads", "Open animation"};

	// Stack state; main thread only.
	private static String lastRaw;
	private static Component lastResult;
	private static int lastCount;

	private boolean chatWasOpen;
	private long chatOpenedAt;

	public ChatTweaks() {
		super(ModuleCategory.MISC, "Chat", "Stack spam, timestamps, longer history, name and word highlights, click to copy");
		this.registerSetting(new BooleanSetting("Stack spam", "Merge repeated lines into one with a (x2) counter", true));
		this.registerSetting(new BooleanSetting("Timestamps", "Put the time in front of every line", true));
		this.registerSetting(new ModeSetting("Time format", "12 or 24 hour clock", "24h", "24h", "12h"));
		this.registerSetting(new BooleanSetting("Long history", "Keep more than the vanilla 100 lines", true));
		this.registerSetting(new NumberSetting<Float>("History lines", "How many messages to keep", 1000.0F, 100.0F, 5000.0F, 100.0F));
		this.registerSetting(new BooleanSetting("Mention sound", "Play a sound when your name is mentioned", true));
		this.registerSetting(new BooleanSetting("Highlight mentions", "Colour your name in other players' messages", true));
		this.registerSetting(new InputSetting("Highlight words", "Extra words to highlight, separated by commas", ""));
		this.registerSetting(new ModeSetting("Highlight color", "Colour of highlighted words", "Gold", COLOR_NAMES));
		this.registerSetting(new BooleanSetting("Player heads", "Draw the sender's head before each message", true));
		this.registerSetting(new BooleanSetting("Hat layer", "Include the hat on the head", true));
		this.registerSetting(new BooleanSetting("Indent other lines", "Leave the same room before lines with no sender", false));
		this.registerSetting(new BooleanSetting("Click to copy", "Click a line to copy its text", false));
		this.registerSetting(new BooleanSetting("Open animation", "Slide the chat in when you open it", true));
		this.registerSetting(new NumberSetting<Float>("Background opacity", "Chat line background, in percent of vanilla", 100.0F, 0.0F, 200.0F, 5.0F));
		this.registerSetting(new BooleanSetting(ChatCleaner.SPAM_FILTER,
				JelloText.t("module.chat.spamfilter", "Hide common anarchy-server spam (ChatCleaner's filter)"), false));
		this.addLegacyName("ChatCleaner");
		this.addLegacyName("BetterChat");
		ChatCleaner.registerHooks();
	}

	/**
	 * An old ChatCleaner (or BetterChat) entry that was on turns Chat on with its spam filter; when Chat itself was off,
	 * Chat's other parts stay off, so the chat looks as it did.
	 */
	@Override
	public JsonObject initialize(JsonObject config) {
		BiFunction<JsonObject, Boolean, JsonArray> cleaner = (legacy, chatOn) -> {
			JsonArray options = new JsonArray();
			JsonElement filter = LegacyEntry.value(legacy, ChatCleaner.SPAM_FILTER);
			LegacyEntry.put(options, ChatCleaner.SPAM_FILTER, filter != null ? filter : new JsonPrimitive(true));
			if (!chatOn) {
				for (String part : DEFAULT_ON) {
					LegacyEntry.put(options, part, new JsonPrimitive(false));
				}
			}
			return options;
		};
		config = LegacyEntry.merge(config, this.getName(), "ChatCleaner", cleaner);
		return super.initialize(LegacyEntry.merge(config, this.getName(), "BetterChat", cleaner));
	}

	/** The module when it is registered and enabled, else null. Hooks call this per message and per frame. */
	public static @Nullable ChatTweaks active() {
		ChatTweaks module = Client.getInstance().getModule(ChatTweaks.class);
		return module != null && module.isEnabled() ? module : null;
	}

	// ---- mixin entry points ----

	/**
	 * Rewrites a line before vanilla stores it. {@code all} is vanilla's message list (newest first); {@code refresh}
	 * rebuilds the wrapped lines after a stacked line was removed from it.
	 */
	public static Component process(Component message, List<GuiMessage> all, Runnable refresh) {
		Component abbreviated = ToggleChat.abbreviate(message);
		ChatTweaks module = active();
		if (module == null) {
			lastRaw = null;
			return abbreviated;
		}
		return module.rewrite(abbreviated, all, refresh);
	}

	/** Replaces vanilla's 100-line cap; {@code vanilla} is returned unchanged while Long history is off. */
	public static int historyLimit(int vanilla, boolean wrapped) {
		ChatTweaks module = active();
		if (module == null || !module.getBooleanValueFromSettingName("Long history")) {
			return vanilla;
		}
		int lines = Math.max(vanilla, Math.min(5000, (int) module.getNumberValueBySettingName("History lines")));
		return wrapped ? lines * 3 : lines;
	}

	/** Scales the vanilla chat line background opacity (0..1). */
	public static float backgroundOpacity(float vanilla) {
		ChatTweaks module = active();
		if (module == null) {
			return vanilla;
		}
		return Math.max(0.0F, Math.min(1.0F, vanilla * module.getNumberValueBySettingName("Background opacity") / 100.0F));
	}

	private Component rewrite(Component message, List<GuiMessage> all, Runnable refresh) {
		String raw = message.getString();
		if (raw.isBlank()) {
			lastRaw = null;
			return message;
		}

		int count = 1;
		if (this.getBooleanValueFromSettingName("Stack spam") && raw.equals(lastRaw) && !all.isEmpty() && all.get(0).content() == lastResult) {
			count = lastCount + 1;
			all.removeFirst();
			refresh.run();
		}

		Mention mention = this.findMention(raw);
		MutableComponent result = this.highlight(message, raw, mention);
		if (count > 1) {
			result.append(Component.literal(" (x" + count + ")").withStyle(ChatFormatting.GRAY));
		}

		if (this.getBooleanValueFromSettingName("Player heads")) {
			result = this.withHead(result, raw);
		}

		if (this.getBooleanValueFromSettingName("Timestamps")) {
			LocalTime now = LocalTime.now();
			String time = now.format("12h".equals(this.getStringSettingValueByName("Time format")) ? TIME_12 : TIME_24);
			result = Component.literal("[" + time + "] ").withStyle(ChatFormatting.GRAY).append(result);
		}

		if (this.getBooleanValueFromSettingName("Click to copy")) {
			result = result.withStyle(style -> style
				.withClickEvent(new ClickEvent.CopyToClipboard(raw))
				.withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to copy"))));
		}

		if (mention.sound && count == 1 && this.getBooleanValueFromSettingName("Mention sound") && mc.player != null) {
			mc.getSoundManager().play(SoundCompat.ui(SoundEvents.NOTE_BLOCK_PLING, 1.2F));
		}

		lastRaw = raw;
		lastResult = result;
		lastCount = count;
		return result;
	}

	// ---- player heads ----

	private static final Pattern NAME = Pattern.compile("\\w{1,16}");

	/**
	 * The line with its sender's head in front: the first word before the message's ": " or "> " that is a player on
	 * the tab list. Lines with no sender are left alone, or indented by the same width.
	 */
	private MutableComponent withHead(MutableComponent line, String raw) {
		PlayerInfo sender = sender(raw);
		MutableComponent head;
		if (sender != null) {
			head = Component.object(new PlayerSprite(ResolvableProfile.createResolved(sender.getProfile()),
				this.getBooleanValueFromSettingName("Hat layer"))).append(" ");
		} else if (this.getBooleanValueFromSettingName("Indent other lines")) {
			head = Component.literal("   "); // an 8 px head and a 4 px space: three spaces
		} else {
			return line;
		}
		return Component.empty().append(head).append(line);
	}

	private static @Nullable PlayerInfo sender(String raw) {
		int end = bodyStart(raw);
		if (end <= 0 || mc.getConnection() == null) {
			return null;
		}
		Matcher words = NAME.matcher(raw.substring(0, end));
		while (words.find()) {
			PlayerInfo info = mc.getConnection().getPlayerInfo(words.group());
			if (info != null) {
				return info;
			}
		}
		return null;
	}

	// ---- highlighting ----

	/** Ranges of the plain text to colour; {@code sound} when it is somebody else mentioning you. */
	private record Mention(List<int[]> ranges, boolean sound) {
	}

	private Mention findMention(String raw) {
		List<int[]> ranges = new ArrayList<>();
		boolean sound = false;
		// The body of a chat line starts after the first ": " (or "> "); system lines have no body.
		int bodyStart = bodyStart(raw);
		String name = mc.getUser() == null ? "" : mc.getUser().getName();

		if (bodyStart > 0 && !name.isEmpty()) {
			boolean own = raw.substring(0, bodyStart).toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT));
			if (!own) {
				Matcher matcher = word(name).matcher(raw);
				while (matcher.find()) {
					if (matcher.start() >= bodyStart) {
						sound = true;
						if (this.getBooleanValueFromSettingName("Highlight mentions")) {
							ranges.add(new int[]{matcher.start(), matcher.end()});
						}
					}
				}
			}
		}

		for (String word : this.getStringSettingValueByName("Highlight words").split(",")) {
			String trimmed = word.trim();
			if (trimmed.isEmpty() || trimmed.length() > 32) {
				continue;
			}
			Matcher matcher = word(trimmed).matcher(raw);
			while (matcher.find()) {
				if (matcher.start() >= Math.max(bodyStart, 0)) {
					ranges.add(new int[]{matcher.start(), matcher.end()});
				}
			}
		}
		return new Mention(ranges, sound);
	}

	private static int bodyStart(String raw) {
		int colon = raw.indexOf(": ");
		int angle = raw.startsWith("<") ? raw.indexOf("> ") : -1;
		if (angle >= 0 && (colon < 0 || angle < colon)) {
			return angle + 2;
		}
		return colon >= 0 ? colon + 2 : -1;
	}

	private static Pattern word(String text) {
		return Pattern.compile("(?<![\\w])" + Pattern.quote(text) + "(?![\\w])", Pattern.CASE_INSENSITIVE);
	}

	private MutableComponent highlight(Component message, String raw, Mention mention) {
		if (mention.ranges().isEmpty()) {
			return message.copy();
		}

		int index = ((ModeSetting) this.settingMap.get("Highlight color")).getModeIndex();
		TextColor color = TextColor.fromRgb(COLORS[Math.min(index, COLORS.length - 1)]);
		boolean[] marked = new boolean[raw.length()];
		for (int[] range : mention.ranges()) {
			for (int i = range[0]; i < range[1] && i < marked.length; i++) {
				marked[i] = true;
			}
		}

		MutableComponent root = Component.empty();
		int[] offset = {0};
		message.visitUnbounded((style, text) -> {
			int start = 0;
			while (start < text.length()) {
				int position = offset[0] + start;
				boolean on = position < marked.length && marked[position];
				int end = start + 1;
				while (end < text.length() && offset[0] + end < marked.length && marked[offset[0] + end] == on) {
					end++;
				}
				Style piece = on ? style.withColor(color).withBold(true) : style;
				root.append(Component.literal(text.substring(start, end)).withStyle(piece));
				start = end;
			}
			offset[0] += text.length();
			return java.util.Optional.empty();
		}, Style.EMPTY);
		return root;
	}

	// ---- open animation ----

	@EventTarget
	public void onRenderChat(EventRenderChat event) {
		if (!this.getBooleanValueFromSettingName("Open animation")) {
			return;
		}
		boolean open = mc.gui.screen() instanceof ChatScreen;
		long now = System.currentTimeMillis();
		if (open && !this.chatWasOpen) {
			this.chatOpenedAt = now;
		}
		this.chatWasOpen = open;
		if (!open) {
			return;
		}
		float progress = Math.min(1.0F, (now - this.chatOpenedAt) / ANIMATION_MS);
		if (progress < 1.0F) {
			float eased = 1.0F - (1.0F - progress) * (1.0F - progress) * (1.0F - progress);
			event.addOffset(Math.round((1.0F - eased) * ANIMATION_DISTANCE));
		}
	}

	@Override
	public void onDisable() {
		lastRaw = null;
		lastResult = null;
		this.chatWasOpen = false;
		super.onDisable();
	}
}
