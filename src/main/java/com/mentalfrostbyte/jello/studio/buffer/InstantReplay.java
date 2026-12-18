package com.mentalfrostbyte.jello.studio.buffer;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayFile;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayPlayback;
import com.mentalfrostbyte.jello.studio.StudioEntry;
import com.mentalfrostbyte.jello.studio.StudioPaths;
import com.mentalfrostbyte.jello.studio.StudioPrefs;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mojang.blaze3d.platform.NativeImage;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.BundleDelimiterPacket;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Instant replay: the last N seconds of the connection, kept in memory and written out as an ordinary {@code .sreplay}
 * when the player asks for them. Frames arrive on the Netty thread ({@link #record}); everything that leaves the window
 * is folded into {@link PlayState}, so the saved file starts with the world as it was N seconds ago and then plays the
 * window at its real timing.
 * <p>
 * It only runs in a Jello mode ({@link StudioEntry#active()}) with the buffer setting on. A connection is only picked up from
 * its configuration phase, the same rule the recorder has: turning the buffer on mid-session starts at the next join.
 */
public final class InstantReplay {
	/** Recording of equipment, so the avatar holds what the player held: {@code byte slot, ItemStack}. */
	public static final int TYPE_EQUIP = 4;
	private static final long MAX_BYTES = 600L * 1024L * 1024L;
	private static final long THUMB_EVERY_MS = 5_000L;
	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
		Thread thread = new Thread(r, "Jello-InstantReplay");
		thread.setDaemon(true);
		return thread;
	});

	private static final Object LOCK = new Object();
	private static final List<byte[]> config = new ArrayList<>();
	private static final Deque<Frame> window = new ArrayDeque<>();
	private static final PlayState state = new PlayState();
	private static final Deque<Thumb> thumbs = new ArrayDeque<>();

	private static @Nullable Channel channel;
	private static boolean sawPlay;
	private static long windowBytes;
	private static long configBytes;
	/** Buffer time: it stands still while the buffer is paused. */
	private static long clockBase;
	private static long clockAnchor = System.nanoTime();
	private static boolean paused = true;
	private static long startClock;
	private static boolean evictingBundle;

	private static long lastThumbClock = Long.MIN_VALUE / 2;
	private static final ItemStack[] equipment = new ItemStack[EquipmentSlot.values().length];
	private static @Nullable String sessionServer;
	private static @Nullable UUID sessionPlayer;
	private static @Nullable String sessionPlayerName;
	private static volatile boolean saving;

	private InstantReplay() {
	}

	private record Frame(long at, int type, byte[] data, PlayState.@Nullable Op op, boolean delimiter) {
	}

	/** A small frame of the buffered game, for the filmstrip and the poster. */
	public record Thumb(long at, BufferedImage image) {
	}

	/** A saved clip, for the toast. */
	public record Saved(Path file, String title, int durationMs, long bytes, @Nullable BufferedImage thumb) {
	}

	/** Called on the main thread when a save finished (or failed). */
	public interface SaveListener {
		void done(@Nullable Saved saved, @Nullable String error);
	}

	// ---- Netty thread ----

	public static boolean wants(Channel candidate, ProtocolInfo<?> protocol) {
		if (protocol.flow() != PacketFlow.CLIENTBOUND || candidate instanceof EmbeddedChannel) {
			return false;
		}
		ConnectionProtocol id = protocol.id();
		if (id != ConnectionProtocol.CONFIGURATION && id != ConnectionProtocol.PLAY) {
			return false;
		}
		if (!StudioEntry.active() || !StudioPrefs.get().buffer) {
			return false;
		}
		synchronized (LOCK) {
			return candidate == channel || id == ConnectionProtocol.CONFIGURATION;
		}
	}

	public static void record(Channel candidate, ProtocolInfo<?> protocol, byte[] frame, Object packet) {
		boolean configuration = protocol.id() == ConnectionProtocol.CONFIGURATION;
		// Decided outside the lock: it only reads the packet.
		PlayState.Op op = configuration ? null : PlayState.classify(packet, frame);
		synchronized (LOCK) {
			if (candidate != channel || configuration && sawPlay) {
				if (!configuration) {
					return;
				}
				reset();
				channel = candidate;
			}
			if (configuration) {
				config.add(frame);
				configBytes += frame.length;
				return;
			}
			if (!sawPlay) {
				sawPlay = true;
				startClock = clock();
			}
			window.addLast(new Frame(clock(), ReplayFile.TYPE_PLAY, frame, op, packet instanceof BundleDelimiterPacket<?>));
			windowBytes += frame.length;
			evict();
		}
	}

	public static void channelClosed(Channel closed) {
		synchronized (LOCK) {
			if (closed == channel) {
				// Kept, so the last seconds before a kick can still be saved; only the clock stops.
				setPaused(true);
			}
		}
	}

	// ---- buffer ----

	private static void reset() {
		config.clear();
		window.clear();
		state.clear();
		thumbs.clear();
		windowBytes = 0L;
		configBytes = 0L;
		sawPlay = false;
		evictingBundle = false;
		lastThumbClock = Long.MIN_VALUE / 2;
		java.util.Arrays.fill(equipment, null);
	}

	private static long clock() {
		return paused ? clockBase : clockBase + (System.nanoTime() - clockAnchor) / 1_000_000L;
	}

	private static void setPaused(boolean value) {
		if (value != paused) {
			clockBase = clock();
			clockAnchor = System.nanoTime();
			paused = value;
		}
	}

	private static long windowMs() {
		return StudioPrefs.get().bufferSeconds * 1000L;
	}

	/** Folds what left the window into the state; a bundle leaves whole. */
	private static void evict() {
		long limit = clock() - windowMs();
		while (!window.isEmpty()) {
			Frame first = window.peekFirst();
			if (!evictingBundle && first.at() >= limit && windowBytes + configBytes + state.bytes() <= MAX_BYTES) {
				break;
			}
			window.removeFirst();
			windowBytes -= first.data().length;
			if (first.delimiter()) {
				evictingBundle = !evictingBundle;
			} else if (first.op() != null) {
				state.apply(first.op(), first.data());
			}
		}
		while (!thumbs.isEmpty() && thumbs.peekFirst().at() < limit - THUMB_EVERY_MS) {
			thumbs.removeFirst();
		}
	}

	/** Forgets everything buffered (the setting was turned off). */
	public static void clear() {
		synchronized (LOCK) {
			reset();
			channel = null;
		}
	}

	// ---- main thread ----

	public static void tick(Minecraft mc) {
		if (!StudioEntry.active()) {
			return;
		}
		if (!StudioPrefs.get().buffer) {
			synchronized (LOCK) {
				if (channel != null) {
					reset();
					channel = null;
				}
			}
			return;
		}
		LocalPlayer player = mc.player;
		boolean live = mc.level != null && player != null && !ReplayPlayback.isActive();
		boolean stop = !live || StudioPrefs.get().pauseInMenus && inMenu(mc.gui.screen());
		synchronized (LOCK) {
			if (!sawPlay) {
				return;
			}
			setPaused(stop);
			if (live) {
				rememberSession(mc);
				if (!stop) {
					sample(mc, player);
				}
			}
			evict();
		}
		if (live && !stop && mc.gui.screen() == null) {
			thumbnail(mc);
		}
	}

	private static boolean inMenu(@Nullable Screen screen) {
		return screen != null && !(screen instanceof ChatScreen) && !(screen instanceof AbstractContainerScreen<?>);
	}

	private static void rememberSession(Minecraft mc) {
		IntegratedServer integrated = mc.getSingleplayerServer();
		ServerData server = mc.getCurrentServer();
		if (integrated != null) {
			sessionServer = integrated.getWorldData().getLevelName();
		} else if (server != null) {
			sessionServer = server.ip;
		}
		sessionPlayer = mc.getUser().getProfileId();
		sessionPlayerName = mc.getUser().getName();
	}

	private static void sample(Minecraft mc, LocalPlayer player) {
		long now = clock();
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
		add(new Frame(now, ReplayFile.TYPE_PLAYER, bytes.toByteArray(), new PlayState.Op(PlayState.Kind.PLAYER_SAMPLE, null, null), false));
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			ItemStack held = player.getItemBySlot(slot);
			ItemStack old = equipment[slot.ordinal()];
			if (old != null ? ItemStack.matches(old, held) : held.isEmpty()) {
				continue;
			}
			equipment[slot.ordinal()] = held.copy();
			ByteBuf raw = Unpooled.buffer();
			try {
				RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(raw, player.registryAccess());
				buf.writeByte(slot.ordinal());
				ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, held);
				byte[] data = new byte[raw.readableBytes()];
				raw.readBytes(data);
				add(new Frame(now, TYPE_EQUIP, data, new PlayState.Op(PlayState.Kind.EQUIP_SAMPLE, slot.ordinal(), null), false));
			} catch (RuntimeException e) {
				Client.logger.warn("Studio: cannot record the held item", e);
			} finally {
				raw.release();
			}
		}
	}

	private static void add(Frame frame) {
		window.addLast(frame);
		windowBytes += frame.data().length;
	}

	private static void thumbnail(Minecraft mc) {
		long now;
		synchronized (LOCK) {
			now = clock();
			if (now - lastThumbClock < THUMB_EVERY_MS) {
				return;
			}
			lastThumbClock = now;
		}
		long at = now;
		Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
			WORKER.execute(() -> {
				try (NativeImage owned = image) {
					BufferedImage small = scale(owned, 480, 270);
					synchronized (LOCK) {
						thumbs.addLast(new Thumb(at, small));
					}
				} catch (RuntimeException e) {
					Client.logger.warn("Studio: cannot make a thumbnail", e);
				}
			});
		});
	}

	/** Box-filtered copy of the middle of a captured frame, cropped to the target's aspect. */
	public static BufferedImage scale(NativeImage image, int width, int height) {
		int sw = image.getWidth();
		int sh = image.getHeight();
		double k = Math.min(sw / (double) width, sh / (double) height);
		double left = (sw - width * k) / 2.0;
		double top = (sh - height * k) / 2.0;
		int samples = Math.max(1, Math.min(4, (int) k));
		BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int r = 0;
				int g = 0;
				int b = 0;
				for (int j = 0; j < samples; j++) {
					for (int i = 0; i < samples; i++) {
						int px = Math.min(sw - 1, (int) (left + (x + (i + 0.5) / samples) * k));
						int py = Math.min(sh - 1, (int) (top + (y + (j + 0.5) / samples) * k));
						int argb = image.getPixel(px, py);
						r += argb >> 16 & 0xFF;
						g += argb >> 8 & 0xFF;
						b += argb & 0xFF;
					}
				}
				int n = samples * samples;
				out.setRGB(x, y, r / n << 16 | g / n << 8 | b / n);
			}
		}
		return out;
	}

	// ---- state for the UI ----

	/** Whether there is anything that could be saved. */
	public static boolean hasContent() {
		synchronized (LOCK) {
			return sawPlay && !config.isEmpty();
		}
	}

	/** True while the current connection is being buffered (false after turning the buffer on mid-session). */
	public static boolean isBuffering() {
		synchronized (LOCK) {
			return sawPlay;
		}
	}

	public static boolean isSaving() {
		return saving;
	}

	/** Seconds that a save would keep right now. */
	public static double bufferedSeconds() {
		synchronized (LOCK) {
			if (!sawPlay) {
				return 0.0;
			}
			return Math.max(0L, Math.min(windowMs(), clock() - startClock)) / 1000.0;
		}
	}

	public static long memoryBytes() {
		synchronized (LOCK) {
			return windowBytes + configBytes + state.bytes();
		}
	}

	/** Thumbnails inside the window, each with its age in seconds (oldest first). */
	public static List<Thumb> filmstrip() {
		synchronized (LOCK) {
			long now = clock();
			List<Thumb> out = new ArrayList<>(thumbs.size());
			for (Thumb thumb : thumbs) {
				if (thumb.at() >= now - windowMs()) {
					out.add(new Thumb(now - thumb.at(), thumb.image()));
				}
			}
			return out;
		}
	}

	// ---- save ----

	/** Writes the buffer to a new replay, off-thread. Call on the main thread. */
	public static void save(SaveListener listener) {
		Minecraft mc = Minecraft.getInstance();
		if (saving) {
			return;
		}
		List<byte[]> configCopy;
		List<PlayState.Out> start;
		List<Frame> frames;
		long from;
		long to;
		BufferedImage thumb;
		List<BufferedImage> strip = new ArrayList<>();
		String server;
		UUID player;
		String name;
		synchronized (LOCK) {
			if (!sawPlay || config.isEmpty()) {
				listener.done(null, StudioPrefs.get().buffer ? JelloText.t("studio.replay.nothingBuffered", "Nothing buffered yet: it starts when you join a world") : JelloText.t("studio.replay.off", "Instant replay is off"));
				return;
			}
			evict();
			configCopy = new ArrayList<>(config);
			start = state.emit(ReplayFile.TYPE_PLAY, ReplayFile.TYPE_PLAYER, TYPE_EQUIP);
			frames = new ArrayList<>(window);
			to = clock();
			from = Math.max(startClock, to - windowMs());
			Thumb last = thumbs.peekLast();
			thumb = last == null ? null : last.image();
			for (Thumb t : thumbs) {
				if (t.at() >= from) {
					strip.add(t.image());
				}
			}
			server = sessionServer == null ? "World" : sessionServer;
			player = sessionPlayer == null ? mc.getUser().getProfileId() : sessionPlayer;
			name = sessionPlayerName == null ? mc.getUser().getName() : sessionPlayerName;
		}
		saving = true;
		int duration = (int) Math.max(0L, to - from);
		WORKER.execute(() -> {
			Saved saved = null;
			String error = null;
			try {
				saved = write(configCopy, start, frames, from, duration, thumb, server, player, name);
				writeStrip(Library.idOf(saved.file()), strip);
			} catch (IOException | RuntimeException e) {
				Client.logger.warn("Studio: cannot save the instant replay", e);
				error = JelloText.t("studio.replay.writeFailed", "Could not write the file");
			}
			Saved result = saved;
			String problem = error;
			mc.execute(() -> {
				saving = false;
				listener.done(result, problem);
			});
		});
	}

	/** Up to ten of the thumbnails side by side, evenly over the clip. */
	private static void writeStrip(String id, List<BufferedImage> frames) {
		if (frames.isEmpty()) {
			return;
		}
		int count = Math.min(10, frames.size());
		BufferedImage strip = new BufferedImage(160 * count, 90, BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics2D g = strip.createGraphics();
		g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		for (int i = 0; i < count; i++) {
			g.drawImage(frames.get((int) ((i + 0.5) * frames.size() / count)), 160 * i, 0, 160, 90, null);
		}
		g.dispose();
		try {
			ImageIO.write(strip, "png", Library.stripFor(id).toFile());
		} catch (IOException e) {
			Client.logger.debug("Studio: no preview strip", e);
		}
	}

	private static Saved write(List<byte[]> configCopy, List<PlayState.Out> start, List<Frame> frames, long from, int duration,
							   @Nullable BufferedImage thumb, String server, UUID player, String playerName) throws IOException {
		StudioPaths.ensure();
		String base = server.replaceAll("[^A-Za-z0-9._-]", "_");
		if (base.isEmpty()) {
			base = "World";
		}
		base = base.substring(0, Math.min(40, base.length())) + "-" + LocalDateTime.now().format(STAMP);
		Path file = StudioPaths.replays().resolve(base + ReplayFile.EXTENSION);
		for (int i = 2; Files.exists(file); i++) {
			file = StudioPaths.replays().resolve(base + "-" + i + ReplayFile.EXTENSION);
		}
		ReplayFile.Header header = new ReplayFile.Header(ReplayFile.FORMAT_VERSION,
				SharedConstants.getCurrentVersion().protocolVersion(), 0, 0, System.currentTimeMillis() - duration, player,
				SharedConstants.getCurrentVersion().name(), server, playerName);
		try (ReplayFile.Writer writer = new ReplayFile.Writer(file, header)) {
			for (byte[] data : configCopy) {
				writer.append(0, ReplayFile.TYPE_CONFIG, data);
			}
			for (PlayState.Out out : start) {
				writer.append(0, out.type(), out.data());
			}
			for (Frame frame : frames) {
				writer.append((int) Math.max(0L, frame.at() - from), frame.type(), frame.data());
			}
		}
		long size = Files.size(file);
		String id = Library.idOf(file);
		Library.describe(id, server, duration);
		if (thumb != null) {
			Path poster = Library.posterFor(id);
			Files.createDirectories(poster.getParent());
			ImageIO.write(thumb, "png", poster.toFile());
		}
		return new Saved(file, server, duration, size, thumb);
	}
}
