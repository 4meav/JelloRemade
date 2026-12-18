package com.mentalfrostbyte.jello.network.ping;

import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * What a ping was aimed at. Never free text: {@code key} is a registry id that each client translates.
 *
 * @param key    a registry id such as {@code minecraft:zombie} or {@code minecraft:chest}, or null
 * @param entity the entity id on the sender's server, for following it
 * @param uuid   a player's uuid
 * @param count  a dropped stack's size, 0 when not an item
 * @param ping   On my way only: the ping it joins
 */
public record PingTarget(What what, @Nullable String key, @Nullable Integer entity, @Nullable UUID uuid, int count,
                         @Nullable UUID ping) {
    /** The server's rule for {@code key}: {@code namespace:path}, lower case, at most 96 characters. */
    private static final Pattern KEY = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");
    public static final int KEY_MAX = 96;
    public static final int COUNT_MAX = 999;

    public enum What {
        BLOCK("block"), ENTITY("entity"), PLAYER("player"), ITEM("item"), PING("ping"), SELF("self");

        private final String wire;

        What(String wire) {
            this.wire = wire;
        }

        public String wire() {
            return this.wire;
        }

        public static @Nullable What byWire(@Nullable String wire) {
            for (What what : values()) {
                if (what.wire.equals(wire)) {
                    return what;
                }
            }
            return null;
        }
    }

    public PingTarget {
        if (key != null && (key.length() > KEY_MAX || !KEY.matcher(key).matches())) {
            key = null;
        }
        count = Math.max(0, Math.min(COUNT_MAX, count));
        if (what != What.PING) {
            ping = null;
        }
    }

    public static PingTarget block(String key) {
        return new PingTarget(What.BLOCK, key, null, null, 0, null);
    }

    public static PingTarget entity(String key, int entity) {
        return new PingTarget(What.ENTITY, key, entity, null, 0, null);
    }

    public static PingTarget player(UUID uuid, int entity) {
        return new PingTarget(What.PLAYER, "minecraft:player", entity, uuid, 0, null);
    }

    public static PingTarget item(String key, int entity, int count) {
        return new PingTarget(What.ITEM, key, entity, null, count, null);
    }

    public static PingTarget joining(UUID ping) {
        return new PingTarget(What.PING, null, null, null, 0, ping);
    }

    public static PingTarget self() {
        return new PingTarget(What.SELF, null, null, null, 0, null);
    }

    /** Whether the ping is on something that moves (and may be followed). */
    public boolean moves() {
        return this.entity != null && (this.what == What.ENTITY || this.what == What.PLAYER || this.what == What.ITEM);
    }
}
