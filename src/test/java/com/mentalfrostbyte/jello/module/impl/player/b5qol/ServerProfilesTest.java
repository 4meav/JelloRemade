package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.managers.util.profile.ProfileRules;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerProfilesTest {
    private static Profile profile(String name, String... servers) {
        Profile profile = new Profile(name, new JsonObject());
        profile.servers.addAll(List.of(servers));
        return profile;
    }

    @Test
    void rowsListServersThenSingleplayerThenAnyOther() {
        Profile hypixel = profile("Hypixel", "mc.hypixel.net");
        Profile anarchy = profile("Anarchy", "2b2t.org", PerServer.ANY);
        Profile building = profile("Building", ProfileRules.SINGLEPLAYER);
        List<PerServer.Row> rows = PerServer.rows(List.of(hypixel, anarchy, building));
        assertEquals(List.of("mc.hypixel.net", "2b2t.org", ProfileRules.SINGLEPLAYER, PerServer.ANY),
                rows.stream().map(PerServer.Row::rule).toList());
        assertSame(anarchy, rows.get(1).profile());
        assertSame(building, rows.get(2).profile());
        assertSame(anarchy, rows.get(3).profile());
        assertTrue(rows.get(0).isServer());
        assertFalse(rows.get(3).isServer());
    }

    @Test
    void withNoRulesOnlyTheTwoFixedRowsShowAndKeepCurrent() {
        List<PerServer.Row> rows = PerServer.rows(List.of(profile("Default")));
        assertEquals(2, rows.size());
        assertNull(rows.get(0).profile());
        assertNull(rows.get(1).profile());
    }

    @Test
    void assigningMovesTheRuleToOneProfileAlone() {
        Profile a = profile("A", "smp.example.net");
        Profile b = profile("B");
        List<Profile> changed = PerServer.assign(List.of(a, b), "smp.example.net", b);
        assertEquals(List.of(a, b), changed);
        assertTrue(a.servers.isEmpty());
        assertEquals(List.of("smp.example.net"), b.servers);

        changed = PerServer.assign(List.of(a, b), "smp.example.net", null);
        assertEquals(List.of(b), changed);
        assertTrue(b.servers.isEmpty());
    }

    @Test
    void anyOtherServerMatchesServersButNeverSingleplayer() {
        assertTrue(ProfileRules.matches(PerServer.ANY, "play.example.net:25566"));
        assertFalse(ProfileRules.matches(PerServer.ANY, ProfileRules.SINGLEPLAYER));
        // a server's own rule outranks it
        assertEquals("mc.hypixel.net", ProfileRules.bestMatch(List.of(PerServer.ANY, "mc.hypixel.net"), "mc.hypixel.net"));
    }

    @Test
    void tilesShowTheHostsFirstLetter() {
        assertEquals("H", PerServer.letter("mc.hypixel.net"));
        assertEquals("2", PerServer.letter("2b2t.org"));
        assertEquals("S", PerServer.letter("smp.example.net"));
        assertEquals("E", PerServer.letter("play.example.net:25566"));
    }

    @Test
    void offListsKeepOrderAndReadWhatTheyWrite() {
        OffLists lists = new OffLists(Path.of("unused.json"));
        assertTrue(lists.add(OffLists.When.DEATH, "KillAura"));
        assertTrue(lists.add(OffLists.When.DEATH, "Fly"));
        assertFalse(lists.add(OffLists.When.DEATH, "Fly"));
        lists.add(OffLists.When.PULL_BACK, "Speed");
        OffLists again = new OffLists(Path.of("unused.json"));
        again.read(lists.write());
        assertEquals(List.of("KillAura", "Fly"), again.get(OffLists.When.DEATH));
        assertEquals(List.of(), again.get(OffLists.When.WORLD));
        assertEquals(List.of("Speed"), again.get(OffLists.When.PULL_BACK));
    }

    @Test
    void aPullBackIsAShortSetbackWellAfterAJoin() {
        assertTrue(OffLists.isPullBack(2.5, 400));
        assertFalse(OffLists.isPullBack(2.5, 10), "right after a join or respawn");
        assertFalse(OffLists.isPullBack(250.0, 400), "a /tp or a warp");
        assertFalse(OffLists.isPullBack(0.0, 400), "a resync where you stand");
    }
}
