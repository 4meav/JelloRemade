package com.mentalfrostbyte.jello.util.game.player.tracker;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Milliseconds since the server last set each player-inventory slot ({@code Client.slotChangeTracker}).
 * Upstream never instantiated it (AutoArmor and AutoSoup NPE'd); the port must create it in {@code Client.start()}.
 * <p>Renamed: {@code method33238}→{@link #getMillisSinceChange}, {@code onReceivePacket}→{@link #onSetSlot}.
 * The packet event may arrive on the netty thread, hence the concurrent map.
 */
public class SlotChangeTracker {
	private final Map<Integer, Long> modificationMillis = new ConcurrentHashMap<>();

	public void init() {
		EventBus.register(this);
	}

	@EventTarget
	public void onReceivePacket(EventReceivePacket event) {
		if (event.packet instanceof ClientboundContainerSetSlotPacket packet) {
			this.onSetSlot(packet.getContainerId(), packet.getSlot());
		}
	}

	/** Records a server slot update; only container 0 (the player's inventory menu) counts. */
	public void onSetSlot(int containerId, int slot) {
		if (containerId == 0) {
			this.modificationMillis.put(slot, System.currentTimeMillis());
		}
	}

	/** Ms since {@code slot} last changed; {@code Integer.MAX_VALUE} if never; 0 for slot -1. */
	public long getMillisSinceChange(int slot) {
		if (slot == -1) {
			return 0L;
		}
		Long changed = this.modificationMillis.get(slot);
		return changed == null ? Integer.MAX_VALUE : System.currentTimeMillis() - changed;
	}
}
