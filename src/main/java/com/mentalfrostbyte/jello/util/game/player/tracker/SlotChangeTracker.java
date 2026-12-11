package com.mentalfrostbyte.jello.util.game.player.tracker;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Milliseconds since the server last set each player-inventory slot ({@code Client.slotChangeTracker}).
 * Upstream never instantiated it (AutoArmor and AutoSoup NPE'd); the port must create it in {@code Client.start()}.
 * <p>Renamed: {@code method33238}→{@link #getMillisSinceChange}, {@code onReceivePacket}→{@link #onSetSlot}.
 * Lane D wires {@link #onSetSlot} to EventReceivePacket ({@code ClientboundContainerSetSlotPacket}) once F1's events
 * are on main. The packet arrives on the netty thread, hence the concurrent map.
 */
public class SlotChangeTracker {
	private final Map<Integer, Long> modificationMillis = new ConcurrentHashMap<>();

	/** TODO(D): EventBus.register(this) once F1's bus is on main. */
	public void init() {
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
