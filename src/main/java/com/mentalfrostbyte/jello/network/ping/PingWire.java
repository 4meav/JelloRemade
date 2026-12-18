package com.mentalfrostbyte.jello.network.ping;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.network.NetJson;
import com.mentalfrostbyte.jello.network.NetModels.PartyPing;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * Pings on the wire ({@code network/PROTOCOL.md}, "Pings"): the {@code ping} and {@code ping.clear} a client sends, and
 * the {@code ping} a member's client gets (also in {@code ready.pings}). Reading is tolerant: a missing or mistyped field
 * reads as the plain "pinged here" of an older server.
 */
public final class PingWire {
    /** No ping shows longer than this, whatever the server says. */
    public static final long MAX_SHOW_MILLIS = 60_000L;

    private PingWire() {
    }

    /** The {@code ping} message for one of the player's pings. */
    public static JsonObject send(PartyPing ping) {
        return NetJson.of("type", "ping", "id", ping.id().toString(), "kind", ping.kind().wire(),
                "dim", ping.dimension(), "x", ping.x(), "y", ping.y(), "z", ping.z(),
                "server", ping.server().isEmpty() ? null : ping.server(),
                "target", ping.target() == null ? null : target(ping.target()),
                "far", ping.far() ? Boolean.TRUE : null);
    }

    /** Takes back one of the player's pings, or all of them ({@code id} null). */
    public static JsonObject clear(@Nullable UUID id) {
        return NetJson.of("type", "ping.clear", "id", id == null ? null : id.toString());
    }

    static JsonObject target(PingTarget target) {
        return NetJson.of("what", target.what().wire(), "key", target.key(), "entity", target.entity(),
                "uuid", target.uuid() == null ? null : target.uuid().toString(),
                "count", target.count() > 0 ? target.count() : null,
                "ping", target.ping() == null ? null : target.ping().toString());
    }

    /**
     * A member's ping, timed from {@code now} (this PC's clock) for as long as the server gave it ({@code expires_at} -
     * {@code at}). Null without a sender. A ping without an id (an older server) gets one; an unknown kind is Go here.
     */
    public static @Nullable PartyPing read(@Nullable JsonObject o, long now) {
        UUID from = NetJson.uuid(o, "from");
        if (o == null || from == null) {
            return null;
        }
        UUID id = NetJson.uuid(o, "id");
        PingKind kind = PingKind.byWire(NetJson.str(o, "kind"));
        long at = NetJson.num(o, "at", 0);
        long expires = NetJson.num(o, "expires_at", 0);
        long show = at > 0 && expires > at ? Math.min(MAX_SHOW_MILLIS, expires - at) : PartyPing.SHOW_MILLIS;
        return new PartyPing(id == null ? UUID.randomUUID() : id, from, kind == null ? PingKind.GO : kind,
                NetJson.str(o, "dim", ""), NetJson.real(o, "x", 0), NetJson.real(o, "y", 0), NetJson.real(o, "z", 0),
                NetJson.str(o, "server", ""), readTarget(NetJson.obj(o, "target")), NetJson.bool(o, "far", false), now,
                show, false);
    }

    /**
     * A ping that was already live (in {@code ready.pings}): it shows for the time it has left by the server's clock
     * ({@code expires_at} - {@code server_time}), or its whole lifetime without one.
     */
    public static @Nullable PartyPing readLive(@Nullable JsonObject o, long now, long serverTime) {
        PartyPing ping = read(o, now);
        long expires = NetJson.num(o, "expires_at", 0);
        if (ping == null || serverTime <= 0 || expires <= 0) {
            return ping;
        }
        long left = Math.min(ping.showMillis(), expires - serverTime);
        return left <= 0 ? null : ping.lasting(now, left);
    }

    static @Nullable PingTarget readTarget(@Nullable JsonObject o) {
        PingTarget.What what = PingTarget.What.byWire(NetJson.str(o, "what"));
        if (o == null || what == null) {
            return null;
        }
        Integer entity = o.has("entity") && o.get("entity").isJsonPrimitive() ? (int) NetJson.num(o, "entity", 0) : null;
        return new PingTarget(what, NetJson.str(o, "key"), entity, NetJson.uuid(o, "uuid"), (int) NetJson.num(o, "count", 0),
                NetJson.uuid(o, "ping"));
    }

    /** A {@code ping.clear}: who and which, or null when either is missing. */
    public static @Nullable Cleared readClear(@Nullable JsonObject o) {
        UUID from = NetJson.uuid(o, "from");
        UUID id = NetJson.uuid(o, "id");
        return from == null || id == null ? null : new Cleared(from, id);
    }

    public record Cleared(UUID from, UUID id) {
    }
}
