package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.Chunk;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.RouteOverlay;
import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.pathing.impl.SigmaPathingService;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.waypoint.impl.AutoWaypoints;
import com.mentalfrostbyte.jello.waypoint.impl.JsonWaypointStore;
import com.mentalfrostbyte.jello.waypoint.impl.MapTiles;
import com.mentalfrostbyte.jello.waypoint.impl.WorldKeys;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.IOException;
import java.nio.file.Path;

import java.util.List;

/**
 * Waypoints and the Jello map's chunk cache (lane W1 in Phase 1). Waypoints now live in {@link WaypointStore} (C6);
 * this facade keeps the upstream entry points on top of it.
 * <p>Renamed: {@code getWaypoints()} returns {@link Waypoint} (was the GUI class {@code Waypoint2}),
 * {@code method29990} → {@link #addWaypoint}, {@code method29993} → {@link #removeWaypoint},
 * {@code method29991} → {@link #saveWaypoints}, {@code method29998} → {@link #getWorldKey},
 * {@code method29999} → {@link #getMapsDirectory}.
 * <p>Lane W1: {@link #init()} installs the pathing service; {@link #onLoadWorld} switches in the world's
 * {@link JsonWaypointStore}; the map chunk images (upstream {@code field36372..field36376}, {@code method29996..30005},
 * once {@code .jmap} files under {@code jello/maps/<key>/}) are now kept in memory by {@link MapTiles}.
 */
public class WaypointsManager extends Manager {
	private SigmaPathingService pathing;
	private final MapTiles mapTiles = new MapTiles();
	/** Lane UX's route draws the planned path; in Jello Baritone's own path and goal lines are then hidden. */
	private boolean routeInstalled;

	/** Installs the pathing service (Baritone or guide mode) as {@code PathingService.get()}. Never throws. */
	@Override
	public void init() {
		super.init();
		try {
			// Jello AI starts first: the pathing service routes to it (b5 AI plan 5).
			com.mentalfrostbyte.jello.ai.jobs.JelloAiStartup.start(FabricLoader.getInstance().getGameDir().resolve("sigma5"));
		} catch (RuntimeException | LinkageError e) {
			Client.logger.error("Jello AI failed to start", e);
		}
		try {
			this.pathing = new SigmaPathingService(FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("pathing.json"));
			this.pathing.init();
			com.mentalfrostbyte.jello.pathing.hud.PathingHud.register(this.pathing);
			// Lane UX's route on the map and in the world: Baritone's planned path (CR-W1-4) instead of the straight line.
			RouteOverlay.install(() -> PathingService.get().currentPath());
			this.routeInstalled = true;
			EventBus.register(new AutoWaypoints(this.pathing.config(), this.pathing));
			com.mentalfrostbyte.jello.pathing.dev.PathingDevHarness.installIfRequested();
		} catch (RuntimeException | LinkageError e) {
			Client.logger.error("Pathing failed to start", e);
		}
	}

	/** W1's service, for the Waypoints module and the path renderer; null only if it failed to start. */
	public SigmaPathingService getPathing() {
		return this.pathing;
	}

	public List<Waypoint> getWaypoints() {
		return WaypointStore.current().all();
	}

	public void addWaypoint(Waypoint waypoint) {
		WaypointStore.current().add(waypoint);
		this.saveWaypoints();
	}

	public void removeWaypoint(Waypoint waypoint) {
		WaypointStore.current().remove(waypoint.id());
	}

	/** The store saves on every change; this forces a write (upstream {@code method29991}). */
	public void saveWaypoints() {
		if (WaypointStore.current() instanceof JsonWaypointStore store) {
			store.save();
		}
	}

