package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import net.minecraft.ChatFormatting;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * LevelHead: the Hypixel network level above the name tag of other players, looked up with the official Hypixel
 * public API and <b>your own API key</b> (create one at developer.hypixel.net and paste it into the module settings).
 * <ul>
 * <li>Only players whose name tag vanilla already shows get a line, and the line is depth tested like any text.</li>
 * <li>One request at a time, at most about 50 a minute, on a background thread; the render thread only reads the
 * cache. Results are cached per UUID for 30 minutes (failures for 5).</li>
 * <li>A 429 pauses requests for a minute; a 403 (bad key) stops them until the key changes.</li>
 * <li>The key is sent only to {@code api.hypixel.net} as a header and is never logged. Settings are saved in plain
 * text in the config, like every other setting.</li>
 * </ul>
 */
public class LevelHead extends Module {
	private static final String API_KEY = "API key";
	private static final long MIN_GAP_MS = 1200L;
	private static final long TTL_MS = 30L * 60_000L;
	private static final long FAILURE_TTL_MS = 5L * 60_000L;
	private static final long RATE_LIMIT_PAUSE_MS = 60_000L;
	private static final int MAX_QUEUE = 40;
	private static final int MAX_CACHE = 600;

	private record Entry(int level, long at) {
	}

	private final Map<UUID, Entry> cache = new ConcurrentHashMap<>();
	private final LinkedBlockingQueue<UUID> queue = new LinkedBlockingQueue<>();
	private final Map<UUID, Boolean> queued = new ConcurrentHashMap<>();
	private volatile String keyInUse = "";
	private volatile boolean keyRejected;
	private volatile long pausedUntil;
	private volatile Thread worker;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

	public LevelHead() {
		super(ModuleCategory.RENDER, "LevelHead", "Shows the Hypixel network level above player names");
		this.registerSetting(new InputSetting(API_KEY, "Your Hypixel API key (developer.hypixel.net)", "").masked());
	}

	/** The module when it is registered and enabled, else null. */
	public static @Nullable LevelHead active() {
		LevelHead module = Client.getInstance().getModule(LevelHead.class);
		return module != null && module.isEnabled() ? module : null;
	}

	/** The line to draw above {@code entity}'s name tag, or null while there is nothing to show. Render thread. */
	public @Nullable Component lineFor(Entity entity) {
		if (!(entity instanceof AbstractClientPlayer player) || !Hypixel.isOnHypixel()) {
			return null;
		}
		UUID uuid = player.getUUID();
		// Real accounts have random (version 4) UUIDs; NPCs and fake entries do not.
		if (uuid.version() != 4) {
			return null;
		}
		String key = this.apiKey();
		if (key.isEmpty()) {
			return null;
		}
		if (!key.equals(this.keyInUse)) {
			this.keyInUse = key;
			this.keyRejected = false;
			this.cache.clear();
		}
		if (this.keyRejected) {
			return null;
		}

		Entry entry = this.cache.get(uuid);
		long now = System.currentTimeMillis();
		if (entry == null || now - entry.at() > (entry.level() < 0 ? FAILURE_TTL_MS : TTL_MS)) {
			this.request(uuid);
		}
		if (entry == null || entry.level() < 0) {
			return null;
		}
		String[] parts = JelloText.t("modtext.levelhead.level", "Level {0}", "\0").split("\0", -1);
		MutableComponent text = Component.literal(parts[0]).withStyle(ChatFormatting.GRAY)
			.append(Component.literal(Integer.toString(entry.level())).withStyle(ChatFormatting.GOLD));
		if (parts.length > 1 && !parts[1].isEmpty()) {
			text.append(Component.literal(parts[1]).withStyle(ChatFormatting.GRAY));
		}
		return text;
	}

	private String apiKey() {
		String key = this.getStringSettingValueByName(API_KEY);
		return key == null ? "" : key.strip();
	}

	private void request(UUID uuid) {
		if (this.queue.size() >= MAX_QUEUE || this.queued.putIfAbsent(uuid, Boolean.TRUE) != null) {
			return;
		}
		if (this.cache.size() > MAX_CACHE) {
			this.cache.clear();
		}
		this.queue.add(uuid);
		this.ensureWorker();
	}

	private synchronized void ensureWorker() {
		if (this.worker != null && this.worker.isAlive()) {
			return;
		}
		Thread thread = new Thread(this::run, "Sigma-LevelHead");
		thread.setDaemon(true);
		this.worker = thread;
		thread.start();
	}

	private void run() {
		try {
			while (true) {
				UUID uuid = this.queue.poll(60, java.util.concurrent.TimeUnit.SECONDS);
				if (uuid == null) {
					return;
				}
				long wait = this.pausedUntil - System.currentTimeMillis();
				if (wait > 0L) {
					Thread.sleep(wait);
				}
				this.queued.remove(uuid);
				if (!this.isEnabled() || this.keyRejected) {
					continue;
				}
				this.fetch(uuid);
				Thread.sleep(MIN_GAP_MS);
			}
		} catch (InterruptedException ignored) {
			Thread.currentThread().interrupt();
		}
	}

	private void fetch(UUID uuid) {
		String key = this.keyInUse;
		long now = System.currentTimeMillis();
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.hypixel.net/v2/player?uuid=" + uuid))
				.timeout(Duration.ofSeconds(8))
				.header("API-Key", key)
				.header("User-Agent", "SigmaLevelHead")
				.GET()
				.build();
			HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
			switch (response.statusCode()) {
				case 200 -> this.cache.put(uuid, new Entry(HypixelLevel.parse(response.body()), now));
				case 429 -> {
					this.pausedUntil = System.currentTimeMillis() + RATE_LIMIT_PAUSE_MS;
					this.cache.remove(uuid);
				}
				case 403 -> {
					this.keyRejected = true;
					Client.logger.warn("LevelHead: the Hypixel API rejected the API key.");
				}
				default -> this.cache.put(uuid, new Entry(-1, now));
			}
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
		} catch (Exception exception) {
			this.cache.put(uuid, new Entry(-1, now));
		}
	}

	@Override
	public void onDisable() {
		this.queue.clear();
		this.queued.clear();
		super.onDisable();
	}
}
