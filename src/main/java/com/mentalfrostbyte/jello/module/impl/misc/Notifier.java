package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * New (Meteor parity, P1): alerts through Sigma's Jello notifications (C7) for players entering or leaving render
 * distance, totem pops, and tab-list joins and leaves.
 * <p>Packet events fire on the Netty thread before vanilla queues its own handler, so the work is queued with
 * {@code mc.execute}: it runs on the client thread just before vanilla applies the packet (a leaving player's
 * {@link PlayerInfo} still exists).
 * <p>Notifications with the same title replace each other (C7), so the title is the player's name: two players
 * entering at once stack, and a second pop by the same player updates the first toast.
 */
@InDevelopment
public class Notifier extends Module {
	/** Ignore the tab-list flood right after joining. */
	private static final int JOIN_GRACE_TICKS = 100;

	private final BooleanSetting visualRange;
	private final BooleanSetting totemPops;
	private final BooleanSetting joinLeave;
	private final Set<UUID> inRange = new HashSet<>();
	private final Map<UUID, Integer> pops = new HashMap<>();
	private int ticksSinceJoin;

	public Notifier() {
		super(ModuleCategory.MISC, "Notifier", "Notifies you about players, totem pops and other events");
		this.registerSetting(this.visualRange = new BooleanSetting("Visual range", "Players entering or leaving render distance", true));
		this.registerSetting(this.totemPops = new BooleanSetting("Totem pops", "Players using a totem of undying", true));
		this.registerSetting(this.joinLeave = new BooleanSetting("Join/Leave", "Players joining or leaving the server", false));
	}

	@Override
	public void onEnable() {
		this.reset();
		this.ticksSinceJoin = JOIN_GRACE_TICKS;
		if (mc.level != null) {
			for (Player player : mc.level.players()) {
				if (player != mc.player) {
					this.inRange.add(player.getUUID());
				}
			}
		}
	}

	@Override
	public void onDisable() {
		this.reset();
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		this.reset();
	}

	private void reset() {
		this.inRange.clear();
		this.pops.clear();
		this.ticksSinceJoin = 0;
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (this.ticksSinceJoin < JOIN_GRACE_TICKS) {
			this.ticksSinceJoin++;
		}
		if (mc.level == null || !this.visualRange.getCurrentValue()) {
			return;
		}

		Set<UUID> now = new HashSet<>();
		for (Player player : mc.level.players()) {
			if (player == mc.player) {
				continue;
			}
			now.add(player.getUUID());
			if (this.inRange.add(player.getUUID()) && this.ticksSinceJoin >= JOIN_GRACE_TICKS) {
				notify(player.getName().getString(), "Entered render distance");
			}
		}
		this.inRange.removeIf(uuid -> {
			if (now.contains(uuid)) {
				return false;
			}
			PlayerInfo info = mc.getConnection() != null ? mc.getConnection().getPlayerInfo(uuid) : null;
			notify(info != null ? info.getProfile().name() : "Visual range", "Left render distance");
			return true;
		});
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		if (event.getPacket() instanceof ClientboundEntityEventPacket packet && this.totemPops.getCurrentValue()) {
			mc.execute(() -> {
				if (mc.level == null || packet.getEventId() != EntityEvent.PROTECTED_FROM_DEATH) {
					return;
				}
				Entity entity = packet.getEntity(mc.level);
				if (entity instanceof Player player) {
					int count = this.pops.merge(player.getUUID(), 1, Integer::sum);
					String who = player == mc.player ? "You" : player.getName().getString();
					notify(who, "Popped " + count + (count == 1 ? " totem" : " totems"));
				}
			});
		} else if (this.joinLeave.getCurrentValue()) {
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
	}

	private static void notify(String title, String message) {
		if (Client.getInstance().notificationManager != null) {
			Client.getInstance().notificationManager.send(new Notification(title, message));
		}
	}
}
