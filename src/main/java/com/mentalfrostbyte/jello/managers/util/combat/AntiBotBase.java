package com.mentalfrostbyte.jello.managers.util.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.UUID;

/**
 * Base for AntiBot detection techniques (M1's AntiBot modes extend it).
 * <p>Renamed: {@code method22761}→{@link #onEnable}, {@code method22762}→{@link #onDisable},
 * {@code method22763}→{@link #setEnabled}, {@code method22764}→{@link #isEnabled},
 * {@code method22766}→{@link #getPlayers} (duplicate), {@code method22767}→{@link #getPlayerByName},
 * {@code method22768}→{@link #getPlayerByUUID}.
 * <p>Upstream registered every instance on the event bus in the constructor, leaking one listener per mode switch.
 * M1's AntiBot registers the active technique and unregisters it on mode change and disable instead (CR-M1-4).
 */
public abstract class AntiBotBase implements IBotDetector {
	public static final Minecraft mc = Minecraft.getInstance();
	private boolean enabled = true;
	public String name;
	public String description;
	public BotRecognitionTechnique technique;

	public AntiBotBase(String name, String description, BotRecognitionTechnique technique) {
		this.name = name;
		this.description = description;
		this.technique = technique;
	}

	public String getName() {
		return this.name;
	}

	public String getDescription() {
		return this.description;
	}

	public void onEnable() {
	}

	public void onDisable() {
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
		if (!enabled) {
			this.onDisable();
		} else {
			this.onEnable();
		}
	}

	public boolean isEnabled() {
		return this.enabled;
	}

	/** Players in the client level; empty when not in a world. */
	public List<AbstractClientPlayer> getPlayers() {
		return mc.level == null ? List.of() : mc.level.players();
	}

	public Player getPlayerByName(String name) {
		for (Player player : this.getPlayers()) {
			if (player.getName().getString().equals(name)) {
				return player;
			}
		}
		return null;
	}

	public Player getPlayerByUUID(UUID uuid) {
		for (Player player : this.getPlayers()) {
			if (player.getUUID().equals(uuid)) {
				return player;
			}
		}
		return null;
	}
}
