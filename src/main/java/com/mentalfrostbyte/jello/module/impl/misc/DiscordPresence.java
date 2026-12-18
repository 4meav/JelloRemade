package com.mentalfrostbyte.jello.module.impl.misc;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.misc.discord.DiscordIpc;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.multiplayer.ServerData;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * New (Meteor parity, P1; research 07 §B.6): Discord rich presence, as upstream's {@code Client} set it through the
 * discord-rpc native library (same application, details "Jello for Sigma", large image "jello"), now over
 * {@link DiscordIpc} with no dependency.
 * <p>All IPC runs on one daemon thread: it reads the game state on the client thread, sends only when the text
 * changed (Discord rate-limits activity updates), and reconnects every {@link #RETRY_MS} while Discord is closed.
 * Disabling (or quitting) closes the connection, which makes Discord clear the activity.
 * <p>Tested offline only: the handshake was checked once against a running Discord; a live activity test was skipped
 * at the user's choice (it would set their real status), and the dev harness never enables this module.
 */
public class DiscordPresence extends Module {
	/** Upstream Sigma's Discord application (its "jello" art asset lives there). */
	private static final String CLIENT_ID = "693493612754763907";
	private static final String DETAILS = "Jello";
	private static final long UPDATE_SECONDS = 15L;
	private static final long RETRY_MS = 30_000L;

	private final BooleanSetting showActivity;
	private final BooleanSetting showServer;

	private @Nullable ScheduledExecutorService executor;
	private long startedAt;

	// IPC thread only.
	private @Nullable DiscordIpc ipc;
	private @Nullable String lastSent;
	private long nextConnectAt;
	private boolean warned;

	public DiscordPresence() {
		super(ModuleCategory.MISC, "DiscordPresence", "Shows Jello in your Discord status");
		this.registerSetting(this.showActivity = new BooleanSetting("Show activity", "Menus, singleplayer or multiplayer", true));
		this.registerSetting(this.showServer = new BooleanSetting("Show server", "Server address while in multiplayer", false));
	}

	@Override
	public void onEnable() {
		this.startedAt = System.currentTimeMillis() / 1000L;
		ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
			Thread thread = new Thread(runnable, "Sigma Discord IPC");
			thread.setDaemon(true);
			return thread;
		});
		executor.execute(() -> {
			this.lastSent = null;
			this.nextConnectAt = 0L;
			this.warned = false;
		});
		executor.scheduleWithFixedDelay(this::update, 0L, UPDATE_SECONDS, TimeUnit.SECONDS);
		this.executor = executor;
	}

	@Override
	public void onDisable() {
		ScheduledExecutorService executor = this.executor;
		this.executor = null;
		if (executor != null) {
			// Runs after any update in progress; shutdown() then drops the periodic task.
			executor.execute(this::disconnect);
			executor.shutdown();
		}
	}

	private void update() {
		String state = this.onClientThread(this::describe);
		if (state == null) {
			return;
		}
		DiscordIpc ipc = this.ipc;
		if (ipc == null || !ipc.isOpen()) {
			long now = System.currentTimeMillis();
			if (now < this.nextConnectAt) {
				return;
			}
			this.lastSent = null;
			ipc = this.ipc = DiscordIpc.connect(CLIENT_ID);
			if (ipc == null) {
				this.nextConnectAt = now + RETRY_MS;
				if (!this.warned) {
					this.warned = true;
					this.notifyOnClient(JelloText.t("modtext.discordpresence.notRunning", "Discord isn't running; will keep trying"));
				}
				return;
			}
		}
		if (state.equals(this.lastSent)) {
			return;
		}
		try {
			String error = ipc.setActivity(this.activity(state));
			if (error != null) {
				Client.logger.warn("Discord refused the activity: {}", error);
			}
			this.lastSent = state;
		} catch (IOException e) {
			// Discord restarted or went away; reconnect on the next update.
			this.ipc = null;
			this.nextConnectAt = 0L;
		}
	}

	private void disconnect() {
		DiscordIpc ipc = this.ipc;
		this.ipc = null;
		if (ipc != null) {
			ipc.close();
		}
	}

	/** Client thread. */
	private String describe() {
		if (!this.showActivity.getCurrentValue()) {
			return "Playing Minecraft";
		}
		if (mc.level == null) {
			return "In the menus";
		}
		if (mc.hasSingleplayerServer()) {
			return "Playing singleplayer";
		}
		ServerData server = mc.getCurrentServer();
		if (this.showServer.getCurrentValue() && server != null && server.ip != null && !server.ip.isBlank()) {
			return "Playing on " + server.ip;
		}
		return "Playing multiplayer";
	}

	private JsonObject activity(String state) {
		JsonObject timestamps = new JsonObject();
		timestamps.addProperty("start", this.startedAt);
		JsonObject assets = new JsonObject();
		assets.addProperty("large_image", "jello");
		assets.addProperty("large_text", DETAILS);
		JsonObject activity = new JsonObject();
		activity.addProperty("details", DETAILS);
		activity.addProperty("state", state);
		activity.add("timestamps", timestamps);
		activity.add("assets", assets);
		return activity;
	}

	/** Null when the client thread does not answer in time (shutting down, loading). */
	private <T> @Nullable T onClientThread(Supplier<T> supplier) {
		try {
			return mc.submit(supplier).get(2L, TimeUnit.SECONDS);
		} catch (Exception e) {
			return null;
		}
	}

	private void notifyOnClient(String text) {
		mc.execute(() -> {
			if (Client.getInstance().notificationManager != null) {
				Client.getInstance().notificationManager.send(new Notification("DiscordPresence", text));
			}
		});
	}
}
