package com.mentalfrostbyte.jello.module.impl.misc.replay;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.UUID;

/**
 * The recording player, drawn during playback. The recorded packets never describe the recorder's own movement (the
 * client decides it), so the recorder samples it each tick and playback moves this entity from those samples. It has a
 * made-up UUID (the real one belongs to the camera, which is the local player) but wears the real tab-list skin.
 */
final class ReplayAvatar extends RemotePlayer {
	/** Entity id far above anything a server hands out. */
	static final int ENTITY_ID = Integer.MAX_VALUE - 4096;

	private final UUID realId;

	ReplayAvatar(ClientLevel level, String name, UUID realId) {
		super(level, new GameProfile(UUID.nameUUIDFromBytes(("sigma-replay:" + realId).getBytes()), name));
		this.realId = realId;
		this.setId(ENTITY_ID);
	}

	@Override
	public PlayerSkin getSkin() {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		PlayerInfo info = connection == null ? null : connection.getPlayerInfo(this.realId);
		return info != null ? info.getSkin() : super.getSkin();
	}
}
