package com.mentalfrostbyte.jello.waypoint.impl;

import com.mentalfrostbyte.jello.pathing.impl.PathingConfig;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoWaypointsTest {
	@BeforeAll
	static void bootstrap() {
		MinecraftBootstrap.init();
	}

	@TempDir
	Path dir;

	@AfterEach
	void restore() {
		WaypointStore.setCurrent(null);
	}

	@Test
	void portalTripsMakeOneLinkedPair() {
		JsonWaypointStore store = JsonWaypointStore.open(this.dir.resolve("store"), this.dir.resolve("none"), "local/T");
		WaypointStore.setCurrent(store);
		AutoWaypoints auto = new AutoWaypoints(new PathingConfig(this.dir.resolve("pathing.json")), null);

		auto.recordPortalPair(Level.OVERWORLD, new BlockPos(100, 64, -40), Level.NETHER, new BlockPos(12, 70, -5));
		// back through the same portals, standing a few blocks off
		auto.recordPortalPair(Level.NETHER, new BlockPos(13, 70, -5), Level.OVERWORLD, new BlockPos(102, 64, -41));
		// the End is never linked
		auto.recordPortalPair(Level.OVERWORLD, new BlockPos(500, 30, 500), Level.END, new BlockPos(100, 49, 0));

		List<Waypoint> portals = store.all().stream().filter(waypoint -> waypoint.type() == Waypoint.Type.PORTAL).toList();
		assertEquals(2, portals.size());
		Waypoint overworld = store.inDimension(Level.OVERWORLD).get(0);
		Waypoint nether = store.inDimension(Level.NETHER).get(0);
		assertEquals(new BlockPos(100, 64, -40), overworld.pos());
		assertEquals("Portal to Nether", overworld.name());
		assertEquals(nether, store.linkedPortal(overworld.id()).orElseThrow());
		assertTrue(store.linkedPortal(nether.id()).isPresent());
	}
}
