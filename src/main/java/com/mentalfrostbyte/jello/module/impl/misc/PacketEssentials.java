package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.world.BossEvent;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.entity.EntityTypes;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.16 PacketEssentials (in development there too): drops cosmetic packets to save frames. It drops armour-stand and
 * giant spawns (holograms), particles, boss bars and scoreboard objectives.
 * <p>Port notes (packets arrive on the Netty thread, so the bookkeeping is concurrent):
 * <ul>
 * <li>Upstream also dropped every entity-data packet, which in 26.x leaves dropped items empty and breaks poses, names
 * and health. That part is not ported.</li>
 * <li>Boss bars: vanilla throws on an update for a bar it never saw, so only bars added while this is on are dropped,
 * with all their later packets. When it is turned off, they are re-added from their last add packet; later updates
 * then fix their state.</li>
 * <li>Scoreboard: objectives added while this is on are dropped, with their scores and display slots (vanilla would log
 * a warning per score of an unknown objective). When it is turned off, they are re-added with their display slots;
 * scores come back with the server's next updates.</li>
 * <li>A world change starts over: vanilla clears boss bars and the scoreboard then.</li>
 * </ul>
 */
public class PacketEssentials extends Module {
	private final Map<UUID, ClientboundBossEventPacket> droppedBossBars = new ConcurrentHashMap<>();
	private final Map<String, ClientboundSetObjectivePacket> droppedObjectives = new ConcurrentHashMap<>();
	private final Map<DisplaySlot, ClientboundSetDisplayObjectivePacket> droppedDisplaySlots = new ConcurrentHashMap<>();

	public PacketEssentials() {
		super(ModuleCategory.MISC, "PacketEssentials", "Ignores all types of junk cosmetic packets to improve fps");
	}

	@Override
	public void onDisable() {
		List<ClientboundBossEventPacket> bossBars = new ArrayList<>(this.droppedBossBars.values());
		List<ClientboundSetObjectivePacket> objectives = new ArrayList<>(this.droppedObjectives.values());
		List<ClientboundSetDisplayObjectivePacket> slots = new ArrayList<>(this.droppedDisplaySlots.values());
		this.clear();
		if (mc == null) {
			return;
		}
		mc.execute(() -> {
			ClientPacketListener connection = mc.getConnection();
			if (connection == null || mc.level == null) {
				return;
			}
			bossBars.forEach(mc.gui.hud.getBossOverlay()::update);
			objectives.forEach(connection::handleAddObjective);
			slots.forEach(connection::handleSetDisplayObjective);
		});
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		this.clear();
	}

	@EventTarget
	public void onReceivePacket(EventReceivePacket event) {
		if (event.packet instanceof ClientboundAddEntityPacket spawn) {
			if (spawn.getType() == EntityTypes.ARMOR_STAND || spawn.getType() == EntityTypes.GIANT) {
				event.cancelled = true;
			}
		} else if (event.packet instanceof ClientboundLevelParticlesPacket) {
			event.cancelled = true;
		} else if (event.packet instanceof ClientboundBossEventPacket boss) {
			event.cancelled = this.dropBossPacket(boss);
		} else if (event.packet instanceof ClientboundSetObjectivePacket objective) {
			event.cancelled = this.dropObjectivePacket(objective);
		} else if (event.packet instanceof ClientboundSetScorePacket score) {
			event.cancelled = this.droppedObjectives.containsKey(score.objectiveName());
		} else if (event.packet instanceof ClientboundResetScorePacket reset) {
			event.cancelled = reset.objectiveName() != null && this.droppedObjectives.containsKey(reset.objectiveName());
		} else if (event.packet instanceof ClientboundSetDisplayObjectivePacket display) {
			event.cancelled = this.dropDisplayPacket(display);
		}
	}

	private boolean dropBossPacket(ClientboundBossEventPacket packet) {
		BossOperation operation = new BossOperation();
		packet.dispatch(operation);
		if (operation.id == null) {
			return false;
		}
		if (operation.add) {
			this.droppedBossBars.put(operation.id, packet);
			return true;
		}
		if (operation.remove) {
			return this.droppedBossBars.remove(operation.id) != null;
		}
		return this.droppedBossBars.containsKey(operation.id);
	}

	private boolean dropObjectivePacket(ClientboundSetObjectivePacket packet) {
		String name = packet.getObjectiveName();
		return switch (packet.getMethod()) {
			case ClientboundSetObjectivePacket.METHOD_ADD -> {
				this.droppedObjectives.put(name, packet);
				yield true;
			}
			case ClientboundSetObjectivePacket.METHOD_REMOVE -> {
				this.droppedDisplaySlots.values().removeIf(slot -> name.equals(slot.getObjectiveName()));
				yield this.droppedObjectives.remove(name) != null;
			}
			// A change keeps the dropped add packet: the re-add shows the old title until the server changes it again.
			default -> this.droppedObjectives.containsKey(name);
		};
	}

	private boolean dropDisplayPacket(ClientboundSetDisplayObjectivePacket packet) {
		String name = packet.getObjectiveName();
		if (name != null && this.droppedObjectives.containsKey(name)) {
			this.droppedDisplaySlots.put(packet.getSlot(), packet);
			return true;
		}
		// The slot now shows something else (or nothing): forget a dropped objective that was in it.
		this.droppedDisplaySlots.remove(packet.getSlot());
		return false;
	}

	private void clear() {
		this.droppedBossBars.clear();
		this.droppedObjectives.clear();
		this.droppedDisplaySlots.clear();
	}

	/** Which boss-bar operation a packet carries. */
	private static final class BossOperation implements ClientboundBossEventPacket.Handler {
		private UUID id;
		private boolean add;
		private boolean remove;

		@Override
		public void add(UUID id, Component name, float progress, BossEvent.BossBarColor color, BossEvent.BossBarOverlay overlay,
			boolean darkenScreen, boolean playMusic, boolean createWorldFog) {
			this.id = id;
			this.add = true;
		}

		@Override
		public void remove(UUID id) {
			this.id = id;
			this.remove = true;
		}

		@Override
		public void updateProgress(UUID id, float progress) {
			this.id = id;
		}

		@Override
		public void updateName(UUID id, Component name) {
			this.id = id;
		}

		@Override
		public void updateStyle(UUID id, BossEvent.BossBarColor color, BossEvent.BossBarOverlay overlay) {
			this.id = id;
		}

		@Override
		public void updateProperties(UUID id, boolean darkenScreen, boolean playMusic, boolean createWorldFog) {
			this.id = id;
		}
	}
}
