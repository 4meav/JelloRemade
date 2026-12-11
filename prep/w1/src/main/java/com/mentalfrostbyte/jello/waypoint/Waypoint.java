package com.mentalfrostbyte.jello.waypoint;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * C6: one waypoint (MIGRATION_PLAN §3.3). Immutable; change it with the {@code with*} methods and
 * {@link WaypointStore#update}.
 *
 * @param id        stable identity, survives renames and moves
 * @param name      display name
 * @param pos       block position; when {@code yKnown} is false only X/Z mean anything (Y is a guess, usually 64)
 * @param yKnown    false for map clicks, chat links without Y and waypoints imported from the old client
 * @param dimension e.g. {@code Level.OVERWORLD}; modded dimensions are kept as-is
 * @param color     ARGB
 * @param icon      icon id: "pin" (default), "skull", "portal", "chest", "home", "logout", "star"
 * @param type      what created it
 * @param visible   shown in the world and on the minimap
 * @param createdAt {@code System.currentTimeMillis()} at creation
 * @param linkedId  for PORTAL waypoints, the portal at the other end (recorded on the dimension change); else null
 */
public record Waypoint(
        UUID id,
        String name,
        BlockPos pos,
        boolean yKnown,
        ResourceKey<Level> dimension,
        int color,
        String icon,
        Type type,
        boolean visible,
        long createdAt,
        @Nullable UUID linkedId
) {
    public enum Type {
        /** Added by the user (Maps screen, command, minimap). */
        MANUAL,
        /** Saved on death; the last 5 are kept, removed on arrival or when walked within 4 blocks. */
        DEATH,
        /** Where another player was last seen when they logged out or left render distance. */
        LOGOUT,
        /** A nether or end portal the player went through; used to route cross-dimension gotos. */
        PORTAL,
        /** Found by StashFinder. */
        STASH
    }

    public static final String DEFAULT_ICON = "pin";

    public Waypoint {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(dimension, "dimension");
        name = name == null ? "" : name;
        icon = icon == null || icon.isEmpty() ? DEFAULT_ICON : icon;
        type = type == null ? Type.MANUAL : type;
        pos = pos.immutable();
    }

    /** A new visible waypoint with a random id, created now. */
    public static Waypoint create(String name, BlockPos pos, boolean yKnown, ResourceKey<Level> dimension, int color, Type type) {
        return new Waypoint(UUID.randomUUID(), name, pos, yKnown, dimension, color, iconFor(type), type, true,
                System.currentTimeMillis(), null);
    }

    public static String iconFor(Type type) {
        return switch (type) {
            case DEATH -> "skull";
            case LOGOUT -> "logout";
            case PORTAL -> "portal";
            case STASH -> "chest";
            case MANUAL -> DEFAULT_ICON;
        };
    }

    /**
     * This waypoint's position seen from {@code viewDimension}: the same position in its own dimension, ×8 or ÷8
     * between Overworld and Nether ({@link WaypointCoords}), empty for any other pair (End, modded).
     */
    public Optional<BlockPos> positionIn(ResourceKey<Level> viewDimension) {
        return WaypointCoords.convert(this.pos, this.dimension, viewDimension);
    }

    public Waypoint withName(String value) {
        return new Waypoint(this.id, value, this.pos, this.yKnown, this.dimension, this.color, this.icon, this.type, this.visible, this.createdAt, this.linkedId);
    }

    public Waypoint withPos(BlockPos value, boolean valueYKnown) {
        return new Waypoint(this.id, this.name, value, valueYKnown, this.dimension, this.color, this.icon, this.type, this.visible, this.createdAt, this.linkedId);
    }

    public Waypoint withDimension(ResourceKey<Level> value) {
        return new Waypoint(this.id, this.name, this.pos, this.yKnown, value, this.color, this.icon, this.type, this.visible, this.createdAt, this.linkedId);
    }

    public Waypoint withColor(int value) {
        return new Waypoint(this.id, this.name, this.pos, this.yKnown, this.dimension, value, this.icon, this.type, this.visible, this.createdAt, this.linkedId);
    }

    public Waypoint withIcon(String value) {
        return new Waypoint(this.id, this.name, this.pos, this.yKnown, this.dimension, this.color, value, this.type, this.visible, this.createdAt, this.linkedId);
    }

    public Waypoint withType(Type value) {
        return new Waypoint(this.id, this.name, this.pos, this.yKnown, this.dimension, this.color, this.icon, value, this.visible, this.createdAt, this.linkedId);
    }

    public Waypoint withVisible(boolean value) {
        return new Waypoint(this.id, this.name, this.pos, this.yKnown, this.dimension, this.color, this.icon, this.type, value, this.createdAt, this.linkedId);
    }

    public Waypoint withLinkedId(@Nullable UUID value) {
        return new Waypoint(this.id, this.name, this.pos, this.yKnown, this.dimension, this.color, this.icon, this.type, this.visible, this.createdAt, value);
    }
}
