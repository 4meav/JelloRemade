package com.mentalfrostbyte.jello.studio.buffer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The world as it was at the start of the instant-replay window: every play frame that fell out of the window is folded
 * into this compact state (the latest chunk per position, the live entities with their latest data, the scoreboard, the
 * tab list, ...), from which a short stream of frames can be written that rebuilds it. Frames are kept as the raw bytes
 * the server sent; only what to keep is decided from the decoded packet.
 * <p>
 * Not thread safe: {@link InstantReplay} locks around it.
 */
final class PlayState {
	private static final int ENTITY_MOVES = 600;
	private static final int MISC_LIMIT = 256;
	private static final int LIST_LIMIT = 4000;

	/** What to do with a frame when it is folded, decided once on the network thread. */
	static final class Op {
		final Kind kind;
		final Object key;
		final Object extra;

		Op(Kind kind, Object key, Object extra) {
			this.kind = kind;
			this.key = key;
			this.extra = extra;
		}
	}

	enum Kind {
		DROP, LOGIN, RESPAWN, GLOBAL, PLAYER_INFO, SCORE_LIST, SCORE, CHUNK, FORGET, CHUNK_UPDATE, ENTITY_ADD, ENTITY_REMOVE,
		ENTITY_DATA, ENTITY_EQUIPMENT, ENTITY_ABSOLUTE, ENTITY_MOVE, ENTITY_HEAD, ENTITY_MOTION, ENTITY_PASSENGERS,
		ENTITY_ATTRIBUTES, ENTITY_EFFECT, ENTITY_EFFECT_REMOVE, ENTITY_LINK, BOSS, MAP, PLAYER_SAMPLE, EQUIP_SAMPLE, MISC
	}

	private static final class Entity {
		byte[] spawn;
		byte[] firstData;
		final Deque<byte[]> data = new ArrayDeque<>();
		final Deque<byte[]> equipment = new ArrayDeque<>();
		byte[] absolute;
		final Deque<byte[]> moves = new ArrayDeque<>();
		byte[] head;
		byte[] motion;
		byte[] passengers;
		byte[] link;
		final Deque<byte[]> attributes = new ArrayDeque<>();
		final Map<Object, byte[]> effects = new LinkedHashMap<>();
	}

	private static final class Chunk {
		byte[] chunk;
		final List<byte[]> updates = new ArrayList<>();
	}

	private byte[] login;
	private byte[] respawn;
	private final Map<Object, byte[]> globals = new LinkedHashMap<>();
	private final Deque<byte[]> playerInfo = new ArrayDeque<>();
	private final Deque<byte[]> scoreList = new ArrayDeque<>();
	private final Map<Object, byte[]> scores = new LinkedHashMap<>();
	private final Map<Long, Chunk> chunks = new LinkedHashMap<>();
	private final Map<Integer, Entity> entities = new LinkedHashMap<>();
	private final Map<Object, List<byte[]>> bosses = new LinkedHashMap<>();
	private final Map<Object, byte[]> maps = new LinkedHashMap<>();
	private final Deque<byte[]> misc = new ArrayDeque<>();
	private byte[] sample;
	private final Map<Integer, byte[]> equipSamples = new LinkedHashMap<>();
	private long bytes;

	void clear() {
		this.login = null;
		this.respawn = null;
		this.globals.clear();
		this.playerInfo.clear();
		this.scoreList.clear();
		this.scores.clear();
		this.clearWorld();
		this.bytes = 0L;
	}

	private void clearWorld() {
		this.chunks.clear();
		this.entities.clear();
		this.bosses.clear();
		this.maps.clear();
		this.misc.clear();
		this.sample = null;
		this.equipSamples.clear();
	}

	long bytes() {
		return this.bytes;
	}

	// ---- classification (network thread) ----

	/** The entity id that starts a movement frame: after the packet id, a VarInt. */
	private static int entityIdOf(byte[] frame) {
		int[] at = {0};
		varInt(frame, at);
		return varInt(frame, at);
	}

	static int varInt(byte[] data, int[] at) {
		int value = 0;
		int shift = 0;
		while (at[0] < data.length && shift < 35) {
			byte b = data[at[0]++];
			value |= (b & 0x7F) << shift;
			if ((b & 0x80) == 0) {
				break;
			}
			shift += 7;
		}
		return value;
	}

