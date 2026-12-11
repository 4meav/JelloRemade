package com.mentalfrostbyte.jello.waypoint;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.UUID;

/**
 * C6 exactly as the plan sketches it, plus two "with" helpers the edit card needs (records are immutable;
 * the store replaces by id). icon is a key from {@link WaypointIcons}.
 */
public record Waypoint(UUID id, String name, BlockPos pos, boolean yKnown, ResourceKey<Level> dim, int color, String icon, Type type, boolean visible) {

    public enum Type { MANUAL, DEATH, LOGOUT, PORTAL, STASH }

    public Waypoint withName(String name) {
        return new Waypoint(this.id, name, this.pos, this.yKnown, this.dim, this.color, this.icon, this.type, this.visible);
    }

    public Waypoint withLook(int color, String icon) {
        return new Waypoint(this.id, this.name, this.pos, this.yKnown, this.dim, color, icon, this.type, this.visible);
    }

    public Waypoint withPos(BlockPos pos, boolean yKnown) {
        return new Waypoint(this.id, this.name, pos, yKnown, this.dim, this.color, this.icon, this.type, this.visible);
    }

    public Waypoint withVisible(boolean visible) {
        return new Waypoint(this.id, this.name, this.pos, this.yKnown, this.dim, this.color, this.icon, this.type, visible);
    }
}
