package com.mentalfrostbyte;

import com.mentalfrostbyte.jello.gui.loading.StartupFonts;
import com.mentalfrostbyte.jello.hooks.CoreHooks;
import com.mentalfrostbyte.jello.managers.ModuleClassPreload;
import com.mentalfrostbyte.jello.managers.dev.StartupProbe;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.ui6.Ui6;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.MixinEnvironment;
import team.sdhq.eventBus.EventBus;
import org.slf4j.LoggerFactory;

/**
 * Fabric client entrypoint: starts {@link Client} and saves it when the game stops.
 */
public final class SigmaMod implements ClientModInitializer {
	public static final String MOD_ID = "sigma";
	public static final Logger LOGGER = LoggerFactory.getLogger("Sigma");

	@Override
	public void onInitializeClient() {
		StartupProbe.mark("SigmaMod entry");
		StartupProbe.register();
		// The Slick fonts' atlases are built on background threads while Minecraft starts; the textures are made later,
		// on this thread, when ResourceRegistry loads.
		StartupFonts.start();
		Client.getInstance().start();
		StartupProbe.mark("Client.start");
		CoreHooks.register();
		StartupProbe.mark("CoreHooks.register");
		Ui6.init();
		StartupProbe.mark("Ui6.init");
		com.mentalfrostbyte.jello.atlas.hud.AtlasHudEntry.init();
		StartupProbe.mark("AtlasHudEntry.init");
		com.mentalfrostbyte.jello.atlas.Atlas.init();
		StartupProbe.mark("Atlas.init");
		com.mentalfrostbyte.jello.studio.StudioEntry.init();
		StartupProbe.mark("StudioEntry.init");
		NetworkEntry.init();
		StartupProbe.mark("NetworkEntry.init");
		// Plugins: read their metadata now (no plugin code runs); they start when a mode is picked.
		EventBus.setErrorHandler(PluginManager::reportListenerError);
		PluginManager.discover();
		StartupProbe.mark("PluginManager.discover");
		// The module classes load in the background now, so picking a mode doesn't load them one by one.
		ModuleClassPreload.start();
		ClientLifecycleEvents.CLIENT_STOPPING.register(minecraft -> {
			PluginManager.shutdown();
			Client.getInstance().shutdown();
		});
		if (Boolean.getBoolean("sigma.mixin.audit")) {
			// Development check (-Dsigma.mixin.audit=true): loads every mixin target now, so an injection that no
			// longer matches fails at startup instead of when the class is first used.
			ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> {
				MixinEnvironment.getCurrentEnvironment().audit();
				LOGGER.info("Mixin audit finished");
			});
		}
		LOGGER.info("Jello {} loaded", Client.FULL_VERSION);
	}
}
