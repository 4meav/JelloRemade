package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.jello.network.ServerRules;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which row of "World made in" a version belongs to, and where Jello Legit keeps predicted land off. */
class SeedVersionTest {
    @Test
    void readsWhatServersSay() {
        assertEquals("1.21.4", SeedVersion.number("Paper 1.21.4"));
        assertEquals("1.21.4", SeedVersion.number("Velocity 1.8 - 1.21.4"));
        assertEquals("26.4.1", SeedVersion.number("26.4.1"));
        assertEquals("1.20", SeedVersion.number("1.20"));
        assertNull(SeedVersion.number("Requires a newer client"));
        assertNull(SeedVersion.number(null));
        assertNull(SeedVersion.number("Proxy 3.4.0"), "not a version of the game");
    }

    @Test
    void everyVersionHasItsRow() {
        assertEquals(SeedVersion.V26_3, SeedVersion.named("26.4.1"));
        assertEquals(SeedVersion.V26_3, SeedVersion.named("26.3"));
        assertEquals(SeedVersion.V26_3, SeedVersion.named("27.1"), "a newer game than this one");
        assertEquals(SeedVersion.V26_2, SeedVersion.named("26.2"));
        assertEquals(SeedVersion.V1_21_5, SeedVersion.named("26.1"));
        assertEquals(SeedVersion.V1_21_5, SeedVersion.named("1.21.11"));
        assertEquals(SeedVersion.V1_21_4, SeedVersion.named("1.21.4"));
        assertEquals(SeedVersion.V1_20, SeedVersion.named("1.21.3"));
        assertEquals(SeedVersion.V1_20, SeedVersion.named("1.20"));
        assertEquals(SeedVersion.V1_19_3, SeedVersion.named("1.19.4"));
        assertEquals(SeedVersion.V1_19, SeedVersion.named("1.19.2"));
        assertEquals(SeedVersion.V1_18, SeedVersion.named("1.18.2"));
        assertEquals(SeedVersion.OLDER, SeedVersion.named("1.17.1"));
        assertEquals(SeedVersion.OLDER, SeedVersion.named("1.8.9"));
        assertNull(SeedVersion.named("Waterfall"));
    }

    @Test
    void olderWorldsPredictNothing() {
        assertFalse(SeedVersion.OLDER.possible());
        assertFalse(SeedVersion.OLDER.structures());
        assertTrue(SeedVersion.V26_3.possible());
        for (SeedVersion version : SeedVersion.values()) {
            assertTrue(!version.structures() || version == SeedVersion.V26_3, "structures only for worlds made by 26.3 or newer");
        }
    }

    @Test
    void legitKeepsItOffWhereMinimapsAre() {
        LocalDate today = LocalDate.now();
        boolean some = false;
        for (ServerRules.Server server : ServerRules.book().servers) {
            ServerRules.Verdict verdict = ServerRules.book().verdict(server, "MiniMap", today);
            assertEquals(verdict != null && verdict.locks(), SeedMap.bans(server, today), server.toString());
            some |= SeedMap.bans(server, today);
        }
        assertTrue(some, "no server of the rules bans minimaps");
        assertFalse(SeedMap.bans(null, today), "a server without rules");
    }
}
