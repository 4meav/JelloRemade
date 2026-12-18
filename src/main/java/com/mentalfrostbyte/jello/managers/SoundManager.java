package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * Sigma's UI sounds. Upstream decoded MP3s with JLayer on a new thread per sound, outside the game's volume settings.
 * The port plays {@code sigma:ui.<name>} (registered in {@code assets/sigma/sounds.json}) through the vanilla sound
 * engine as a UI sound, so the master volume applies. It plays at full volume like upstream: vanilla's two-argument
 * {@code forUI} plays UI sounds at 0.25.
 */
public class SoundManager extends Manager {
	private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Sound");
	public static final List<String> VALID_SOUNDS = List.of("activate", "deactivate", "click", "error", "pop", "connect", "switch", "clicksound");

	public void play(String name) {
		if (!VALID_SOUNDS.contains(name)) {
			LOGGER.warn("Invalid audio file attempted to be played: {}", name);
			return;
		}
		SoundEvent event = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("sigma", "ui." + name));
		MinecraftUtil.mc.getSoundManager().play(SoundCompat.ui(event, 1.0F, 1.0F));
	}
}