	private static long longAt(byte[] data, int at) {
		long value = 0L;
		for (int i = 0; i < 8 && at + i < data.length; i++) {
			value = value << 8 | (data[at + i] & 0xFFL);
		}
		return value;
	}

	private static Op op(Kind kind, Object key) {
		return new Op(kind, key, null);
	}

	private static long chunkKey(int x, int z) {
		return (x & 0xFFFFFFFFL) << 32 | (z & 0xFFFFFFFFL);
	}

	private static long chunkKey(BlockPos pos) {
		return chunkKey(pos.getX() >> 4, pos.getZ() >> 4);
	}

	static Op classify(Object packet, byte[] frame) {
		try {
			return classify0(packet, frame);
		} catch (RuntimeException e) {
			return op(Kind.MISC, "misc");
		}
	}

	private static Op classify0(Object packet, byte[] frame) {
		if (packet instanceof ClientboundLoginPacket) {
			return op(Kind.LOGIN, null);
		}
		if (packet instanceof ClientboundRespawnPacket) {
			return op(Kind.RESPAWN, null);
		}
		if (packet instanceof ClientboundLevelChunkWithLightPacket p) {
			return op(Kind.CHUNK, chunkKey(p.x(), p.z()));
		}
		if (packet instanceof ClientboundForgetLevelChunkPacket p) {
			ChunkPos pos = p.pos();
			return op(Kind.FORGET, chunkKey(pos.x(), pos.z()));
		}
		if (packet instanceof ClientboundBlockUpdatePacket p) {
			return op(Kind.CHUNK_UPDATE, chunkKey(p.getPos()));
		}
		if (packet instanceof ClientboundSectionBlocksUpdatePacket) {
			int[] at = {0};
			varInt(frame, at);
			SectionPos section = SectionPos.of(longAt(frame, at[0]));
			return op(Kind.CHUNK_UPDATE, chunkKey(section.x(), section.z()));
		}
		if (packet instanceof ClientboundBlockEntityDataPacket p) {
			return op(Kind.CHUNK_UPDATE, chunkKey(p.getPos()));
		}
		if (packet instanceof ClientboundLightUpdatePacket p) {
			return op(Kind.CHUNK_UPDATE, chunkKey(p.x(), p.z()));
		}
		if (packet instanceof ClientboundAddEntityPacket p) {
			return op(Kind.ENTITY_ADD, p.getId());
		}
		if (packet instanceof ClientboundRemoveEntitiesPacket p) {
			return op(Kind.ENTITY_REMOVE, p.entityIds().toIntArray());
		}
		if (packet instanceof ClientboundSetEntityDataPacket p) {
			return op(Kind.ENTITY_DATA, p.id());
		}
		if (packet instanceof ClientboundSetEquipmentPacket p) {
			return op(Kind.ENTITY_EQUIPMENT, p.getEntity());
		}
		if (packet instanceof ClientboundEntityPositionSyncPacket p) {
			return op(Kind.ENTITY_ABSOLUTE, p.id());
		}
		if (packet instanceof ClientboundTeleportEntityPacket p) {
			return op(Kind.ENTITY_ABSOLUTE, p.id());
		}
		if (packet instanceof ClientboundMoveEntityPacket) {
			return op(Kind.ENTITY_MOVE, entityIdOf(frame));
		}
		if (packet instanceof ClientboundRotateHeadPacket) {
			return op(Kind.ENTITY_HEAD, entityIdOf(frame));
		}
		if (packet instanceof ClientboundSetEntityMotionPacket p) {
			return op(Kind.ENTITY_MOTION, p.id());
		}
		if (packet instanceof ClientboundSetPassengersPacket p) {
			return op(Kind.ENTITY_PASSENGERS, p.getVehicle());
		}
		if (packet instanceof ClientboundSetEntityLinkPacket p) {
			return op(Kind.ENTITY_LINK, p.getSourceId());
		}
		if (packet instanceof ClientboundUpdateAttributesPacket p) {
			return op(Kind.ENTITY_ATTRIBUTES, p.getEntityId());
		}
		if (packet instanceof ClientboundUpdateMobEffectPacket p) {
			return new Op(Kind.ENTITY_EFFECT, p.getEntityId(), p.getEffect());
		}
		if (packet instanceof ClientboundRemoveMobEffectPacket p) {
			return new Op(Kind.ENTITY_EFFECT_REMOVE, p.entityId(), p.effect());
		}
		if (packet instanceof ClientboundPlayerInfoUpdatePacket p) {
			return new Op(Kind.PLAYER_INFO, p.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER) ? null : p.actions().toString(), null);
		}
		if (packet instanceof ClientboundPlayerInfoRemovePacket) {
			return op(Kind.PLAYER_INFO, null);
		}
		if (packet instanceof ClientboundSetPlayerTeamPacket || packet instanceof ClientboundSetObjectivePacket
				|| packet instanceof ClientboundSetDisplayObjectivePacket) {
			return op(Kind.SCORE_LIST, null);
		}
		if (packet instanceof ClientboundSetScorePacket p) {
			return op(Kind.SCORE, p.objectiveName() + " " + p.owner());
		}
		if (packet instanceof ClientboundResetScorePacket p) {
			return op(Kind.SCORE, p.objectiveName() + " " + p.owner());
		}
		if (packet instanceof ClientboundBossEventPacket) {
			int[] at = {0};
			varInt(frame, at);
			Long msb = longAt(frame, at[0]);
			Long lsb = longAt(frame, at[0] + 8);
			int[] after = {at[0] + 16};
			int operation = varInt(frame, after);
			return new Op(Kind.BOSS, msb + ":" + lsb, operation);
		}
		if (packet instanceof ClientboundMapItemDataPacket p) {
			return op(Kind.MAP, p.mapId());
		}
		if (packet instanceof ClientboundGameEventPacket p) {
			return op(Kind.GLOBAL, "event:" + System.identityHashCode(p.getEvent()));
		}
		if (packet instanceof ClientboundSetTimePacket || packet instanceof ClientboundSetChunkCacheCenterPacket
				|| packet instanceof ClientboundSetChunkCacheRadiusPacket || packet instanceof ClientboundSetSimulationDistancePacket
				|| packet instanceof ClientboundSetDefaultSpawnPositionPacket || packet instanceof ClientboundChangeDifficultyPacket
				|| packet instanceof ClientboundInitializeBorderPacket || packet instanceof ClientboundSetBorderCenterPacket
				|| packet instanceof ClientboundSetBorderSizePacket || packet instanceof ClientboundSetBorderLerpSizePacket
				|| packet instanceof ClientboundSetBorderWarningDelayPacket || packet instanceof ClientboundSetBorderWarningDistancePacket
				|| packet instanceof ClientboundTabListPacket || packet instanceof ClientboundUpdateRecipesPacket
				|| packet instanceof ClientboundCommandsPacket || packet instanceof ClientboundUpdateTagsPacket
				|| packet instanceof ClientboundPlayerPositionPacket || packet instanceof ClientboundTickingStatePacket
				|| packet instanceof ClientboundServerDataPacket) {
			return op(Kind.GLOBAL, packet.getClass());
		}
		if (packet instanceof Packet<?> p && isTransient(p)) {
			return op(Kind.DROP, null);
		}
		return op(Kind.MISC, packet.getClass());
	}

	/** Moments that leave nothing behind, and things the viewer never applies. */
	private static boolean isTransient(Packet<?> p) {
		String name = p.getClass().getSimpleName();
		for (String word : new String[]{"Chat", "Sound", "Particle", "LevelEvent", "Explode", "BlockDestruction", "BlockEvent",
				"Animate", "EntityEvent", "Damage", "HurtAnimation", "TakeItemEntity", "ActionBar", "Title", "Cooldown",
				"KeepAlive", "Ping", "Pong", "CustomPayload", "CommandSuggestions", "ChunkBatch", "AwardStats", "Delimiter",
				"Container", "OpenScreen", "MountScreen", "MerchantOffers", "OpenBook", "OpenSign", "BlockChangedAck", "Debug",
				"TagQuery", "LowDisk", "TickingStep", "Transfer", "ResourcePack", "Cookie", "Disconnect", "Dialog",
				"CodeOfConduct", "Cursor", "SetPlayerInventory", "SetHealth", "Experience", "HeldSlot", "Abilities",
				"SwingAnimation", "GhostRecipe", "RecipeBook", "Advancements", "CombatEnter", "CombatEnd", "CombatKill",
				"SetCamera", "Rotation", "LookAt"}) {
			if (name.contains(word)) {
				return true;
			}
		}
		return false;
	}

	// ---- folding (any thread, under the owner's lock) ----

	private void keep(byte[] data) {
		this.bytes += data.length;
	}

	private void drop(byte[] data) {
		if (data != null) {
			this.bytes -= data.length;
		}
	}

	private Entity entity(int id) {
		return this.entities.computeIfAbsent(id, k -> new Entity());
	}

	private void bounded(Deque<byte[]> queue, byte[] data, int limit) {
		queue.addLast(data);
		this.keep(data);
		while (queue.size() > limit) {
			this.drop(queue.removeFirst());
		}
	}

	private byte[] replace(byte[] old, byte[] data) {
		this.drop(old);
		this.keep(data);
		return data;
	}

	private <K> void put(Map<K, byte[]> map, K key, byte[] data) {
		// Re-inserted so the order is the order of the latest occurrence.
		this.drop(map.remove(key));
		map.put(key, data);
		this.keep(data);
	}

	private void dropEntity(Entity e) {
		if (e == null) {
			return;
		}
		this.drop(e.spawn);
		this.drop(e.firstData);
		e.data.forEach(this::drop);
		e.equipment.forEach(this::drop);
		this.drop(e.absolute);
		e.moves.forEach(this::drop);
		this.drop(e.head);
		this.drop(e.motion);
		this.drop(e.passengers);
		this.drop(e.link);
		e.attributes.forEach(this::drop);
		e.effects.values().forEach(this::drop);
	}

	private void dropChunk(Chunk c) {
		if (c == null) {
			return;
		}
		this.drop(c.chunk);
		c.updates.forEach(this::drop);
	}

	void apply(Op op, byte[] data) {
		switch (op.kind) {
			case DROP -> {
			}
			case LOGIN -> {
				this.clear();
				this.login = this.replace(this.login, data);
			}
			case RESPAWN -> {
				this.clearWorld();
				this.recount();
				this.respawn = this.replace(this.respawn, data);
			}
			case GLOBAL -> this.put(this.globals, op.key, data);
			case PLAYER_INFO -> {
				this.bounded(this.playerInfo, data, LIST_LIMIT);
			}
			case SCORE_LIST -> this.bounded(this.scoreList, data, LIST_LIMIT);
			case SCORE -> this.put(this.scores, op.key, data);
			case CHUNK -> {
				this.dropChunk(this.chunks.remove((Long) op.key));
				Chunk c = new Chunk();
				c.chunk = data;
				this.keep(data);
				this.chunks.put((Long) op.key, c);
			}
			case FORGET -> this.dropChunk(this.chunks.remove((Long) op.key));
			case CHUNK_UPDATE -> {
				Chunk c = this.chunks.get((Long) op.key);
				if (c != null) {
					c.updates.add(data);
					this.keep(data);
					while (c.updates.size() > 512) {
						this.drop(c.updates.remove(0));
					}
				}
			}
			case ENTITY_ADD -> {
				this.dropEntity(this.entities.remove((Integer) op.key));
				Entity e = this.entity((Integer) op.key);
				e.spawn = data;
				this.keep(data);
			}
			case ENTITY_REMOVE -> {
				for (int id : (int[]) op.key) {
					this.dropEntity(this.entities.remove(id));
				}
			}
			case ENTITY_DATA -> {
				Entity e = this.entities.get((Integer) op.key);
				if (e != null) {
					if (e.firstData == null) {
						e.firstData = data;
						this.keep(data);
					} else {
						this.bounded(e.data, data, 32);
					}
				}
			}
			case ENTITY_EQUIPMENT -> {
				Entity e = this.entities.get((Integer) op.key);
				if (e != null) {
					this.bounded(e.equipment, data, 12);
				}
			}
			case ENTITY_ABSOLUTE -> {
				Entity e = this.entities.get((Integer) op.key);
				if (e != null) {
					e.absolute = this.replace(e.absolute, data);
					e.moves.forEach(this::drop);
					e.moves.clear();
				}
			}
			case ENTITY_MOVE -> {
				Entity e = this.entities.get((Integer) op.key);
				if (e != null) {
					this.bounded(e.moves, data, ENTITY_MOVES);
				}
			}
			case ENTITY_HEAD -> {
				Entity e = this.entities.get((Integer) op.key);
				if (e != null) {
					e.head = this.replace(e.head, data);
				}
			}
			case ENTITY_MOTION -> {
				Entity e = this.entities.get((Integer) op.key);
				if (e != null) {
					e.motion = this.replace(e.motion, data);
				}
			}
			case ENTITY_PASSENGERS -> {
				Entity e = this.entities.get((Integer) op.key);
				if (e != null) {
					e.passengers = this.replace(e.passengers, data);
				}
			}
			case ENTITY_LINK -> {
				Entity e = this.entities.get((Integer) op.key);
				if (e != null) {
					e.link = this.replace(e.link, data);
				}
			}
			case ENTITY_ATTRIBUTES -> {
				Entity e = this.entities.get((Integer) op.key);
				if (e != null) {
					this.bounded(e.attributes, data, 4);
				}
			}
			case ENTITY_EFFECT -> {
				Entity e = this.entities.get((Integer) op.key);
				if (e != null) {
					this.put(e.effects, op.extra, data);
				}
			}
			case ENTITY_EFFECT_REMOVE -> {
				Entity e = this.entities.get((Integer) op.key);
				if (e != null) {
					this.drop(e.effects.remove(op.extra));
				}
			}
			case BOSS -> {
				int operation = (Integer) op.extra;
				List<byte[]> list = this.bosses.get(op.key);
				if (operation == 1) {
					if (list != null) {
						list.forEach(this::drop);
						this.bosses.remove(op.key);
					}
				} else {
					if (operation == 0 || list == null) {
						if (list != null) {
							list.forEach(this::drop);
						}
						list = new ArrayList<>();
						this.bosses.put(op.key, list);
					}
					list.add(data);
					this.keep(data);
					while (list.size() > 8) {
						this.drop(list.remove(1));
					}
				}
			}
			case MAP -> this.put(this.maps, op.key, data);
			case PLAYER_SAMPLE -> this.sample = this.replace(this.sample, data);
			case EQUIP_SAMPLE -> this.put(this.equipSamples, (Integer) op.key, data);
			case MISC -> this.bounded(this.misc, data, MISC_LIMIT);
		}
	}

	/** The byte count after the world was thrown away: what is left is the session-wide state. */
	private void recount() {
		this.bytes = 0L;
		if (this.login != null) {
			this.keep(this.login);
		}
		if (this.respawn != null) {
			this.keep(this.respawn);
		}
		this.globals.values().forEach(this::keep);
		this.playerInfo.forEach(this::keep);
		this.scoreList.forEach(this::keep);
		this.scores.values().forEach(this::keep);
	}

	/** One frame of the rebuilt state. */
	record Out(int type, byte[] data) {
	}

	/** The frames that rebuild the state, in an order the client accepts. */
	List<Out> emit(int playType, int sampleType, int equipType) {
		List<Out> out = new ArrayList<>();
		if (this.login != null) {
			out.add(new Out(playType, this.login));
		}
		if (this.respawn != null) {
			out.add(new Out(playType, this.respawn));
		}
		for (byte[] g : this.globals.values()) {
			out.add(new Out(playType, g));
		}
		for (byte[] p : this.playerInfo) {
			out.add(new Out(playType, p));
		}
		for (byte[] s : this.scoreList) {
			out.add(new Out(playType, s));
		}
		for (byte[] s : this.scores.values()) {
			out.add(new Out(playType, s));
		}
		for (Chunk c : this.chunks.values()) {
			out.add(new Out(playType, c.chunk));
			for (byte[] u : c.updates) {
				out.add(new Out(playType, u));
			}
		}
		for (Entity e : this.entities.values()) {
			if (e.spawn == null) {
				continue;
			}
			add(out, playType, e.spawn);
			add(out, playType, e.firstData);
			e.data.forEach(d -> add(out, playType, d));
			e.equipment.forEach(d -> add(out, playType, d));
			e.attributes.forEach(d -> add(out, playType, d));
			add(out, playType, e.absolute);
			e.moves.forEach(d -> add(out, playType, d));
			add(out, playType, e.head);
			add(out, playType, e.motion);
			e.effects.values().forEach(d -> add(out, playType, d));
		}
		for (Entity e : this.entities.values()) {
			add(out, playType, e.passengers);
			add(out, playType, e.link);
		}
		for (List<byte[]> list : this.bosses.values()) {
			list.forEach(d -> add(out, playType, d));
		}
		for (byte[] m : this.maps.values()) {
			out.add(new Out(playType, m));
		}
		for (byte[] m : this.misc) {
			out.add(new Out(playType, m));
		}
		for (byte[] e : this.equipSamples.values()) {
			out.add(new Out(equipType, e));
		}
		add(out, sampleType, this.sample);
		return out;
	}

	private static void add(List<Out> out, int type, byte[] data) {
		if (data != null) {
			out.add(new Out(type, data));
		}
	}
}
