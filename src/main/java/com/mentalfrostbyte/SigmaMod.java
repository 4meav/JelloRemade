package com.mentalfrostbyte;

import com.mentalfrostbyte.compat.gl.GuiItemPip;
import com.mentalfrostbyte.jello.hooks.CoreHooks;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.slf4j.LoggerFactory;

/**
 * Fabric client entrypoint: starts {@link Client} and saves it when the game stops.
 */
public final class SigmaMod implements ClientModInitializer {
	public static final String MOD_ID = "sigma";
	public static final Logger LOGGER = LoggerFactory.getLogger("Sigma");

	@Override
	public void onInitializeClient() {
		Client.getInstance().start();
		CoreHooks.register();
		// Fabric's documented point: GuiRenderer reads the registry while GameRenderer is being constructed.
		GuiItemPip.register();
		ClientLifecycleEvents.CLIENT_STOPPING.register(minecraft -> Client.getInstance().shutdown());
		if (Boolean.getBoolean("sigma.mixin.audit")) {
			// Development check (-Dsigma.mixin.audit=true): loads every mixin target now, so an injection that no
			// longer matches fails at startup instead of when the class is first used.
			ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> {
				MixinEnvironment.getCurrentEnvironment().audit();
				LOGGER.info("Mixin audit finished");
			});
		}
		LOGGER.info("Sigma {} loaded", Client.FULL_VERSION);
	}
}
