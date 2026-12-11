package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.managers.util.combat.AntiBotBase;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Maintains the bot list with the technique the AntiBot module selected ({@link #antiBot}).
 * The local fork called this {@code CombatManager}; target state now lives in {@link CombatManager}.
 * <p>Lane D adds the handlers once F1's events are on main: {@code EventLoadWorld} → {@link #clear()},
 * {@code EventUpdate} (highest priority) → {@link #tick()}.
 */
public class BotManager extends Manager {
	public AntiBotBase antiBot;
	public List<Entity> bots = new CopyOnWriteArrayList<>();

	public boolean isBot(Entity entity) {
		return this.bots.contains(entity);
	}

	public void clear() {
		this.bots.clear();
	}

	/** Re-classifies every player with {@link #antiBot}; no-op when AntiBot is off. Upstream: {@code onPlayerTick}. */
	public void tick() {
		if (this.antiBot == null) {
			return;
		}
		throw new UnsupportedOperationException("TODO(D)");
	}
}
