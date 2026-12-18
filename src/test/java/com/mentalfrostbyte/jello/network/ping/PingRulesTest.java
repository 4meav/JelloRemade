package com.mentalfrostbyte.jello.network.ping;

import com.mentalfrostbyte.jello.network.ping.PingRules.Aimed;
import com.mentalfrostbyte.jello.network.ping.PingRules.Gate;
import com.mentalfrostbyte.jello.network.ping.PingRules.Route;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PingRulesTest {
    @Test
    void smartKindFollowsTheTable() {
        assertEquals(PingKind.DANGER, PingRules.smart(Aimed.HOSTILE));
        assertEquals(PingKind.DANGER, PingRules.smart(Aimed.OTHER_PLAYER));
        assertEquals(PingKind.LOOT, PingRules.smart(Aimed.ITEM));
        assertEquals(PingKind.LOOT, PingRules.smart(Aimed.LOOT_BLOCK));
        assertEquals(PingKind.LOOK, PingRules.smart(Aimed.PARTY_PLAYER));
        assertEquals(PingKind.LOOK, PingRules.smart(Aimed.PASSIVE));
        assertEquals(PingKind.GO, PingRules.smart(Aimed.BLOCK));
        assertEquals(PingKind.GO, PingRules.smart(Aimed.OTHER_ENTITY));
        assertNull(PingRules.smart(Aimed.NOTHING));
    }

    @Test
    void lootBlocksAreChestsBarrelsShulkersOresAndSpawners() {
        for (String key : new String[]{"minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel",
                "minecraft:red_shulker_box", "minecraft:shulker_box", "minecraft:diamond_ore", "minecraft:deepslate_iron_ore",
                "minecraft:nether_gold_ore", "minecraft:ancient_debris", "minecraft:spawner", "minecraft:trial_spawner",
                "minecraft:copper_chest"}) {
            assertTrue(PingRules.lootBlock(key), key);
        }
        for (String key : new String[]{"minecraft:stone", "minecraft:ender_chest_frame", "minecraft:oak_log",
                "minecraft:grass_block", "minecraft:chest_minecart"}) {
            assertFalse(PingRules.lootBlock(key), key);
        }
    }

    private static Gate gate(boolean jello, boolean legit, boolean online, int party, boolean hidden, boolean allowed,
                             boolean rulesBan, boolean waypointsBan) {
        return new Gate(jello, true, legit, online, party, hidden, allowed, rulesBan, waypointsBan);
    }

    @Test
    void routesFollowTheGatesInJello() {
        assertEquals(Route.PARTY, PingRules.route(gate(true, false, true, 3, false, true, false, false)));
        assertEquals(Route.SOLO, PingRules.route(gate(true, false, true, 1, false, true, false, false)));
        assertEquals(Route.SOLO, PingRules.route(gate(true, false, true, 0, false, true, false, false)));
        assertEquals(Route.OFFLINE, PingRules.route(gate(true, false, false, 3, false, true, false, false)));
        assertEquals(Route.HIDDEN, PingRules.route(gate(true, false, true, 3, true, true, false, false)));
        // the server's rules ban positions and the player did not turn them on
        assertEquals(Route.SERVER_RULES, PingRules.route(gate(true, false, true, 3, false, false, true, false)));
        // Jello ignores the waypoints group: only Legit locks it
        assertEquals(Route.PARTY, PingRules.route(gate(true, false, true, 3, false, true, false, true)));
    }

    @Test
    void routesFollowTheGatesInLegit() {
        assertEquals(Route.PARTY, PingRules.route(gate(true, true, true, 2, false, true, false, false)));
        assertEquals(Route.NOT_ALLOWED, PingRules.route(gate(true, true, true, 2, false, false, false, false)));
        assertEquals(Route.SERVER_RULES, PingRules.route(gate(true, true, true, 2, false, false, true, false)));
        assertEquals(Route.BANNED, PingRules.route(gate(true, true, true, 2, false, true, false, true)));
        assertEquals(Route.BANNED, PingRules.route(gate(true, true, false, 0, false, false, false, true)));
    }

    @Test
    void otherModesAndOrbitOffGetNothing() {
        assertEquals(Route.OFF, PingRules.route(gate(false, false, true, 3, false, true, false, false)));
        assertEquals(Route.OFF, PingRules.route(new Gate(true, false, false, true, 3, false, true, false, false)));
        assertFalse(Route.OFF.any());
        assertFalse(Route.BANNED.any());
        assertTrue(Route.SOLO.any());
        assertTrue(Route.PARTY.shared());
        assertFalse(Route.HIDDEN.shared());
    }

    @Test
    void statusSaysWhoSeesIt() {
        assertEquals("Pinged for your party · 4 see it", PingRules.sentStatus(Route.PARTY, 4));
        assertEquals("Pinged for your party", PingRules.sentStatus(Route.PARTY, 0));
        assertTrue(PingRules.sentStatus(Route.SOLO, 0).startsWith("Only you see it"));
        assertTrue(PingRules.sentStatus(Route.SERVER_RULES, 0).contains("off on this server"));
        assertEquals("", PingRules.sentStatus(Route.OFF, 0));
    }
}
