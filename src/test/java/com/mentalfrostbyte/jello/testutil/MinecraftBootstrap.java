package com.mentalfrostbyte.jello.testutil;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

/** Registries for tests that touch {@code Level}, {@code BlockPos} codecs or blocks. Idempotent. */
public final class MinecraftBootstrap {
	private MinecraftBootstrap() {
	}

	public static void init() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}
}
