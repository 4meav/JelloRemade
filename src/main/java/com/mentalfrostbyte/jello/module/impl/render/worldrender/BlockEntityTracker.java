package com.mentalfrostbyte.jello.module.impl.render.worldrender;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Replaces 1.16 {@code World.loadedTileEntityList}, which 26.x no longer has. Tracks client block entities through
 * Fabric's load/unload callbacks. Fabric events cannot be unregistered, so this registers once, on first use, and
 * stays cheap while no module reads it.
 */
public final class BlockEntityTracker {
    private static final Set<BlockEntity> LOADED = ConcurrentHashMap.newKeySet();
    private static volatile boolean registered;

    private BlockEntityTracker() {
    }

    /** Call from a module's {@code onEnable}. Block entities loaded before the first call are missed until reload. */
    public static synchronized void ensureRegistered() {
        if (registered) {
            return;
        }
        registered = true;
        ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((blockEntity, level) -> LOADED.add(blockEntity));
        ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((blockEntity, level) -> LOADED.remove(blockEntity));
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> LOADED.clear());
    }

    /** Live view; iterate on the render or client thread. Entries whose level was unloaded are dropped by Fabric. */
    public static Collection<BlockEntity> loaded() {
        return Collections.unmodifiableSet(LOADED);
    }
}
