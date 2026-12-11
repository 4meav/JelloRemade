package com.mentalfrostbyte.jello.waypoint.impl;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DimensionMathTest {
	@BeforeAll
	static void bootstrap() {
		MinecraftBootstrap.init();
	}

	@Test
	void toNetherFloorsNegativeCoordinates() {
		// Integer division would give 0 and -1 here; floorDiv keeps -1..-8 in the Nether block -1.
		assertEquals(new BlockPos(-1, 64, -2), DimensionMath.toNether(new BlockPos(-1, 64, -9)));
		assertEquals(new BlockPos(-1, 64, -1), DimensionMath.toNether(new BlockPos(-8, 64, -8)));
		assertEquals(new BlockPos(-2, 64, 0), DimensionMath.toNether(new BlockPos(-9, 64, 7)));
		assertEquals(new BlockPos(1, 70, 1), DimensionMath.toNether(new BlockPos(8, 70, 15)));
		assertEquals(new BlockPos(250, 64, -250), DimensionMath.toNether(new BlockPos(2000, 64, -2000)));
	}

	@Test
	void toOverworldMultipliesAndKeepsY() {
		assertEquals(new BlockPos(-16, 40, 800), DimensionMath.toOverworld(new BlockPos(-2, 40, 100)));
	}

	@Test
	void convertOnlyBetweenOverworldAndNether() {
		BlockPos pos = new BlockPos(100, 64, -100);
		assertEquals(Optional.of(pos), DimensionMath.convert(pos, Level.END, Level.END));
		assertEquals(Optional.of(new BlockPos(12, 64, -13)), DimensionMath.convert(pos, Level.OVERWORLD, Level.NETHER));
		assertEquals(Optional.of(new BlockPos(800, 64, -800)), DimensionMath.convert(pos, Level.NETHER, Level.OVERWORLD));
		assertTrue(DimensionMath.convert(pos, Level.OVERWORLD, Level.END).isEmpty());
		assertTrue(DimensionMath.isPortalLinked(Level.NETHER, Level.OVERWORLD));
		assertFalse(DimensionMath.isPortalLinked(Level.END, Level.OVERWORLD));
	}
}
