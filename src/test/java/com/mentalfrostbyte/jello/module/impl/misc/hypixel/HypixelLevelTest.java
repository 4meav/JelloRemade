package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HypixelLevelTest {
	@Test
	void levelFromExperience() {
		assertEquals(1, HypixelLevel.fromExperience(0));
		assertEquals(1, HypixelLevel.fromExperience(9999));
		assertEquals(2, HypixelLevel.fromExperience(10000));
		assertEquals(3, HypixelLevel.fromExperience(30000));
		assertEquals(1, HypixelLevel.fromExperience(-5));
	}

	@Test
	void parsesPlayerResponse() {
		assertEquals(2, HypixelLevel.parse("{\"success\":true,\"player\":{\"networkExp\":10000.0}}"));
		assertEquals(1, HypixelLevel.parse("{\"success\":true,\"player\":{}}"));
		assertEquals(-1, HypixelLevel.parse("{\"success\":true,\"player\":null}"));
		assertEquals(-1, HypixelLevel.parse("not json"));
	}
}
