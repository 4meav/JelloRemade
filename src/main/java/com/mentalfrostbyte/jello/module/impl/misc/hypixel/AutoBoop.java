package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;
import net.minecraft.network.chat.Component;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AutoBoop (Hypixel only): when a friend comes online, Hypixel says "Friend &gt; Name joined." and this runs
 * {@code /boop Name} after a short delay. "Who" picks all friends, all but the listed ones, or only the listed ones.
 * Each friend is booped at most once per "Cooldown", there are always at least three seconds between two boops, and
 * only names of 1 to 16 letters, digits and underscores are ever put into the command. Sends through
 * {@link Hypixel#send}, the client's normal signed command path; it never runs anywhere but Hypixel.
 */
public class AutoBoop extends Module {
	private static final Pattern JOINED = Pattern.compile("^Friend > (?:\\[[^\\]]+\\] )?(\\w{1,16}) joined\\.$");
	private static final long MIN_GAP_MS = 3_000L;
	private static final int MAX_QUEUE = 8;

	private final ModeSetting who;
	private final StringListSetting friends;
	private final NumberSetting<Float> delay;
	private final NumberSetting<Float> cooldown;

	private final Deque<Pending> queue = new ArrayDeque<>();
	/** Lower-case name to when that friend was last booped, in ms. */
	private final Map<String, Long> lastBoop = new HashMap<>();
	private long lastSent;
	private int ticks;

	private record Pending(String name, int dueTick) {
	}

	static {
		// One listener for every instance (a mode switch builds new modules); it finds the live one.
		ChatFeed.listen(AutoBoop::onChat);
	}

	public AutoBoop() {
		super(ModuleCategory.MISC, "AutoBoop", "Boop Hypixel friends when they come online");
		this.registerSetting(this.who = new ModeSetting("Who", "Which friends get booped", "All Friends", "All Friends", "All Except Listed", "Only Listed"));
		this.registerSetting(this.friends = new StringListSetting("Friends", "Names for the Who setting, one per entry"));
		this.registerSetting(this.delay = new NumberSetting<Float>("Delay", "Seconds to wait after they join", 2.0F, 1.0F, 10.0F, 0.5F));
		this.registerSetting(this.cooldown = new NumberSetting<Float>("Cooldown", "Minutes before the same friend is booped again", 10.0F, 1.0F, 60.0F, 1.0F));
	}

	private static void onChat(Component message) {
		AutoBoop module = Client.getInstance().getModule(AutoBoop.class);
		if (module != null && module.isEnabled() && Hypixel.isOnHypixel()) {
			module.heard(message);
		}
	}

	private void heard(Component message) {
		Matcher matcher = JOINED.matcher(Hypixel.plain(message).strip());
		if (!matcher.matches()) {
			return;
		}
		String name = matcher.group(1);
		if ((mc.getUser() != null && name.equalsIgnoreCase(mc.getUser().getName())) || !this.wanted(name)) {
			return;
		}
		Long last = this.lastBoop.get(name.toLowerCase(Locale.ROOT));
		if (last != null && System.currentTimeMillis() - last < (long) (this.cooldown.getCurrentValue() * 60_000.0F)) {
			return;
		}
		if (this.queue.size() >= MAX_QUEUE || this.queue.stream().anyMatch(pending -> pending.name().equalsIgnoreCase(name))) {
			return;
		}
		this.queue.add(new Pending(name, this.ticks + Math.round(this.delay.getCurrentValue() * 20.0F)));
	}

	private boolean wanted(String name) {
		boolean listed = this.friends.getCurrentValue().stream().anyMatch(entry -> entry.strip().equalsIgnoreCase(name));
		return switch (this.who.getCurrentValue()) {
			case "All Except Listed" -> !listed;
			case "Only Listed" -> listed;
			default -> true;
		};
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		this.ticks++;
		Pending next = this.queue.peek();
		if (next == null || next.dueTick() > this.ticks || mc.player == null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - this.lastSent < MIN_GAP_MS) {
			return;
		}
		this.queue.poll();
		if (Hypixel.isOnHypixel() && this.wanted(next.name())) {
			this.lastSent = now;
			this.lastBoop.put(next.name().toLowerCase(Locale.ROOT), now);
			Hypixel.send("/boop " + next.name());
		}
	}

	@Override
	public void onDisable() {
		this.queue.clear();
		super.onDisable();
	}
}