	/** Join or dimension change: switch to this server's or world's store when the world key changed. */
	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		String key = this.getWorldKey();
		boolean newWorld = !(WaypointStore.current() instanceof JsonWaypointStore store) || !store.worldKey().equals(key);
		this.mapTiles.reset(newWorld);
		if (newWorld) {
			Path game = FabricLoader.getInstance().getGameDir();
			try {
				WaypointStore.setCurrent(JsonWaypointStore.open(game.resolve("sigma5").resolve("waypoints"), game.resolve("jello").resolve("maps"), key));
			} catch (RuntimeException e) {
				Client.logger.error("Could not open the waypoint store for {}", key, e);
			}
		}
	}

	/**
	 * Upstream {@code method29998}: {@code "server/<ip>"} (with {@code /} replaced by {@code :}) on a server,
	 * {@code "local/<save folder>"} in singleplayer (the world's name until beta 5; see {@link WorldKeys#local}),
	 * {@code "local/local"} otherwise.
	 */
	public String getWorldKey() {
		IntegratedServer integrated = MinecraftUtil.mc.getSingleplayerServer();
		if (integrated != null) {
			Path save = integrated.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
			return WorldKeys.local(FabricLoader.getInstance().getGameDir(), save, integrated.getWorldData().getLevelName(),
					WaypointsManager::levelName);
		}
		if (MinecraftUtil.mc.getCurrentServer() != null) {
			return "server/" + MinecraftUtil.mc.getCurrentServer().ip.replace("/", ":");
		}
		return "local/local";
	}

	/** The name in a save folder's {@code level.dat}, or null when it can't be read. */
	private static @Nullable String levelName(Path save) {
		try {
			CompoundTag root = NbtIo.readCompressed(save.resolve("level.dat"), NbtAccounter.defaultQuota());
			return root.getCompoundOrEmpty("Data").getStringOr("LevelName", "");
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	/** Upstream {@code method29999}: {@code jello/maps/<world key>}, relative to the game directory. */
	public String getMapsDirectory() {
		return "jello/maps/" + this.getWorldKey();
	}

	/** Upstream {@code onTick}: samples newly loaded chunks into the map (client thread, a few per tick). */
	@EventTarget
	public void onTick(EventUpdate event) {
		this.mapTiles.tick(MinecraftUtil.mc);
		if (this.pathing != null) {
			// Draw the planned path once: Sigma's route in Jello, Baritone's own lines otherwise. Runtime only, never saved.
			this.pathing.setOwnRendering(this.routeInstalled && Client.getInstance().clientMode.isJello());
		}
	}

	/**
	 * Upstream {@code method30003}: a {@code 16 * sizeChunks} pixel RGB image of the chunks around {@code centre} in
	 * the current dimension, laid out as before (rows along X, columns along Z; {@code sizeChunks} even). Chunks not
	 * seen this session are {@link MapTiles#UNSAMPLED}. Null only when no world is loaded.
	 */
	public @Nullable Chunk getMapImage(ChunkPos centre, int sizeChunks) {
		if (MinecraftUtil.mc.level == null) {
			return null;
		}
		return this.mapTiles.image(MinecraftUtil.mc.level.dimension(), centre, sizeChunks);
	}

	/**
	 * Bumped whenever a chunk image is added or replaced, or the world changes. {@link #getMapImage} returns a snapshot:
	 * fetch again when this differs from the value at the last fetch.
	 */
	public int getMapRevision() {
		return this.mapTiles.revision();
	}

	/**
	 * Lane W2: chunks whose map image changed after revision {@code since}, into {@code out}; -1 when a whole image
	 * must be fetched instead. See {@link MapTiles#changesSince}.
	 */
	public int getMapChangesSince(int since, long[] out) {
		return this.mapTiles.changesSince(since, out);
	}

	/** Lane W2: one chunk's map image in the current dimension (16x16 RGB, rows along X), or null if not sampled. */
	public byte @Nullable [] getMapChunk(long chunkKey) {
		if (MinecraftUtil.mc.level == null) {
			return null;
		}
		return this.mapTiles.tile(MinecraftUtil.mc.level.dimension(), chunkKey);
	}

	/**
	 * Lane W2: the chunk images of a {@link #getMapImage} window, for {@link MapTiles#assemble} on another thread.
	 * False when no world is loaded.
	 */
	public boolean collectMapWindow(ChunkPos centre, int sizeChunks, byte[][] out) {
		if (MinecraftUtil.mc.level == null) {
			return false;
		}
		this.mapTiles.collect(MinecraftUtil.mc.level.dimension(), centre, sizeChunks, out);
		return true;
	}

	/** Samples the loaded chunks again over the next ticks (after terrain changed). */
	public void refreshMap() {
		this.mapTiles.refresh();
	}

	/**
	 * Upstream {@code getWaypointHeight(BlockPos, boolean)}. Despite the name it returns the map colour (opaque ARGB) of
	 * the surface block at {@code pos}; {@code shadeEdges} also shades chunk-edge rows. See {@link MapTiles#sampleColor}.
	 */
	public int getWaypointHeight(BlockPos pos, boolean shadeEdges) {
		if (MinecraftUtil.mc.level == null) {
			return MapTiles.UNSAMPLED;
		}
		return MapTiles.sampleColor(MinecraftUtil.mc.level, pos, shadeEdges);
	}
}
