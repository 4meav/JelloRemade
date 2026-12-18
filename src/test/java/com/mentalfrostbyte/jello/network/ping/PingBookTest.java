package com.mentalfrostbyte.jello.network.ping;

import com.mentalfrostbyte.jello.network.NetModels.PartyPing;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PingBookTest {
    private static final UUID ME = new UUID(0, 1);
    private static final UUID MIRA = new UUID(0, 2);
    private static final UUID ALT = new UUID(0, 3);

    private final PingBook book = new PingBook();
    private long ids;

    private PartyPing ping(UUID from, PingKind kind, long at) {
        return new PartyPing(new UUID(1, ++this.ids), from, kind, "minecraft:overworld", 0, 64, 0, "", null, false, at,
                kind.lifetimeMillis(), false);
    }

    private PartyPing omw(UUID from, PartyPing joined, long at) {
        return new PartyPing(new UUID(1, ++this.ids), from, PingKind.OMW, joined.dimension(), joined.x(), joined.y(),
                joined.z(), "", PingTarget.joining(joined.id()), false, at, joined.expiresAt() - at, false);
    }

    @Test
    void aFourthPingReplacesTheOldest() {
        PartyPing a = ping(MIRA, PingKind.GO, 0);
        PartyPing b = ping(MIRA, PingKind.LOOK, 10);
        PartyPing c = ping(MIRA, PingKind.LOOT, 20);
        PartyPing d = ping(MIRA, PingKind.DANGER, 30);
        this.book.put(a, 0);
        this.book.put(b, 10);
        this.book.put(c, 20);
        PartyPing other = ping(ALT, PingKind.GO, 25);
        this.book.put(other, 25);
        List<PartyPing> gone = this.book.put(d, 30);
        assertEquals(List.of(a), gone);
        assertEquals(List.of(b, c, other, d), this.book.live(30));
    }

    @Test
    void pingsExpireOnTheirOwnTime() {
        PartyPing danger = ping(MIRA, PingKind.DANGER, 0);
        PartyPing loot = ping(MIRA, PingKind.LOOT, 0);
        this.book.put(danger, 0);
        this.book.put(loot, 0);
        assertEquals(2, this.book.live(7_999).size());
        assertEquals(List.of(loot), this.book.live(8_000));
        assertTrue(this.book.live(30_000).isEmpty());
    }

    @Test
    void theSameIdIsAnUpdate() {
        PartyPing go = ping(MIRA, PingKind.GO, 0);
        this.book.put(go, 0);
        PartyPing danger = new PartyPing(go.id(), MIRA, PingKind.DANGER, go.dimension(), go.x(), go.y(), go.z(), "", null,
                false, 100, PingKind.DANGER.lifetimeMillis(), false);
        assertTrue(this.book.put(danger, 100).isEmpty());
        assertEquals(List.of(danger), this.book.live(100));
        // someone else's id is not theirs to change
        PartyPing stolen = new PartyPing(go.id(), ALT, PingKind.HELP, go.dimension(), 0, 0, 0, "", null, false, 100, 30_000,
                false);
        this.book.put(stolen, 120);
        assertEquals(PingKind.DANGER, this.book.get(go.id()).kind());
    }

    @Test
    void clearingAPingEndsItsOnMyWays() {
        PartyPing go = ping(MIRA, PingKind.GO, 0);
        this.book.put(go, 0);
        PartyPing mine = omw(ME, go, 100);
        PartyPing alts = omw(ALT, go, 200);
        this.book.put(mine, 100);
        this.book.put(alts, 200);
        assertEquals(List.of(mine, alts), this.book.onTheWay(go.id(), 300));
        assertEquals(mine, this.book.onTheWay(go.id(), ME, 300));
        List<PartyPing> gone = this.book.clear(go.id());
        assertEquals(3, gone.size());
        assertTrue(this.book.live(300).isEmpty());
    }

    @Test
    void anOnMyWayEndsWithItsPing() {
        PartyPing look = ping(MIRA, PingKind.LOOK, 0);
        this.book.put(look, 0);
        PartyPing mine = omw(ME, look, 4_000);
        this.book.put(mine, 4_000);
        assertEquals(look.expiresAt(), mine.expiresAt());
        assertTrue(this.book.live(10_000).isEmpty());
    }

    @Test
    void onMyWayJoinsTheNewestPartyPingFromTheLast15Seconds() {
        PartyPing old = ping(MIRA, PingKind.LOOT, 0);
        PartyPing newer = ping(ALT, PingKind.GO, 5_000);
        PartyPing mine = ping(ME, PingKind.GO, 6_000);
        this.book.put(old, 0);
        this.book.put(newer, 5_000);
        this.book.put(mine, 6_000);
        assertEquals(newer, this.book.newestFromOthers(ME, 6_000));
        assertNull(this.book.newestFromOthers(ME, 20_001));
    }

    @Test
    void theFeedShowsTheLastFourFor6Seconds() {
        for (int i = 0; i < 6; i++) {
            this.book.put(ping(i % 2 == 0 ? MIRA : ALT, PingKind.LOOT, i * 100L), i * 100L);
        }
        List<PingBook.Arrival> feed = this.book.feed(600);
        assertEquals(4, feed.size());
        assertEquals(500L, feed.get(0).at());
        assertEquals(200L, feed.get(3).at());
        assertEquals(1, this.book.feed(6_450).size());
        assertTrue(this.book.feed(6_600).isEmpty());
    }

    @Test
    void restoredPingsSkipTheFeed() {
        PartyPing go = ping(MIRA, PingKind.GO, 0);
        this.book.restore(go, 0);
        assertNotNull(this.book.get(go.id()));
        assertTrue(this.book.feed(0).isEmpty());
    }

    @Test
    void clearIfKeepsLocalPings() {
        PartyPing party = ping(MIRA, PingKind.GO, 0);
        PartyPing local = new PartyPing(new UUID(9, 9), ME, PingKind.GO, "minecraft:overworld", 0, 0, 0, "", null, false, 0,
                15_000, true);
        this.book.put(party, 0);
        this.book.put(local, 0);
        this.book.clearIf(ping -> !ping.local());
        assertEquals(List.of(local), this.book.live(0));
    }
}
