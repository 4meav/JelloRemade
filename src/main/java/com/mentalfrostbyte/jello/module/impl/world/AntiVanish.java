package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects vanished players: many vanish plugins hide a player from the tab list but keep sending latency updates for
 * them, so an {@code UPDATE_LATENCY} for a UUID the client has no {@link PlayerInfo} for means someone is hidden.
 * When that player shows up in the tab list again, "is no longer vanished".
 * <p>Rewritten from upstream, which notified from a list it also emptied every tick, printed UUIDs to stdout and read
 * the (non thread-safe) player map on the Netty thread. Here the check is marshalled to the client thread, each
 * hidden UUID is reported once, and the list resets on world change instead of every 6400 ticks.
 */
@InDevelopment
public class AntiVanish extends Module {
	private static final int NOTIFY_MS = 5500;
	private final Set<UUID> vanished = ConcurrentHashMap.newKeySet();

	public AntiVanish() {
		super(ModuleCategory.WORLD, "AntiVanish", "Detects if there are vanished players");
	}

	@Override
	public void onDisable() {
		this.vanished.clear();
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		this.vanished.clear();
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		if (!(event.getPacket() instanceof ClientboundPlayerInfoUpdatePacket packet)
			|| !packet.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY)
			|| packet.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)) {
			return;
		}

		mc.execute(() -> {
			ClientPacketListener connection = mc.getConnection();
			if (connection == null || mc.getCurrentServer() == null) {
				return;
			}
			for (ClientboundPlayerInfoUpdatePacket.Entry entry : packet.entries()) {
				if (connection.getPlayerInfo(entry.profileId()) == null && this.vanished.add(entry.profileId())) {
					notify("Vanished Warning", "A player is vanished !");
				}
			}
		});
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		ClientPacketListener connection = mc.getConnection();
		if (connection == null || this.vanished.isEmpty()) {
			return;
		}
		for (Iterator<UUID> iterator = this.vanished.iterator(); iterator.hasNext(); ) {
			PlayerInfo info = connection.getPlayerInfo(iterator.next());
			if (info != null) {
				iterator.remove();
				notify("Vanish Warning", info.getProfile().name() + " is no longer Vanished.");
			}
		}
	}

	private static void notify(String title, String message) {
		if (Client.getInstance().notificationManager != null) {
			Client.getInstance().notificationManager.send(new Notification(title, message, NOTIFY_MS));
		}
	}
}
