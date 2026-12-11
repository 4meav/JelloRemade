package com.mentalfrostbyte;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fabric client entrypoint. Lane F1 wires this to {@code Client.getInstance().start()}.
 */
public final class SigmaMod implements ClientModInitializer {
	public static final String MOD_ID = "sigma";
	public static final Logger LOGGER = LoggerFactory.getLogger("Sigma");

	@Override
	public void onInitializeClient() {
		LOGGER.info("Sigma skeleton loaded");
	}
}
