package com.mentalfrostbyte.jello.module.impl.misc.replay;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import io.netty.channel.Channel;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.channel.local.LocalChannel;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.PacketFlow;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/**
 * Passive recorder. The packet decoder mixin ({@code mixin.replay.PacketDecoderMixin}) hands over a copy of every
 * clientbound configuration and play frame right after vanilla decoded it, on the Netty thread; nothing is changed,
 * delayed or dropped. A session starts with the first <i>configuration</i> frame of a connection (that is where the
 * registries and tags the world needs are sent), so a connection that was already in play when the module was
 * enabled is not recorded. The frames are queued to a writer thread, which does all the disk work.
 */
public final class ReplayRecorder {
	/** Past this much queued data the disk cannot keep up: the recording is abandoned rather than the game starved of memory. */
	private static final long MAX_QUEUED_BYTES = 192L * 1024L * 1024L;
	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
	private static final Object STOP = new Object();

	private static volatile boolean armed;
	private static volatile BooleanSupplier notifications = () -> true;
	private static volatile @Nullable Session session;
	private static boolean installed;

	private ReplayRecorder() {
	}

	/** Registers the tick hook that samples the recording player (idempotent). */
	public static synchronized void install() {
		if (installed) {
			return;
		}
		installed = true;
		ClientTickEvents.END_CLIENT_TICK.register(ReplayRecorder::tick);
	}

	public static Path directory() {
		return Client.getInstance().file.toPath().resolve("replays");
	}

	public static void setArmed(boolean value) {
		armed = value;
		if (!value) {
			stop();
		}
	}

	public static void setNotifications(BooleanSupplier value) {
		notifications = value;
	}

	public static boolean isArmed() {
		return armed;
	}

	/** The file being written, or null. */
	public static @Nullable Path currentFile() {
		Session current = session;
		return current == null ? null : current.file;
	}

	/** Recorded time and written-so-far size of the running recording, for the UI; null when not recording. */
	public static @Nullable String status() {
		Session current = session;
		if (current == null || current.dead) {
			return null;
		}
		long ms = (System.nanoTime() - current.startNanos) / 1_000_000L;
		return ReplayTime.format((int) Math.min(Integer.MAX_VALUE, ms)) + " recorded, " + ReplayTime.size(current.bytesIn.get());
	}

	// ---- Netty thread ----

	/** Whether the decoder should hand over its frame. Cheap: it runs for every packet while armed. */
	public static boolean wants(Channel channel, ProtocolInfo<?> protocol) {
		if (!armed || protocol.flow() != PacketFlow.CLIENTBOUND) {
			return false;
		}
		ConnectionProtocol state = protocol.id();
		if (state != ConnectionProtocol.CONFIGURATION && state != ConnectionProtocol.PLAY) {
			return false;
		}
		if (channel instanceof EmbeddedChannel || channel instanceof LocalChannel) {
			// Our own playback connection, and the integrated server.
			return false;
		}
		Session current = session;
		if (current != null && current.channel == channel) {
			return !current.dead;
		}
		// Anything else may only start a session at the configuration phase.
		return state == ConnectionProtocol.CONFIGURATION;
	}

	public static void record(Channel channel, ProtocolInfo<?> protocol, byte[] frame) {
		Session current = session;
		if (current == null || current.channel != channel) {
			current = begin(channel);
			if (current == null) {
				return;
			}
		}
		if (current.dead) {
			return;
		}
		int type = protocol.id() == ConnectionProtocol.CONFIGURATION ? ReplayFile.TYPE_CONFIG : ReplayFile.TYPE_PLAY;
		current.offer(new Item(current.elapsedMs(), type, frame));
	}

	public static void channelClosed(Channel channel) {
		Session current = session;
		if (current != null && current.channel == channel) {
			stop();
		}
	}

	private static synchronized @Nullable Session begin(Channel channel) {
		Session old = session;
		if (old != null) {
			if (old.channel == channel) {
				return old;
			}
			stop();
		}
		Minecraft mc = Minecraft.getInstance();
		String server = serverName(channel.remoteAddress());
		String player = mc.getUser().getName();
		UUID id = mc.getUser().getProfileId();
		long now = System.currentTimeMillis();
		try {
			Files.createDirectories(directory());
			Path file = directory().resolve(sanitize(server) + "-" + LocalDateTime.now().format(STAMP) + ReplayFile.EXTENSION);
			ReplayFile.Header header = new ReplayFile.Header(ReplayFile.FORMAT_VERSION,
					SharedConstants.getCurrentVersion().protocolVersion(), 0, 0, now, id,
					SharedConstants.getCurrentVersion().name(), server, player);
			Session created = new Session(channel, file, new ReplayFile.Writer(file, header));
			session = created;
			created.thread.start();
			if (notifications.getAsBoolean()) {
				notifyUser("Replay", JelloText.t("modtext.replay.recording", "Recording {0}", server));
			}
			return created;
		} catch (IOException | RuntimeException e) {
			Client.logger.warn("Replay: cannot start recording", e);
			return null;
		}
	}

