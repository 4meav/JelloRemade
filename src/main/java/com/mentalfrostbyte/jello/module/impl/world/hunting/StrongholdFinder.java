package com.mentalfrostbyte.jello.module.impl.world.hunting;

import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Finds the stronghold from your eye of ender throws (Jello 6, lane j6-world). Each eye flies straight towards the
 * nearest stronghold, so each throw gives a line on the map; where the lines cross is the stronghold. Throw once,
 * walk a good way sideways (a few hundred blocks), and throw again. The answer goes to chat with the matching Nether
 * coordinates, and with "Add waypoint" a star waypoint marks it (shown on the map and the HUD). Throws are kept until
 * the module is turned off or you change worlds.
 */
public class StrongholdFinder extends Module {
	private static final int COLOR = 0xFF9B6BFF;
	private static final double MIN_TRAVEL = 2.0;
	/** Lines closer than this many degrees apart cross too vaguely to trust. */
	private static final double MIN_ANGLE = 2.0;

	private record Throw(double x, double z, double dx, double dz) {
	}

	private final BooleanSetting addWaypoint;

	private final Map<Integer, Vec3> flying = new HashMap<>();
	private final Set<Integer> measured = new HashSet<>();
	private final List<Throw> throwsMade = new ArrayList<>();
	private @Nullable UUID waypointId;

	public StrongholdFinder() {
		super(ModuleCategory.WORLD, "StrongholdFinder", "Finds the stronghold from your eye of ender throws");
		this.registerSetting(this.addWaypoint = new BooleanSetting("Add waypoint", "Mark the stronghold with a waypoint", true));
	}

	@Override
	public void onEnable() {
		WorldActions.chat(this.getName(), JelloText.t("modtext.strongholdfinder.start", "throw an eye of ender, walk a few hundred blocks sideways, then throw another"));
	}

	@Override
	public void onDisable() {
		this.reset();
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		this.reset();
	}

	private void reset() {
		this.flying.clear();
		this.measured.clear();
		this.throwsMade.clear();
		this.waypointId = null;
	}

	@EventTarget
	public void onUpdate(EventUpdate event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (player == null || level == null) {
			return;
		}
		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof EyeOfEnder eye) || player.distanceToSqr(eye) > 64.0 * 64.0) {
				continue;
			}
			if (this.measured.contains(eye.getId())) {
				continue;
			}
			Vec3 start = this.flying.get(eye.getId());
			if (start == null) {
				this.flying.put(eye.getId(), eye.position());
				continue;
			}
			double dx = eye.getX() - start.x;
			double dz = eye.getZ() - start.z;
			double travel = Math.sqrt(dx * dx + dz * dz);
			if (travel < MIN_TRAVEL) {
				continue;
			}
			this.flying.remove(eye.getId());
			this.measured.add(eye.getId());
			this.addThrow(level, new Throw(start.x, start.z, dx / travel, dz / travel));
		}
		this.flying.keySet().removeIf(id -> level.getEntity(id) == null);
		this.measured.removeIf(id -> level.getEntity(id) == null);
	}

	private void addThrow(ClientLevel level, Throw added) {
		this.throwsMade.add(added);
		double angle = Math.toDegrees(Math.atan2(-added.dx(), added.dz()));
		WorldActions.chat(this.getName(), JelloText.t("modtext.strongholdfinder.throw", "throw {0} from {1}, {2} heading {3}°", this.throwsMade.size(), Math.round(added.x()), Math.round(added.z()), Math.round(angle)));
		if (this.throwsMade.size() < 2) {
			return;
		}
		if (!this.spreadEnough()) {
			WorldActions.chat(this.getName(), JelloText.t("modtext.strongholdfinder.sameWay", "the throws point almost the same way; walk further sideways and throw again"));
			return;
		}
		double[] point = this.intersect();
		if (point == null) {
			return;
		}
		int x = (int) Math.round(point[0]);
		int z = (int) Math.round(point[1]);
		LocalPlayer player = mc.player;
		double distance = Math.sqrt(Math.pow(x - player.getX(), 2) + Math.pow(z - player.getZ(), 2));
		WorldActions.chat(this.getName(), JelloText.t("modtext.strongholdfinder.near", "stronghold near {0}, {1} (Nether {2}, {3}), {4} blocks away", x, z, Math.floorDiv(x, 8), Math.floorDiv(z, 8), Math.round(distance)));
		if (this.addWaypoint.getCurrentValue() && level.dimension() == Level.OVERWORLD) {
			WaypointStore store = WaypointStore.current();
			if (this.waypointId != null) {
				store.remove(this.waypointId);
			}
			Waypoint waypoint = new Waypoint(UUID.randomUUID(), "Stronghold", new BlockPos(x, 30, z), false, level.dimension(),
					COLOR, WaypointIcons.STAR, Waypoint.Type.MANUAL, true);
			store.add(waypoint);
			this.waypointId = waypoint.id();
		}
	}

	/** Some pair of throws is at least {@link #MIN_ANGLE} apart. */
	private boolean spreadEnough() {
		double minCos = Math.cos(Math.toRadians(MIN_ANGLE));
		for (int i = 0; i < this.throwsMade.size(); i++) {
			for (int j = i + 1; j < this.throwsMade.size(); j++) {
				Throw a = this.throwsMade.get(i);
				Throw b = this.throwsMade.get(j);
				if (Math.abs(a.dx() * b.dx() + a.dz() * b.dz()) < minCos) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * The point closest to every throw's line (least squares): solves sum(I - d d^T) p = sum(I - d d^T) o over the
	 * throws, where o is where the eye started and d its direction.
	 */
	private double @Nullable [] intersect() {
		double a11 = 0;
		double a12 = 0;
		double a22 = 0;
		double b1 = 0;
		double b2 = 0;
		for (Throw t : this.throwsMade) {
			double m11 = 1 - t.dx() * t.dx();
			double m12 = -t.dx() * t.dz();
			double m22 = 1 - t.dz() * t.dz();
			a11 += m11;
			a12 += m12;
			a22 += m22;
			b1 += m11 * t.x() + m12 * t.z();
			b2 += m12 * t.x() + m22 * t.z();
		}
		double det = a11 * a22 - a12 * a12;
		if (Math.abs(det) < 1.0E-9) {
			return null;
		}
		return new double[]{(b1 * a22 - b2 * a12) / det, (a11 * b2 - a12 * b1) / det};
	}
}
