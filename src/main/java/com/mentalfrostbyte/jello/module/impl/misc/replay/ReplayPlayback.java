package com.mentalfrostbyte.jello.module.impl.misc.replay;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.studio.buffer.InstantReplay;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientRegistryLayer;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.telemetry.TelemetryEventSender;
import net.minecraft.client.telemetry.WorldSessionTelemetryManager;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ClientboundStoreCookiePacket;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import net.minecraft.network.protocol.configuration.ClientboundCodeOfConductPacket;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundOpenBookPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerLookAtPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.server.ServerLinks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.EventBus;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Playback: a second, fake connection. The recorded frames are written into an in-memory Netty pipeline that is the
 * vanilla in-memory one (frame passthrough, packet decoder that follows protocol switches, bundle packer) with vanilla's
 * own configuration and play listeners behind it, so the world is rebuilt by exactly the code that built it live. The
 * pipeline swallows everything the client sends. The camera is the local player forced into spectator mode.
 *
 * <p>Time runs in client ticks: each tick delivers the frames up to the next 50 ms of recorded time. The replay speed is
 * the game's tick speed ({@link GameTimer}), so entity interpolation stays smooth at every speed. Pausing stops
 * delivering. Seeking forward delivers frames as fast as the frame budget allows; seeking back restarts the replay and
 * fast-forwards.
 *
 * <p>Everything runs on the client thread, so vanilla's handler "run on the main thread" checks pass inline.
 */
public final class ReplayPlayback {
	public static final float[] SPEEDS = {0.25F, 0.5F, 1.0F, 2.0F, 4.0F};
	private static final int TICK_MS = 50;
	private static final long TICK_BUDGET_NANOS = 40_000_000L;
	private static final long SEEK_BUDGET_NANOS = 20_000_000L;
	private static final int MAX_FAILURES = 25;

	private static volatile @Nullable Session session;
	private static boolean installed;

	private ReplayPlayback() {
	}

	/** Registers the tick and HUD hooks (idempotent). */
	public static synchronized void install() {
		if (installed) {
			return;
		}
		installed = true;
		ClientTickEvents.START_CLIENT_TICK.register(ReplayPlayback::tick);
		EventBus.register(ReplayHud.INSTANCE);
	}

	public static boolean isActive() {
		return session != null;
	}

	public static @Nullable Session current() {
		return session;
	}

	/** Opens a replay. Returns an error message, or null when playback started. Disconnects from any current world. */
	public static @Nullable String start(Path file) {
		return start(file, -1, false);
	}

	/**
	 * Opens a replay for Studio, which drives it (pause, seek) and draws its own controls: no viewer keys or status bar.
	 * Starts paused at {@code atMs}.
	 */
	public static @Nullable String startStudio(Path file, int atMs) {
		String error = start(file, Math.max(0, atMs), true);
		Session s = session;
		if (error == null && s != null) {
			s.paused = true;
		}
		return error;
	}

	/** Stops or resumes the clock (Studio drives it itself). */
	public static void setPaused(boolean paused) {
		Session s = session;
		if (s != null) {
			s.paused = paused;
		}
	}

	private static @Nullable String start(Path file, int seekTarget, boolean studio) {
		install();
		Minecraft mc = Minecraft.getInstance();
		ReplayFile.Reader reader;
		int duration;
		try {
			reader = ReplayFile.Reader.open(file);
			duration = reader.header().durationMs() > 0 ? reader.header().durationMs() : ReplayFile.duration(file);
		} catch (IOException | RuntimeException e) {
			return JelloText.t("modtext.replay.cannotRead", "Cannot read the replay: {0}", e.getMessage());
		}
		int protocol = SharedConstants.getCurrentVersion().protocolVersion();
		if (reader.header().protocolVersion() != protocol) {
			closeQuietly(reader);
			return JelloText.t("modtext.replay.version", "Recorded on {0}, this game is {1}", reader.header().gameVersion(), SharedConstants.getCurrentVersion().name());
		}

		endSession(session, false);
		if (mc.level != null || mc.getConnection() != null) {
			mc.disconnect(new GenericMessageScreen(Component.literal(JelloText.t("modtext.replay.loading", "Loading replay"))), false);
		} else {
			mc.gui.setScreen(new GenericMessageScreen(Component.literal(JelloText.t("modtext.replay.loading", "Loading replay"))));
		}

		Session created = new Session(file, reader, duration);
		created.studio = studio;
		try {
			created.open(mc);
		} catch (RuntimeException e) {
			Client.logger.warn("Replay: cannot start {}", file, e);
			created.close();
			mc.gui.setScreen(null);
			return JelloText.t("modtext.replay.cannotStart", "Cannot start the replay: {0}", e);
		}
		created.seekTarget = seekTarget;
		session = created;
		return null;
	}

