package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashSet;
import java.util.Set;

/**
 * New (Meteor parity, P1): finds chunks with many storage blocks and turns each into a STASH waypoint (C6), so the
 * Maps screen and {@code .waypoint goto} can path there in one click (C5).
 * <p>Hook: Fabric {@code ClientChunkEvents.CHUNK_LOAD} (main thread, after the chunk's block entities are set; verify
 * in runClient). A chunk is reported once per world, and never when a STASH waypoint already sits in it (the store
 * persists across sessions). Unlike NewChunks it does not guess chunk age.
 */
public class StashFinder extends Module {
	private static final int STASH_COLOR = 0xFFFFAA00;
	private static boolean hooksRegistered;

	private final BlockListSetting storage;
	private final NumberSetting<Float> minimum;
	private final BooleanSetting addWaypoints;
	private final Set<ChunkPos> reported = new HashSet<>();

	public StashFinder() {
		super(ModuleCategory.WORLD, "StashFinder", "Finds chunks full of storage blocks and saves them as waypoints");
		this.registerSetting(this.storage = new BlockListSetting("Storage blocks", "Blocks that count as storage",
			Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL, Blocks.SHULKER_BOX, Blocks.ENDER_CHEST, Blocks.HOPPER,
			Blocks.DISPENSER, Blocks.DROPPER, Blocks.FURNACE));
		this.registerSetting(this.minimum = new NumberSetting<>("Minimum", "Storage blocks in a chunk to count as a stash", 6.0F, 1.0F, 64.0F, 1.0F));
		this.registerSetting(this.addWaypoints = new BooleanSetting("Add waypoints", "Create a STASH waypoint for each find", true));
		registerHooks();
	}

	private static synchronized void registerHooks() {
		if (hooksRegistered) {
			return;
		}
		hooksRegistered = true;
		ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
			StashFinder module = Client.getInstance().getModule(StashFinder.class);
			if (module != null && module.isEnabled()) {
				module.scan(level, chunk);
			}
		});
	}

	@Override
	public void onDisable() {
		this.reported.clear();
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		this.reported.clear();
	}

	private void scan(ClientLevel level, LevelChunk chunk) {
		ChunkPos chunkPos = chunk.getPos();
		if (this.reported.contains(chunkPos)) {
			return;
		}

		int count = 0;
		long sumX = 0;
		long sumY = 0;
		long sumZ = 0;
		for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
			if (this.isStorage(blockEntity)) {
				BlockPos pos = blockEntity.getBlockPos();
				count++;
				sumX += pos.getX();
				sumY += pos.getY();
				sumZ += pos.getZ();
			}
		}
		if (count < Math.round(this.minimum.getCurrentValue())) {
			return;
		}

		this.reported.add(chunkPos);
		BlockPos center = new BlockPos((int) (sumX / count), (int) (sumY / count), (int) (sumZ / count));
		String name = "Stash (" + count + ")";

		if (this.addWaypoints.getCurrentValue()) {
			WaypointStore store = WaypointStore.current();
			boolean known = store.inDimension(level.dimension()).stream()
				.anyMatch(waypoint -> waypoint.type() == Waypoint.Type.STASH && ChunkPos.containing(waypoint.pos()).equals(chunkPos));
			if (!known) {
				store.add(Waypoint.create(name, center, level.dimension(), STASH_COLOR, WaypointIcons.STASH, Waypoint.Type.STASH));
			}
		}

		if (Client.getInstance().notificationManager != null) {
			Client.getInstance().notificationManager.send(new Notification("StashFinder",
				JelloText.t("modtext.stashfinder.found", "{0} storage blocks at {1}, {2}", count, center.getX(), center.getZ())));
		}
	}

	private boolean isStorage(BlockEntity blockEntity) {
		var block = blockEntity.getBlockState().getBlock();
		// Every shulker colour counts when the plain shulker box is in the list.
		return this.storage.contains(block)
			|| (this.storage.contains(Blocks.SHULKER_BOX) && block instanceof net.minecraft.world.level.block.ShulkerBoxBlock);
	}
}
