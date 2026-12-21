package com.mentalfrostbyte.jello.waypoint.impl;

import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.Chunk;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class MapTilesTest {
	@BeforeAll
	static void bootstrap() {
		MinecraftBootstrap.init();
	}

	private static int pixel(Chunk image, int row, int col) {
		int at = (row * image.field30544 + col) * 3;
		return (image.field30546.get(at) & 0xFF) << 16 | (image.field30546.get(at + 1) & 0xFF) << 8 | image.field30546.get(at + 2) & 0xFF;
	}

	@Test
	void imageKeepsTheOldLayout() {
		MapTiles tiles = new MapTiles();
		byte[] rgb = new byte[768];
		// local (x=3, z=5) -> index (3 * 16 + 5) * 3, as upstream method30005 wrote it
		int i = (3 * 16 + 5) * 3;
		rgb[i] = 0x12;
		rgb[i + 1] = 0x34;
		rgb[i + 2] = 0x56;
		ChunkPos centre = new ChunkPos(10, -4);
		tiles.putTile(Level.OVERWORLD, 10 - 2, -4 + 1, rgb);

		Chunk image = tiles.image(Level.OVERWORLD, centre, 4);
		assertEquals(64, image.field30544);
		assertEquals(64, image.field30545);
		assertEquals(64 * 64 * 3, image.field30546.remaining());
		// chunk offset x=-2 is image chunk-row 0, z=+1 is chunk-column 3: rows run along X, columns along Z
		assertEquals(0x123456, pixel(image, 3, 3 * 16 + 5));
		assertEquals(0, pixel(image, 3, 3 * 16 + 4));
		assertEquals(MapTiles.UNSAMPLED & 0xFFFFFF, pixel(image, 20, 20));
		assertEquals(MapTiles.UNSAMPLED & 0xFFFFFF, pixel(tiles.image(Level.NETHER, centre, 4), 3, 3 * 16 + 5));
	}

	@Test
	void theLeastRecentlyUsedTileGoesFirst() {
		MapTiles tiles = new MapTiles();
		byte[] rgb = new byte[768];
		for (int i = 0; i < MapTiles.MAX_TILES; i++) {
			tiles.putTile(Level.OVERWORLD, i % 200, i / 200, rgb);
		}
		// reading chunk 0 makes chunk 1 the least recently used; storing chunk 0 again changes nothing
		assertNotNull(tiles.tile(Level.OVERWORLD, ChunkPos.pack(0, 0)));
		tiles.putTile(Level.OVERWORLD, 0, 0, rgb);
		tiles.putTile(Level.OVERWORLD, -5, -5, rgb);
		assertNull(tiles.tile(Level.OVERWORLD, ChunkPos.pack(1, 0)));
		assertNotNull(tiles.tile(Level.OVERWORLD, ChunkPos.pack(0, 0)));
		assertNotNull(tiles.tile(Level.OVERWORLD, ChunkPos.pack(2, 0)));
		assertNotNull(tiles.tile(Level.OVERWORLD, ChunkPos.pack(-5, -5)));
		tiles.putTile(Level.OVERWORLD, -6, -6, rgb);
		assertNull(tiles.tile(Level.OVERWORLD, ChunkPos.pack(3, 0)));
	}
}