	/** Ends the replay and leaves its world, back to the replay list. */
	public static void stop() {
		Session current = session;
		if (current != null) {
			endSession(current, true);
		}
	}

	public static void togglePause() {
		Session s = session;
		if (s != null) {
			s.paused = !s.paused;
		}
	}

	public static void setSpeed(float speed) {
		Session s = session;
		if (s != null) {
			s.speed = speed;
		}
	}

	/** Steps the speed through {@link #SPEEDS}. */
	public static void stepSpeed(int direction) {
		Session s = session;
		if (s == null) {
			return;
		}
		int index = 2;
		for (int i = 0; i < SPEEDS.length; i++) {
			if (SPEEDS[i] == s.speed) {
				index = i;
			}
		}
		s.speed = SPEEDS[Math.max(0, Math.min(SPEEDS.length - 1, index + direction))];
	}

	public static void seekBy(int deltaMs) {
		Session s = session;
		if (s != null) {
			seekTo(s.positionMs() + deltaMs);
		}
	}

	public static void seekTo(int ms) {
		Session s = session;
		if (s == null) {
			return;
		}
		int target = Math.max(0, Math.min(s.durationMs, ms));
		if (target >= s.clockMs) {
			s.seekTarget = target;
			s.finished = false;
		} else {
			// Back in time: the world has to be rebuilt from the start.
			Path file = s.file;
			boolean paused = s.paused;
			String error = start(file, target, s.studio);
			Session restarted = session;
			if (error == null && restarted != null && s.studio) {
				restarted.paused = paused;
			}
			if (error != null) {
				Client.logger.warn("Replay: cannot rewind: {}", error);
			}
		}
	}