	private static String serverName(@Nullable SocketAddress address) {
		if (address instanceof InetSocketAddress inet) {
			String host = inet.getHostString();
			return inet.getPort() == 25565 ? host : host + "_" + inet.getPort();
		}
		return "server";
	}

	private static String sanitize(String name) {
		String clean = name.replaceAll("[^A-Za-z0-9._-]", "_");
		return clean.isEmpty() ? "server" : clean.substring(0, Math.min(clean.length(), 48));
	}

	/** Ends the running recording (any thread). The writer thread drains its queue and closes the file. */
	public static synchronized void stop() {
		Session current = session;
		session = null;
		if (current != null) {
			current.finish();
		}
	}

	private static void notifyUser(String title, String message) {
		Minecraft.getInstance().execute(() -> {
			if (Client.getInstance().notificationManager != null) {
				Client.getInstance().notificationManager.send(new Notification(title, message));
			}
		});
	}

	// ---- main thread ----

	private static void tick(Minecraft mc) {
		Session current = session;
		if (current == null || current.dead || mc.level == null || ReplayPlayback.isActive()) {
			return;
		}
		LocalPlayer player = mc.player;
		if (player == null || mc.getConnection() == null || !current.playing) {
			return;
		}
		ByteArrayOutputStream bytes = new ByteArrayOutputStream(40);
		try (DataOutputStream out = new DataOutputStream(bytes)) {
			out.writeDouble(player.getX());
			out.writeDouble(player.getY());
			out.writeDouble(player.getZ());
			out.writeFloat(player.getYRot());
			out.writeFloat(player.getXRot());
			out.writeFloat(player.getYHeadRot());
			out.writeByte((player.isShiftKeyDown() ? 1 : 0) | (player.isSprinting() ? 2 : 0));
		} catch (IOException e) {
			return;
		}
		current.offer(new Item(current.elapsedMs(), ReplayFile.TYPE_PLAYER, bytes.toByteArray()));
	}

	private record Item(int timeMs, int type, byte[] data) {
	}

	private static final class Session {
		final Channel channel;
		final Path file;
		final long startNanos = System.nanoTime();
		final LinkedBlockingQueue<Object> queue = new LinkedBlockingQueue<>();
		final AtomicLong queued = new AtomicLong();
		final AtomicLong bytesIn = new AtomicLong();
		final Thread thread;
		volatile boolean dead;
		/** True once a play frame arrived (before that there is no player to sample). */
		volatile boolean playing;
		private final ReplayFile.Writer writer;

		Session(Channel channel, Path file, ReplayFile.Writer writer) {
			this.channel = channel;
			this.file = file;
			this.writer = writer;
			this.thread = new Thread(this::run, "Sigma-ReplayWriter");
			this.thread.setDaemon(true);
		}

		int elapsedMs() {
			return (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - this.startNanos) / 1_000_000L);
		}

		void offer(Item item) {
			if (item.type() == ReplayFile.TYPE_PLAY) {
				this.playing = true;
			}
			if (this.queued.addAndGet(item.data().length) > MAX_QUEUED_BYTES) {
				Client.logger.warn("Replay: the disk cannot keep up, abandoning the recording");
				this.dead = true;
				this.queue.clear();
				this.queued.set(0L);
				this.queue.add(STOP);
				ReplayRecorder.notifyUser("Replay", JelloText.t("modtext.replay.diskSlow", "Recording stopped: disk too slow"));
				return;
			}
			this.bytesIn.addAndGet(item.data().length);
			this.queue.add(item);
		}

		void finish() {
			this.queue.add(STOP);
		}

		private void run() {
			try {
				while (true) {
					Object next = this.queue.poll(1, TimeUnit.SECONDS);
					if (next == null) {
						continue;
					}
					if (next == STOP) {
						break;
					}
					Item item = (Item) next;
					this.queued.addAndGet(-item.data().length);
					this.writer.append(item.timeMs(), item.type(), item.data());
				}
			} catch (IOException | RuntimeException e) {
				Client.logger.warn("Replay: write failed, recording abandoned", e);
				this.dead = true;
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} finally {
				try {
					this.writer.close();
					if (!this.dead && notifications.getAsBoolean()) {
						ReplayRecorder.notifyUser("Replay", JelloText.t("modtext.replay.saved", "Saved {0} to {1}", ReplayTime.format(this.writer.lastTimeMs()), this.file.getFileName()));
					}
				} catch (IOException e) {
					Client.logger.warn("Replay: cannot close {}", this.file, e);
				}
			}
		}
	}
}
