package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Sigma's UI sounds. Upstream decoded MP3s with JLayer on a new thread per sound, outside the game's volume settings.
 * The port plays {@code sigma:ui.<name>} through the vanilla sound engine as a UI sound, so the master volume applies.
 * <p>The OGG files and their {@code assets/sigma/sounds.json} entries ({@code "ui.activate"}, ...) belong to the
 * assets lane (F2); until they exist the engine logs "unknown sound event" and plays nothing.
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
		MinecraftUtil.mc.getSoundManager().play(SimpleSoundInstance.forUI(event, 1.0F));
	}
}
