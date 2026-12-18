package com.mentalfrostbyte.jello.network.ping;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.network.NetModels.PartyPing;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PingWireTest {
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID MIRA = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    void sendCarriesKindTargetAndFar() {
        PartyPing ping = new PartyPing(ID, ME, PingKind.DANGER, "minecraft:overworld", 1.5, 64, -3.5, "play.example.net",
                PingTarget.entity("minecraft:zombie", 42), true, 0, 8_000, false);
        JsonObject out = PingWire.send(ping);
        assertEquals("ping", out.get("type").getAsString());
        assertEquals(ID.toString(), out.get("id").getAsString());
        assertEquals("danger", out.get("kind").getAsString());
        assertEquals("minecraft:overworld", out.get("dim").getAsString());
        assertEquals(1.5, out.get("x").getAsDouble());
        assertEquals("play.example.net", out.get("server").getAsString());
        assertTrue(out.get("far").getAsBoolean());
        JsonObject target = out.getAsJsonObject("target");
        assertEquals("entity", target.get("what").getAsString());
        assertEquals("minecraft:zombie", target.get("key").getAsString());
        assertEquals(42, target.get("entity").getAsInt());
        assertFalse(target.has("count"));
        assertFalse(out.has("from"));
    }

    @Test
    void sendLeavesOutWhatIsNotThere() {
        PartyPing ping = new PartyPing(ID, ME, PingKind.GO, "minecraft:overworld", 0, 70, 0, "", null, false, 0, 15_000, false);
        JsonObject out = PingWire.send(ping);
        assertFalse(out.has("server"));
        assertFalse(out.has("target"));
        assertFalse(out.has("far"));
    }

    @Test
    void onMyWayNamesThePingItJoins() {
        PartyPing omw = new PartyPing(ID, ME, PingKind.OMW, "minecraft:overworld", 0, 70, 0, "", PingTarget.joining(MIRA), false,
                0, 15_000, false);
        JsonObject target = PingWire.send(omw).getAsJsonObject("target");
        assertEquals("ping", target.get("what").getAsString());
        assertEquals(MIRA.toString(), target.get("ping").getAsString());
        assertEquals(MIRA, omw.joins());
    }

    @Test
    void clearIsTheIdOrAll() {
        assertEquals(ID.toString(), PingWire.clear(ID).get("id").getAsString());
        assertEquals("ping.clear", PingWire.clear(null).get("type").getAsString());
        assertFalse(PingWire.clear(null).has("id"));
    }

    @Test
    void readTakesTheServersLifetime() {
        PartyPing ping = PingWire.read(json("""
                {"type":"ping","id":"%s","from":"%s","kind":"loot","dim":"minecraft:overworld","x":10.5,"y":64,"z":-2.5,
                 "server":"play.example.net","target":{"what":"item","key":"minecraft:diamond","entity":7,"count":3},
                 "at":1000,"expires_at":31000}""".formatted(ID, MIRA)), 5_000L);
        assertNotNull(ping);
        assertEquals(ID, ping.id());
        assertEquals(MIRA, ping.from());
        assertEquals(PingKind.LOOT, ping.kind());
        assertEquals(30_000L, ping.showMillis());
        assertEquals(5_000L, ping.at());
        assertEquals(35_000L, ping.expiresAt());
        assertEquals(PingTarget.What.ITEM, ping.target().what());
        assertEquals(3, ping.target().count());
        assertEquals(7, ping.target().entity());
        assertFalse(ping.local());
    }

    @Test
    void readUnderstandsTheOldShape() {
        PartyPing ping = PingWire.read(json("""
                {"type":"ping","from":"%s","dim":"minecraft:overworld","x":1,"y":2,"z":3,"server":""}""".formatted(MIRA)), 100L);
        assertNotNull(ping);
        assertEquals(PingKind.GO, ping.kind());
        assertEquals(PartyPing.SHOW_MILLIS, ping.showMillis());
        assertNull(ping.target());
        assertFalse(ping.far());
    }

    @Test
    void readCapsALongLifetimeAndDropsBadParts() {
        PartyPing ping = PingWire.read(json("""
                {"from":"%s","kind":"party_hat","dim":"minecraft:overworld","x":"x","at":1,"expires_at":999999999,
                 "target":{"what":"block","key":"Not A Key!"}}""".formatted(MIRA)), 0L);
        assertNotNull(ping);
        assertEquals(PingKind.GO, ping.kind());
        assertEquals(PingWire.MAX_SHOW_MILLIS, ping.showMillis());
        assertEquals(0.0, ping.x());
        assertNull(ping.target().key());
        assertNull(PingWire.read(json("{\"kind\":\"go\"}"), 0L));
        assertNull(PingWire.read(null, 0L));
    }

    @Test
    void readLiveKeepsOnlyTheTimeLeft() {
        JsonObject o = json("""
                {"id":"%s","from":"%s","kind":"help","dim":"minecraft:overworld","at":1000,"expires_at":31000}"""
                .formatted(ID, MIRA));
        PartyPing ping = PingWire.readLive(o, 500L, 21_000L);
        assertNotNull(ping);
        assertEquals(10_000L, ping.showMillis());
        assertEquals(500L, ping.at());
        assertNull(PingWire.readLive(o, 500L, 40_000L));
        // no server time: the whole lifetime
        assertEquals(30_000L, PingWire.readLive(o, 500L, 0L).showMillis());
    }

    @Test
    void readClearNeedsBoth() {
        PingWire.Cleared cleared = PingWire.readClear(json("{\"from\":\"%s\",\"id\":\"%s\"}".formatted(MIRA, ID)));
        assertNotNull(cleared);
        assertEquals(MIRA, cleared.from());
        assertEquals(ID, cleared.id());
        assertNull(PingWire.readClear(json("{\"from\":\"%s\"}".formatted(MIRA))));
    }

    @Test
    void kindsRoundTrip() {
        for (PingKind kind : PingKind.values()) {
            assertEquals(kind, PingKind.byWire(kind.wire()));
        }
        assertNull(PingKind.byWire("nope"));
        assertNull(PingKind.byWire(null));
    }
}
