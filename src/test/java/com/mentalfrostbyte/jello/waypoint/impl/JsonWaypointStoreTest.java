package com.mentalfrostbyte.jello.waypoint.impl;

import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonWaypointStoreTest {
	@BeforeAll
	static void bootstrap() {
		MinecraftBootstrap.init();
	}

	private static final String OLD_FILE = """
			{"waypoints":[{"name":"Base","color":-16711936,"x":120,"z":-340},{"color":-1,"x":-5,"z":9}]}
			""";

	@TempDir
	Path dir;

	private Path legacy(String worldKey) throws IOException {
		Path root = this.dir.resolve("jello/maps");
		Path file = root.resolve(worldKey).resolve("waypoints.json");
		Files.createDirectories(file.getParent());
		Files.writeString(file, OLD_FILE);
		return root;
	}

	@Test
	void importsOldWaypointsOnceAsOverworldXzOnly() throws IOException {
		Path legacyRoot = this.legacy("local/My World");
		Path storeDir = this.dir.resolve("sigma5/waypoints");
		JsonWaypointStore store = JsonWaypointStore.open(storeDir, legacyRoot, "local/My World");

		List<Waypoint> all = store.all();
		assertEquals(2, all.size());
		Waypoint base = all.get(0);
		assertEquals("Base", base.name());
		assertEquals(new BlockPos(120, WaypointStore.LEGACY_Y, -340), base.pos());
		assertFalse(base.yKnown());
		assertEquals(Level.OVERWORLD, base.dim());
		assertEquals(-16711936, base.color());
		assertEquals("Waypoint", all.get(1).name());
		assertTrue(Files.isRegularFile(storeDir.resolve("local_My_World.json")));

		// A second open reads the new file and does not import again, even if the user deleted one.
		store.remove(all.get(1).id());
		JsonWaypointStore reopened = JsonWaypointStore.open(storeDir, legacyRoot, "local/My World");
		assertEquals(1, reopened.all().size());
		assertEquals(base, reopened.all().get(0));
	}

	@Test
	void hostPortKeyFindsSanitizedLegacyDirectory() throws IOException {
		Path legacyRoot = this.legacy("server/play.example.net_25565");
		JsonWaypointStore store = JsonWaypointStore.open(this.dir.resolve("store"), legacyRoot, "server/play.example.net:25565");
		assertEquals(2, store.all().size());
		assertEquals("server - play.example.net:25565", store.contextName());
	}

	@Test
	void roundTripKeepsFieldsLinksAndOrder() {
		Path storeDir = this.dir.resolve("store");
		Path legacyRoot = this.dir.resolve("none");
		JsonWaypointStore store = JsonWaypointStore.open(storeDir, legacyRoot, "local/Test");
		Waypoint home = Waypoint.create("Home", new BlockPos(10, 70, -20), Level.OVERWORLD, 0xFF00FF00, WaypointIcons.HOME, Waypoint.Type.MANUAL);
		Waypoint overworldPortal = Waypoint.create("Portal", new BlockPos(100, 64, 0), Level.OVERWORLD, -1, WaypointIcons.PORTAL, Waypoint.Type.PORTAL);
		Waypoint netherPortal = Waypoint.create("Portal", new BlockPos(12, 64, 0), Level.NETHER, -1, WaypointIcons.PORTAL, Waypoint.Type.PORTAL)
				.withVisible(false);
		store.add(home);
		store.add(overworldPortal);
		store.add(netherPortal);
		store.link(overworldPortal.id(), netherPortal.id());
		store.reorder(List.of(netherPortal.id(), home.id()));

		JsonWaypointStore reopened = JsonWaypointStore.open(storeDir, legacyRoot, "local/Test");
		assertEquals(List.of(netherPortal, home, overworldPortal), reopened.all());
		assertEquals(netherPortal, reopened.linkedPortal(overworldPortal.id()).orElseThrow());
		assertEquals(overworldPortal, reopened.linkedPortal(netherPortal.id()).orElseThrow());
		assertTrue(reopened.createdAt(home.id()) > 0);

		reopened.remove(netherPortal.id());
		assertTrue(reopened.linkedPortal(overworldPortal.id()).isEmpty());
	}

	@Test
	void brokenFileIsKeptAside() throws IOException {
		Path storeDir = this.dir.resolve("store");
		Files.createDirectories(storeDir);
		Files.writeString(storeDir.resolve("local_Broken.json"), "{not json");
		JsonWaypointStore store = JsonWaypointStore.open(storeDir, this.dir.resolve("none"), "local/Broken");
		assertTrue(store.all().isEmpty());
		assertTrue(Files.isRegularFile(storeDir.resolve("local_Broken.json.broken")));
	}

	@Test
	void worldKeyFileNames() {
		assertEquals("server_play.example.net_25565", WorldKeys.fileName("server/play.example.net:25565"));
		assertEquals("local_My_World", WorldKeys.fileName("local/My World"));
		assertEquals(List.of("server/a:1", "server/a_1"), WorldKeys.legacyDirectories("server/a:1"));
		assertEquals(List.of("local/x"), WorldKeys.legacyDirectories("local/x"));
	}
}