	private static void endSession(@Nullable Session s, boolean leaveWorld) {
		if (s == null) {
			return;
		}
		if (session == s) {
			session = null;
		}
		GameTimer.reset();
		s.close();
		if (leaveWorld) {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level != null || mc.getConnection() != null) {
				mc.disconnect(new TitleScreen(), false);
			}
		}
	}

	private static void closeQuietly(ReplayFile.Reader reader) {
		try {
			reader.close();
		} catch (IOException ignored) {
		}
	}

	// ---- packet filter (Connection.channelRead0 mixin) ----

	/**
	 * Called with every packet the replay connection receives. True drops it: the recorder's own position, game mode,
	 * health, open screens and so on belong to the recorded session, not to the person watching it.
	 */
	public static boolean shouldDrop(Connection connection, Packet<?> packet) {
		Session s = session;
		if (s == null || s.connection != connection) {
			return false;
		}
		return s.filter(packet);
	}

	/** True for the replay's local player: the mixin makes it a spectator in every sense (noclip, flying, no HUD bars). */
	public static boolean isCameraPlayer(LocalPlayer player) {
		Session s = session;
		return s != null && player == Minecraft.getInstance().player;
	}

	// ---- tick ----

	private static void tick(Minecraft mc) {
		Session s = session;
		if (s == null) {
			return;
		}
		try {
			s.tick(mc);
		} catch (Throwable t) {
			Client.logger.error("Replay: playback failed", t);
			endSession(s, true);
		}
	}

	public static final class Session {
		private final Path file;
		private final ReplayFile.Header header;
		private final int durationMs;
		private final ReplayFile.Reader reader;
		private ReplayFile.@Nullable Entry pending;
		private boolean eof;
		private @Nullable Connection connection;
		private @Nullable EmbeddedChannel channel;
		private int clockMs;
		private boolean paused;
		private float speed = 1.0F;
		private int seekTarget = -1;
		private boolean finished;
		private boolean joined;
		private int localId = -1;
		private boolean awaitingSpawn = true;
		private int failures;
		private @Nullable ReplayAvatar avatar;
		private boolean hasSample;
		private boolean placed;
		private boolean studio;
		/** Held items from the instant replay's equipment records, by {@link EquipmentSlot} ordinal. */
		private final Map<Integer, byte[]> equipment = new HashMap<>();
		private boolean equipmentChanged;
		private double sx;
		private double sy;
		private double sz;
		private float sYaw;
		private float sPitch;
		private float sHead;
		private int sFlags;

		private Session(Path file, ReplayFile.Reader reader, int durationMs) {
			this.file = file;
			this.reader = reader;
			this.header = reader.header();
			this.durationMs = durationMs;
		}

		public String name() {
			String name = this.file.getFileName().toString();
			return name.endsWith(ReplayFile.EXTENSION) ? name.substring(0, name.length() - ReplayFile.EXTENSION.length()) : name;
		}

		public ReplayFile.Header header() {
			return this.header;
		}

		public int clockMs() {
			return this.clockMs;
		}

		public int durationMs() {
			return this.durationMs;
		}

		public boolean paused() {
			return this.paused;
		}

		public float speed() {
			return this.speed;
		}

		public boolean seeking() {
			return this.seekTarget >= 0;
		}

		public boolean finished() {
			return this.finished;
		}

		public boolean studio() {
			return this.studio;
		}

		public Path file() {
			return this.file;
		}

		/** Where the recording player is at the current time, or null before the first sample. */
		public @Nullable Vec3 playerPosition() {
			return this.hasSample ? new Vec3(this.sx, this.sy, this.sz) : null;
		}

		/** The stand-in for the recording player in the replayed world, or null before its first sample. */
		public @Nullable Entity avatar() {
			ReplayAvatar a = this.avatar;
			return a == null || a.isRemoved() ? null : a;
		}

		/** Replay time the clock has reached (never the seek target). */
		public int reachedMs() {
			return this.clockMs;
		}

		/** Where the replay is heading: the seek target while seeking, else the clock. */
		public int positionMs() {
			return this.seekTarget >= 0 ? this.seekTarget : this.clockMs;
		}

		private void open(Minecraft mc) {
			Connection conn = new Connection(PacketFlow.CLIENTBOUND);
			this.connection = conn;
			// Same wiring as vanilla's in-memory connection (Connection.connectToLocalServer), plus a first handler that
			// swallows whatever the client sends.
			this.channel = new EmbeddedChannel(new ChannelInitializer<Channel>() {
				@Override
				protected void initChannel(Channel ch) {
					ChannelPipeline pipeline = ch.pipeline();
					pipeline.addLast("replay_drop", new Drop());
					Connection.configureInMemoryPipeline(pipeline, PacketFlow.CLIENTBOUND);
					conn.configurePacketHandler(pipeline);
					pipeline.addLast("replay_drop_packets", new DropPackets());
				}
			});

			GameProfile profile = new GameProfile(this.header.playerId(), this.header.playerName());
			ServerData serverData = new ServerData("Replay: " + this.header.server(), "replay.invalid", ServerData.Type.OTHER);
			CommonListenerCookie cookie = new CommonListenerCookie(
					new LevelLoadTracker(),
					profile,
					new WorldSessionTelemetryManager(TelemetryEventSender.DISABLED, false, null, null, UUID.randomUUID()),
					ClientRegistryLayer.createRegistryAccess().compositeAccess(),
					FeatureFlags.DEFAULT_FLAGS,
					null,
					serverData,
					new TitleScreen(),
					new HashMap<>(),
					null,
					Map.of(),
					ServerLinks.EMPTY,
					new HashMap<>(),
					false,
					SuggestionBox.EMPTY);
			conn.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND, new ClientConfigurationPacketListenerImpl(mc, conn, cookie));
			conn.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
		}

		private void close() {
			try {
				this.reader.close();
			} catch (IOException ignored) {
			}
			EmbeddedChannel ch = this.channel;
			this.channel = null;
			if (ch != null) {
				try {
					ch.close();
				} catch (RuntimeException e) {
					Client.logger.debug("Replay: closing the playback channel", e);
				}
			}
			ReplayAvatar a = this.avatar;
			this.avatar = null;
			if (a != null && !a.isRemoved()) {
				a.discard();
			}
		}

		// ---- filtering ----

		private boolean filter(Packet<?> packet) {
			if (packet instanceof BundlePacket<?>) {
				return false;
			}
			if (packet instanceof ClientboundLoginPacket login) {
				this.localId = login.playerId();
				this.awaitingSpawn = true;
				return false;
			}
			if (packet instanceof ClientboundRespawnPacket) {
				this.awaitingSpawn = true;
				return false;
			}
			if (packet instanceof ClientboundPlayerPositionPacket) {
				// The first one places the camera where the recording player was; later ones are corrections for
				// movement the viewer never made.
				if (this.awaitingSpawn) {
					this.awaitingSpawn = false;
					return false;
				}
				return true;
			}
			if (packet instanceof ClientboundSetEntityMotionPacket motion) {
				return motion.id() == this.localId;
			}
			if (packet instanceof ClientboundGameEventPacket event) {
				return event.getEvent() == ClientboundGameEventPacket.CHANGE_GAME_MODE;
			}
			return packet instanceof ClientboundPlayerRotationPacket
					|| packet instanceof ClientboundPlayerLookAtPacket
					|| packet instanceof ClientboundPlayerAbilitiesPacket
					|| packet instanceof ClientboundSetHealthPacket
					|| packet instanceof ClientboundPlayerCombatKillPacket
					|| packet instanceof ClientboundSetCameraPacket
					|| packet instanceof ClientboundOpenScreenPacket
					|| packet instanceof ClientboundOpenBookPacket
					|| packet instanceof ClientboundOpenSignEditorPacket
					|| packet instanceof ClientboundDisconnectPacket
					|| packet instanceof ClientboundResourcePackPushPacket
					|| packet instanceof ClientboundResourcePackPopPacket
					|| packet instanceof ClientboundShowDialogPacket
					|| packet instanceof ClientboundClearDialogPacket
					|| packet instanceof ClientboundTransferPacket
					|| packet instanceof ClientboundStoreCookiePacket
					|| packet instanceof ClientboundCookieRequestPacket
					|| packet instanceof ClientboundCodeOfConductPacket;
		}

		// ---- per tick ----

		private void tick(Minecraft mc) {
			EmbeddedChannel ch = this.channel;
			if (ch == null || !ch.isOpen()) {
				// The connection died (a decode failure disconnects it): leave quietly.
				endSession(this, true);
				return;
			}
			boolean inWorld = mc.level != null && mc.player != null && mc.gameMode != null;
			if (inWorld) {
				this.joined = true;
			} else if (this.joined) {
				// Left through vanilla's pause menu (Disconnect): the replay is over.
				endSession(this, false);
				return;
			}
			if (mc.gui.screen() instanceof DisconnectedScreen) {
				endSession(this, false);
				return;
			}
			if (mc.getConnection() == null && this.connection != null) {
				// Configuration phase: vanilla ticks it through its pending connection, which is not ours.
				this.connection.tick();
			}

			if (this.seekTarget >= 0) {
				if (this.deliver(this.seekTarget, SEEK_BUDGET_NANOS)) {
					this.clockMs = this.seekTarget;
					this.seekTarget = -1;
				}
			} else if (!this.paused && !this.finished) {
				this.clockMs = Math.min(this.durationMs, this.clockMs + TICK_MS);
				this.deliver(this.clockMs, TICK_BUDGET_NANOS);
			}
			if (session != this) {
				// A failure while delivering ended the replay.
				return;
			}
			this.finished = this.eof && this.pending == null && this.seekTarget < 0;
			GameTimer.setSpeed(this.paused || this.seekTarget >= 0 ? 1.0F : this.speed);

			if (inWorld) {
				this.enforceCamera(mc);
				this.moveAvatar(mc);
			}
			ch.runPendingTasks();
		}

		/** Delivers every entry up to {@code limitMs}, as far as the time budget allows. True when it got there. */
		private boolean deliver(int limitMs, long budgetNanos) {
			long end = System.nanoTime() + budgetNanos;
			while (this.channel != null && this.channel.isOpen()) {
				if (this.pending == null) {
					if (this.eof) {
						return true;
					}
					try {
						this.pending = this.reader.next();
					} catch (IOException e) {
						Client.logger.warn("Replay: read error", e);
						this.pending = null;
					}
					if (this.pending == null) {
						this.eof = true;
						return true;
					}
				}
				if (this.pending.timeMs() > limitMs) {
					return true;
				}
				ReplayFile.Entry entry = this.pending;
				this.pending = null;
				this.deliver(entry);
				if (System.nanoTime() > end) {
					return false;
				}
			}
			return true;
		}

		private void deliver(ReplayFile.Entry entry) {
			if (entry.type() == ReplayFile.TYPE_PLAYER) {
				this.sample(entry.data());
				return;
			}
			if (entry.type() == InstantReplay.TYPE_EQUIP) {
				if (entry.data().length > 0) {
					this.equipment.put((int) entry.data()[0], entry.data());
					this.equipmentChanged = true;
				}
				return;
			}
			if (entry.type() != ReplayFile.TYPE_CONFIG && entry.type() != ReplayFile.TYPE_PLAY) {
				// Something a later version records.
				return;
			}
			EmbeddedChannel ch = this.channel;
			if (ch == null) {
				return;
			}
			try {
				ch.writeInbound(Unpooled.wrappedBuffer(entry.data()));
			} catch (Throwable t) {
				this.failures++;
				if (this.failures <= 5) {
					Client.logger.warn("Replay: a packet failed ({} so far)", this.failures, t);
				}
				if (this.failures > MAX_FAILURES) {
					Client.logger.error("Replay: too many broken packets, stopping");
					endSession(this, true);
				}
			}
		}

		private void equip(ReplayAvatar a) {
			for (byte[] data : this.equipment.values()) {
				readEquipment(a, data);
			}
		}

		private void sample(byte[] data) {
			try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
				this.sx = in.readDouble();
				this.sy = in.readDouble();
				this.sz = in.readDouble();
				this.sYaw = in.readFloat();
				this.sPitch = in.readFloat();
				this.sHead = in.readFloat();
				this.sFlags = in.readUnsignedByte();
				this.hasSample = true;
			} catch (IOException ignored) {
				// A short sample is ignored.
			}
		}

		private void enforceCamera(Minecraft mc) {
			MultiPlayerGameMode mode = mc.gameMode;
			LocalPlayer player = mc.player;
			if (mode == null || player == null) {
				return;
			}
			if (mode.getPlayerMode() != GameType.SPECTATOR) {
				mode.setLocalMode(GameType.SPECTATOR);
			}
			player.getAbilities().mayfly = true;
			player.getAbilities().flying = true;
			if (player.isPassenger()) {
				player.stopRiding();
			}
			if (mc.gui.screen() instanceof DeathScreen) {
				mc.gui.setScreen(null);
			}
		}

		private void moveAvatar(Minecraft mc) {
			if (!this.hasSample || mc.level == null) {
				return;
			}
			try {
				if (!this.placed && mc.player != null) {
					// A saved instant replay starts long after joining, so the join position says nothing: start at
					// the recording player.
					this.placed = true;
					mc.player.snapTo(this.sx, this.sy, this.sz, this.sYaw, this.sPitch);
				}
				ReplayAvatar a = this.avatar;
				if (a == null || a.level() != mc.level || a.isRemoved()) {
					a = new ReplayAvatar(mc.level, this.header.playerName(), this.header.playerId());
					a.snapTo(this.sx, this.sy, this.sz, this.sYaw, this.sPitch);
					mc.level.addEntity(a);
					this.avatar = a;
					this.equipmentChanged = true;
				}
				if (this.equipmentChanged) {
					this.equipmentChanged = false;
					this.equip(a);
				}
				a.moveOrInterpolateTo(new Vec3(this.sx, this.sy, this.sz), this.sYaw, this.sPitch);
				a.setYHeadRot(this.sHead);
				a.setYBodyRot(this.sYaw);
				a.setShiftKeyDown((this.sFlags & 1) != 0);
				a.setSprinting((this.sFlags & 2) != 0);
			} catch (RuntimeException e) {
				// The avatar is a nicety: never let it take the replay down.
				Client.logger.warn("Replay: cannot show the recording player", e);
				this.hasSample = false;
			}
		}
	}

	private static void readEquipment(ReplayAvatar avatar, byte[] data) {
		ByteBuf raw = Unpooled.wrappedBuffer(data);
		try {
			RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(raw, avatar.registryAccess());
			int slot = buf.readByte();
			EquipmentSlot[] slots = EquipmentSlot.values();
			if (slot >= 0 && slot < slots.length) {
				avatar.setItemSlot(slots[slot], ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
			}
		} catch (RuntimeException e) {
			Client.logger.debug("Replay: cannot read a held item", e);
		} finally {
			raw.release();
		}
	}

	/** Swallows everything written outbound on the replay channel. */
	/**
	 * Takes the viewer's packets before they are encoded: one the replay's protocol cannot encode (Fabric's channel
	 * registration) would otherwise close the connection. Protocol changes pass through.
	 */
	private static final class DropPackets extends ChannelOutboundHandlerAdapter {
		@Override
		public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
			if (msg instanceof Packet<?>) {
				promise.setSuccess();
			} else {
				ctx.write(msg, promise);
			}
		}
	}

	private static final class Drop extends ChannelOutboundHandlerAdapter {
		@Override
		public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
			ReferenceCountUtil.release(msg);
			promise.setSuccess();
		}
	}
}
