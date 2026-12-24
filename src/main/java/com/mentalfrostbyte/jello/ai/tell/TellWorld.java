package com.mentalfrostbyte.jello.ai.tell;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What Tell Jello looks up in the game: the player's places, blocks, mobs, who is online, the world's height and where
 * the player stands. {@link GameTellWorld} reads Minecraft; tests use a fake. Client thread only.
 */
public interface TellWorld {

    /** One of the player's own saved places (waypoints; party places are not included). */
    record Place(String name, BlockPos pos, boolean yKnown, ResourceKey<Level> dimension, boolean home) {
    }

    enum BlockKind {
        /** No such block. */
        MISSING,
        AIR,
        LIQUID,
        /** Bedrock, barriers, portals: can't be mined. */
        UNBREAKABLE,
        OK
    }

    enum EntityKind {
        MISSING,
        /** An entity that isn't a mob (boats, arrows, items). */
        NOT_MOB,
        MOB
    }

    ResourceKey<Level> dimension();

    /** All of the player's own places in this world or server, every dimension. */
    List<Place> places();

    /** Names of places Jello AI went to lately in this world, most recent first (may hold names not in {@link #places}). */
    List<String> recentPlaces();

    BlockKind blockKind(String blockId);

    /** The block's name for a label ("Iron Ore"); the id when unknown. */
    String blockName(String blockId);

    EntityKind entityKind(String entityId);

    /** The entity type's name for a label ("Zombie"). */
    String entityName(String entityId);

    /** Names in the player list now, the player included. */
    List<String> onlinePlayers();

    /** The player's own name. */
    String selfName();

    /** The chest "the chest" means for a put or a take of {@code items} (all when empty); null when there is none. */
    @Nullable Place chest(boolean take, List<String> items);

    /** What the player's storage room is called. */
    default String storage() {
        return com.mentalfrostbyte.jello.i18n.JelloText.t("ai.storage.name", "Storage");
    }

    /** The name of the schematic placed in this world, or null. */
    default @Nullable String schematic() {
        return null;
    }

    /** Lowest block Y in this dimension. */
    int minY();

    /** One above the highest block Y in this dimension. */
    int maxY();

    /** The block the player's feet are in. */
    BlockPos feet();

    /** The horizontal way the player faces. */
    Direction facing();

    /** The name of the building design that is up ({@code ai.design.Designer}), or null. */
    default @Nullable String design() {
        return null;
    }

    /** "pickaxe: iron, free slots: 5-9, torches: yes, food: yes", or null when not in a world. */
    @Nullable String inventorySummary();
}
