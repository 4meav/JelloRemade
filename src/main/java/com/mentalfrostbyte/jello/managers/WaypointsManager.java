package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * Waypoints and the Jello map's chunk cache (lane W1 in Phase 1). Waypoints now live in {@link WaypointStore} (C6);
 * this facade keeps the upstream entry points on top of it.
 * <p>Renamed: {@code getWaypoints()} returns {@link Waypoint} (was the GUI class {@code Waypoint2}),
 * {@code method29990} → {@link #addWaypoint}, {@code method29993} → {@link #removeWaypoint},
 * {@code method29991} → {@link #saveWaypoints}, {@code method29998} → {@link #getWorldKey},
 * {@code method29999} → {@link #getMapsDirectory}.
 * <p>TODO(W1): the map chunk cache (upstream {@code field36372..field36376}, {@code method29996/29997},
 * {@code method30000..30005}: Java-serialized {@code Class7927} chunk images under {@code jello/maps/<key>/}),
 * {@code onLoadWorld} (save, then switch store) and {@code onTick} (render new chunks), {@code getWaypointHeight}.
 */
public class WaypointsManager extends Manager {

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

	/** TODO(W1): persist the current store. */
	public void saveWaypoints() {
	}

	/**
	 * Upstream {@code method29998}: {@code "server/<ip>"} (with {@code /} replaced by {@code :}) on a server,
	 * {@code "local/<world name>"} in singleplayer, {@code "local/local"} otherwise.
	 */
	public String getWorldKey() {
		IntegratedServer integrated = MinecraftUtil.mc.getSingleplayerServer();
		if (integrated != null) {
			return "local/" + integrated.getWorldData().getLevelName();
		}
		if (MinecraftUtil.mc.getCurrentServer() != null) {
			return "server/" + MinecraftUtil.mc.getCurrentServer().ip.replace("/", ":");
		}
		return "local/local";
	}

	/** Upstream {@code method29999}: {@code jello/maps/<world key>}, relative to the game directory. */
	public String getMapsDirectory() {
		return "jello/maps/" + this.getWorldKey();
	}

	/** Upstream {@code getWaypointHeight(BlockPos, boolean)}: the surface height to draw a waypoint at. */
	public int getWaypointHeight(BlockPos pos, boolean ignoreLeaves) {
		throw new UnsupportedOperationException("TODO(W1)");
	}
}
