package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.UUID;

/**
 * New (Meteor parity, P1): Jello notifications (C7) for players joining or leaving the server (tab list).
 * <p>Render-distance and totem-pop alerts used to live here too; lane VISX's {@code VisualRange} and
 * {@code TotemPopNotify} own them now, so those options were removed (old configs still load: unknown options are
 * ignored).
 * <p>Packet events fire on the Netty thread before vanilla queues its own handler, so the work is queued with
 * {@code mc.execute}: it runs on the client thread just before vanilla applies the packet (a leaving player's
 * {@link PlayerInfo} still exists). Notifications with the same title replace each other (C7), so the title is the
 * player's name.
 */
public class Notifier extends Module {
	/** Ignore the tab-list flood right after joining. */
	private static final int JOIN_GRACE_TICKS = 100;

	private int ticksSinceJoin;

	public Notifier() {
		super(ModuleCategory.MISC, "Notifier", "Notifies you when players join or leave the server");
	}

	@Override
	public void onEnable() {
		// Enabling mid-game needs no grace: the tab list is already filled.
		this.ticksSinceJoin = JOIN_GRACE_TICKS;
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		this.ticksSinceJoin = 0;
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (this.ticksSinceJoin < JOIN_GRACE_TICKS) {
			this.ticksSinceJoin++;
		}
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		if (event.getPacket() instanceof ClientboundPlayerInfoUpdatePacket packet
			&& packet.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)) {
			mc.execute(() -> {
				if (this.ticksSinceJoin < JOIN_GRACE_TICKS) {
					return;
				}
				for (ClientboundPlayerInfoUpdatePacket.Entry entry : packet.newEntries()) {
					if (entry.profile() != null) {
						notify(entry.profile().name(), "Joined the server");
					}
				}
			});
		} else if (event.getPacket() instanceof ClientboundPlayerInfoRemovePacket packet) {
			mc.execute(() -> {
				ClientPacketListener connection = mc.getConnection();
				if (connection == null) {
					return;
				}
				for (UUID uuid : packet.profileIds()) {
					PlayerInfo info = connection.getPlayerInfo(uuid);
					if (info != null) {
						notify(info.getProfile().name(), "Left the server");
					}
				}
			});
		}
	}

	private static void notify(String title, String message) {
		if (Client.getInstance().notificationManager != null) {
			Client.getInstance().notificationManager.send(new Notification(title, message));
		}
	}
}
