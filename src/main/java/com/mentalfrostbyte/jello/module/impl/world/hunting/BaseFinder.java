package com.mentalfrostbyte.jello.module.impl.world.hunting;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Finds chunks with blocks that players place and the world never generates (Jello 6, lane j6-world): ender chests,
 * beacons, shulker boxes, redstone parts and so on. A loaded chunk with at least "Minimum" of them is reported once in
 * chat and, with "Add waypoints", saved as a flag waypoint (shown on the map and the HUD like any other). Chunks are
 * scanned a few per tick as they load; sections whose palette has none of the blocks are skipped. StashFinder does the
 * same for storage blocks.
 */
public class BaseFinder extends Module {
	private static final int BASE_COLOR = 0xFFE05A5A;
	private static final int CHUNKS_PER_TICK = 2;
	private static final int MAX_QUEUE = 2048;
	private static boolean hooksRegistered;

	private final BlockListSetting blocks;
	private final NumberSetting<Float> minimum;
	private final BooleanSetting addWaypoints;
	private final BooleanSetting chat;

	private final ArrayDeque<ChunkPos> queue = new ArrayDeque<>();
	private final Set<ChunkPos> queued = new HashSet<>();
	private final Set<ChunkPos> reported = new HashSet<>();

	public BaseFinder() {
		super(ModuleCategory.WORLD, "BaseFinder", "Finds chunks with blocks that players place");
		this.registerSetting(this.blocks = new BlockListSetting("Blocks", "Blocks that mean a player was here",
				Blocks.ENDER_CHEST, Blocks.BEACON, Blocks.SHULKER_BOX, Blocks.ENCHANTING_TABLE, Blocks.ANVIL, Blocks.CHIPPED_ANVIL,
				Blocks.DAMAGED_ANVIL, Blocks.HOPPER, Blocks.OBSERVER, Blocks.PISTON, Blocks.STICKY_PISTON, Blocks.REPEATER,
				Blocks.COMPARATOR, Blocks.CRAFTER, Blocks.NETHER_PORTAL, Blocks.RESPAWN_ANCHOR, Blocks.CONDUIT,
				Blocks.NETHERITE_BLOCK, Blocks.DIAMOND_BLOCK, Blocks.EMERALD_BLOCK, Blocks.SEA_LANTERN, Blocks.REDSTONE_LAMP));
		this.registerSetting(this.minimum = new NumberSetting<>("Minimum", "Blocks in a chunk to report it", 3.0F, 1.0F, 64.0F, 1.0F));
		this.registerSetting(this.addWaypoints = new BooleanSetting("Add waypoints", "Save a flag waypoint for each find", true));
		this.registerSetting(this.chat = new BooleanSetting("Chat", "Say each find in chat", true));
		registerHooks();
	}

	private static synchronized void registerHooks() {
		if (hooksRegistered) {
			return;
		}
		hooksRegistered = true;
		ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
			BaseFinder module = Client.getInstance().getModule(BaseFinder.class);
			if (module != null && module.isEnabled()) {
				module.enqueue(chunk.getPos());
			}
		});
	}

	@Override
	public void onEnable() {
		// Chunks already loaded when the module is turned on are scanned too.
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			return;
		}
		int radius = mc.options.getEffectiveRenderDistance();
		ChunkPos centre = mc.player.chunkPosition();
		for (int x = -radius; x <= radius; x++) {
			for (int z = -radius; z <= radius; z++) {
				this.enqueue(new ChunkPos(centre.x() + x, centre.z() + z));
			}
		}
	}

	@Override
	public void onDisable() {
		this.queue.clear();
		this.queued.clear();
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		this.queue.clear();
		this.queued.clear();
		this.reported.clear();
	}

	private void enqueue(ChunkPos pos) {
		if (this.queue.size() < MAX_QUEUE && !this.reported.contains(pos) && this.queued.add(pos)) {
			this.queue.add(pos);
		}
	}

	@EventTarget
	public void onUpdate(EventUpdate event) {
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		for (int i = 0; i < CHUNKS_PER_TICK && !this.queue.isEmpty(); i++) {
			ChunkPos pos = this.queue.poll();
			this.queued.remove(pos);
			if (level.hasChunk(pos.x(), pos.z())) {
				this.scan(level, level.getChunk(pos.x(), pos.z()));
			}
		}
	}

	private void scan(ClientLevel level, LevelChunk chunk) {
		ChunkPos chunkPos = chunk.getPos();
		Predicate<BlockState> marker = this::isMarker;
		int count = 0;
		long sumX = 0;
		long sumY = 0;
		long sumZ = 0;
		LevelChunkSection[] sections = chunk.getSections();
		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];
			if (section.hasOnlyAir() || !section.maybeHas(marker)) {
				continue;
			}
			int baseY = level.getSectionYFromSectionIndex(index) << 4;
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						if (marker.test(section.getBlockState(x, y, z))) {
							count++;
							sumX += chunkPos.getMinBlockX() + x;
							sumY += baseY + y;
							sumZ += chunkPos.getMinBlockZ() + z;
						}
					}
				}
			}
		}
		if (count < Math.round(this.minimum.getCurrentValue())) {
			return;
		}

		this.reported.add(chunkPos);
		BlockPos centre = new BlockPos((int) (sumX / count), (int) (sumY / count), (int) (sumZ / count));
		if (this.addWaypoints.getCurrentValue()) {
			WaypointStore store = WaypointStore.current();
			boolean known = store.inDimension(level.dimension()).stream()
					.anyMatch(waypoint -> WaypointIcons.FLAG.equals(waypoint.icon()) && ChunkPos.containing(waypoint.pos()).equals(chunkPos));
			if (!known) {
				store.add(Waypoint.create("Base (" + count + ")", centre, level.dimension(), BASE_COLOR, WaypointIcons.FLAG, Waypoint.Type.MANUAL));
			}
		}
		if (this.chat.getCurrentValue()) {
			WorldActions.chat(this.getName(), JelloText.t("modtext.basefinder.found", "{0} player blocks at {1}, {2}, {3}", count, centre.getX(), centre.getY(), centre.getZ()));
		}
	}

	private boolean isMarker(BlockState state) {
		Block block = state.getBlock();
		return this.blocks.contains(block) || this.blocks.contains(Blocks.SHULKER_BOX) && block instanceof ShulkerBoxBlock;
	}
}
