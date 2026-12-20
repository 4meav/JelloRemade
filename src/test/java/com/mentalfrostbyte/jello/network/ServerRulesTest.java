package com.mentalfrostbyte.jello.network;

import com.mentalfrostbyte.jello.managers.ModuleRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.network.ServerRules.Kind;
import com.mentalfrostbyte.jello.network.ServerRules.Verdict;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerRulesTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 16);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static ServerRules.Book book() {
        ServerRules.Book book = ServerRules.book();
        assertTrue(book.revision > 0, "server-rules.json did not load");
        return book;
    }

    private static Verdict on(String host, String module) {
        ServerRules.Book book = book();
        ServerRules.Server server = book.server(host);
        assertNotNull(server, host);
        return book.verdict(server, module, DAY);
    }

    /** A new Legit module must join a rule group, or it would slip through as allowed everywhere. */
    @Test
    void everyLegitModuleIsInAGroup() {
        List<String> missing = new ArrayList<>();
        for (Module module : ModuleRegistry.create(ClientMode.LEGIT)) {
            String name = module.getClass().getSimpleName();
            if (!book().groupOf.containsKey(name) && !book().allowOnly.contains(name)) {
                missing.add(name);
            }
        }
        assertTrue(missing.isEmpty(), "Add these to a group in server-rules.json: " + missing);
    }

    /** Jello AI's three rule groups (beta 5): names, not modules; banned where a server bans any automation. */
    @Test
    void jelloAiGroups() {
        assertEquals("G21", book().groupOf.get("JelloAiWalk"));
        assertEquals("G22", book().groupOf.get("JelloAiMine"));
        assertEquals("G21", book().groupOf.get("AutoWalk"));
        assertEquals("G22", book().groupOf.get("Tunneler"));
        assertEquals("G25", book().groupOf.get("JelloAiFarm"));
        assertEquals("G25", book().groupOf.get("AutoFarm"));
        // hitting mobs on the way is combat automation (CR-B5-AI-MOBS)
        assertEquals("G19", book().groupOf.get("JelloAiFight"));
        assertTrue(on("mc.hypixel.net", "JelloAiFight").locks());
        for (String host : List.of("mc.hypixel.net", "play.mccisland.net", "mc-complex.com")) {
            assertTrue(on(host, "JelloAiWalk").locks(), host);
            assertTrue(on(host, "JelloAiMine").locks(), host);
            assertTrue(on(host, "JelloAiFarm").locks(), host);
            assertTrue(on(host, "AutoFarm").locks(), host);
        }
        // a server whose rules don't say: unclear, so Jello AI asks once
        assertEquals(Kind.UNCLEAR, on("play.wynncraft.com", "JelloAiMine").kind());
        assertEquals(Kind.UNCLEAR, on("play.wynncraft.com", "JelloAiFarm").kind());
        // singleplayer and servers not on file: nothing to say
        assertNull(book().verdict(null, "JelloAiWalk", DAY));
    }

    @Test
    void hostsMatchSubdomainsOnly() {
        assertNotNull(book().server("mc.hypixel.net"));
        assertNotNull(book().server("hypixel.net"));
        assertNull(book().server("nothypixel.net"));
        assertNull(book().server("hypixel.net.example.com"));
    }

    @Test
    void namedVerdicts() {
        assertTrue(on("mc.hypixel.net", "ToggleSprint").locks());
        assertTrue(on("mc.hypixel.net", "MiniMap").locks());
        assertEquals(Kind.ALLOWED, on("mc.hypixel.net", "Fullbright").kind());
        assertEquals(Kind.ALLOWED, on("mc.hypixel.net", "Hitbox").kind());
        // allowlist servers, loosened for visuals: what their list does not name only warns if it just changes
        // what you see, and stays off if it acts for you or shows what the game hides
        for (String host : List.of("mc.hypixel.net", "play.mccisland.net", "mc-complex.com")) {
            assertTrue(on(host, "Zoom").warns(), host);
            assertFalse(on(host, "Zoom").locks(), host);
            assertTrue(on(host, "BlockSelection").warns(), host);
            assertTrue(on(host, "AutoGG").locks(), host);
            assertTrue(on(host, "ToggleSprint").locks(), host);
            assertTrue(on(host, "HorseStats").locks(), host);
            // loot that is pointed out counts as a highlight, like ores
            assertTrue(on(host, "LootBeams").locks(), host);
        }
        assertTrue(on("mc.hypixel.net", "CPSCounter").warns());
        assertTrue(on("mc.hypixel.net", "PvpInfo").locks(), "reach is information the game does not show");
        // a ban the server's rules name stays a ban
        assertTrue(on("mc.hypixel.net", "FreeLook").locks());
        assertTrue(on("play.mccisland.net", "MobSize").locks());
        // others say unclear: on, with a mark
        assertTrue(on("play.wynncraft.com", "Zoom").warns());
        assertFalse(on("play.wynncraft.com", "Zoom").locks());
        assertEquals(Kind.ALLOWED, on("mc.hypixel.net", "CompactHearts").kind());
        assertTrue(on("play.cubecraft.net", "HitMarkers").warns());
    }

    @Test
    void surroundOnlyWhereTheRulesAllowIt() {
        ServerRules.Book book = book();
        assertEquals(Kind.ALLOWED, on("2b2t.org", "Surround").kind());
        assertTrue(on("mc.hypixel.net", "Surround").locks());
        assertTrue(on("play.wynncraft.com", "Surround").locks());
        assertTrue(book.verdict(null, "Surround", DAY).locks(), "a server with no rules on file");
        assertTrue(on("blocksmc.com", "Surround").locks(), "rules not checked");
    }

    /** Jello Legit's ViaFabricPlus warning reads versionMods: PvP Legacy bans multi-version mods by name. */
    @Test
    void versionModBans() {
        ServerRules.Server pvpLegacy = book().server("pvplegacy.net");
        assertNotNull(pvpLegacy);
        assertNotNull(pvpLegacy.versionMods());
        assertEquals(Kind.BANNED, pvpLegacy.versionMods().kind());
        assertTrue(pvpLegacy.bansVersionMods());
        assertFalse(book().server("mc.hypixel.net").bansVersionMods(), "its rules say nothing on them");
        assertFalse(book().server("blocksmc.com").bansVersionMods(), "rules not checked");

        assertTrue(ViaJoinWarning.warns(true, true, pvpLegacy));
        assertFalse(ViaJoinWarning.warns(false, true, pvpLegacy), "Jello mode is not warned");
        assertFalse(ViaJoinWarning.warns(true, false, pvpLegacy), "ViaFabricPlus is not loaded");
        assertFalse(ViaJoinWarning.warns(true, true, book().server("mc.hypixel.net")));
        assertFalse(ViaJoinWarning.warns(true, true, null), "no server on file");
    }

    @Test
    void uncheckedServersLockNothing() {
        Verdict v = on("blocksmc.com", "MiniMap");
        assertEquals(Kind.UNCHECKED, v.kind());
        assertFalse(v.locks());
        assertFalse(v.warns());
        assertNull(book().verdict(null, "MiniMap", DAY), "no server on file: nothing to say");
    }

    @Test
    void oldRulesWarnInsteadOfLocking() {
        ServerRules.Book book = book();
        ServerRules.Server hypixel = book.server("hypixel.net");
        Verdict later = book.verdict(hypixel, "MiniMap", hypixel.checked().plusDays(book.staleDays + 1));
        assertTrue(later.stale());
        assertFalse(later.locks());
        assertTrue(later.warns());
        assertTrue(book.verdict(hypixel, "MiniMap", hypixel.checked().plusDays(book.staleDays)).locks());
    }

    @Test
    void partyPositions() {
        ServerRules.Book book = book();
        assertTrue(book.partyBanned("mc.hypixel.net"));
        assertTrue(book.partyBanned("play.cubecraft.net"));
        assertFalse(book.partyBanned("2b2t.org"), "anarchy allows everything");
        assertFalse(book.partyBanned("play.wynncraft.com"), "radar for friends, party and guild: left to the player");
        assertFalse(book.partyBanned("blocksmc.com"), "rules not checked");
        assertFalse(book.partyBanned("play.example.net"));
    }

    // ------------------------------------------------------------------------------------------------ the page

    private static final List<ServerRulesView.Mod> PAGE_MODS = List.of(
            new ServerRulesView.Mod("CPSCounter", "CPS", false),
            new ServerRulesView.Mod("ToggleSprint", "ToggleSprint", true),
            new ServerRulesView.Mod("Fullbright", "Fullbright", true),
            new ServerRulesView.Mod("ArmorStatus", "Armor Status", false),
            new ServerRulesView.Mod("AutoGG", "AutoGG", false),
            new ServerRulesView.Mod("Surround", "Surround", false));

    private static List<String> names(List<ServerRulesView.Row> rows) {
        return rows.stream().map(r -> r.mod().cls()).toList();
    }

    @Test
    void pageSortsAServersModules() {
        ServerRules.Book book = book();
        ServerRulesView.Sections all = ServerRulesView.sections(book, book.server("hypixel.net"), PAGE_MODS, DAY, false);
        assertEquals(List.of("ToggleSprint", "AutoGG", "Surround"), names(all.off()), "the player's own first, then by name");
        assertEquals(List.of("CPSCounter"), names(all.unclear()));
        assertEquals(List.of("Fullbright", "ArmorStatus"), names(all.allowed()));
        assertEquals(6, all.total());

        // "Mods I use": only what the player has on
        ServerRulesView.Sections mine = ServerRulesView.sections(book, book.server("hypixel.net"), PAGE_MODS, DAY, true);
        assertEquals(List.of("ToggleSprint"), names(mine.off()));
        assertTrue(mine.unclear().isEmpty());
        assertEquals(List.of("Fullbright"), names(mine.allowed()));
    }

    @Test
    void pageShowsNothingButAllowOnlyModulesForUnreadRules() {
        ServerRules.Book book = book();
        ServerRulesView.Sections s = ServerRulesView.sections(book, book.server("blocksmc.com"), PAGE_MODS, DAY, false);
        assertEquals(List.of("Surround"), names(s.off()));
        assertTrue(s.unclear().isEmpty());
        assertTrue(s.allowed().isEmpty());
    }

    @Test
    void pageSearchFindsNamesAndHosts() {
        ServerRules.Server hypixel = book().server("hypixel.net");
        assertTrue(ServerRulesView.matches(hypixel, ""));
        assertTrue(ServerRulesView.matches(hypixel, "  HYP "));
        assertTrue(ServerRulesView.matches(hypixel, "hypixel.io"));
        assertFalse(ServerRulesView.matches(hypixel, "wynn"));
        assertTrue(ServerRulesView.matches(book().server("mc-complex.com"), "complex"));
    }

    @Test
    void pageNamesModulesThisModeDoesNotLoad() {
        assertEquals("Toggle Sprint", ServerRulesView.readable("ToggleSprint"));
        assertEquals("CPS Counter", ServerRulesView.readable("CPSCounter"));
        assertEquals("F3 Customizer", ServerRulesView.readable("F3Customizer"));
        assertEquals("Fullbright", ServerRulesView.readable("Fullbright"));
    }
}
