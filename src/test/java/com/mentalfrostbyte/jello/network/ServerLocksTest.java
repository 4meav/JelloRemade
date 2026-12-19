package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.testutil.TestServer;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Jello's own modules on a server whose rules ban some: locked in Jello Legit, left alone in Jello. */
class ServerLocksTest {
    /** By its class's name, as the rules list modules: banned on Hypixel. */
    static class MiniMap extends Module {
        MiniMap() {
            super(ModuleCategory.RENDER, "Test Map", "Banned there");
        }
    }

    /** Allowed on Hypixel. */
    static class Fullbright extends Module {
        Fullbright() {
            super(ModuleCategory.RENDER, "Test Light", "Allowed there");
        }
    }

    private static boolean saved(Module module) {
        return module.buildUpModuleData(new JsonObject()).get("enabled").getAsBoolean();
    }

    @Test
    void legitLocksWhatTheRulesBanUntilThePlayerLeaves() throws Exception {
        Module on = new MiniMap();
        Module off = new MiniMap();
        Module allowed = new Fullbright();
        try (TestServer server = new TestServer(ClientMode.LEGIT, on, off, allowed)) {
            on.setState(true);
            allowed.setState(true);
            server.join("mc.hypixel.net");
            assertTrue(ServerLocks.active());
            assertEquals("hypixel", ServerLocks.here().id());
            assertEquals(List.of(on, off), ServerLocks.lockedHere());
            assertTrue(ServerLocks.verdict(on).locks());
            assertFalse(on.isEnabled());
            assertTrue(allowed.isEnabled());
            assertTrue(saved(on));
            assertFalse(saved(off));

            // Switched on there: held, and on after leaving. Switched off there: off after leaving.
            off.setState(true);
            assertFalse(off.isEnabled());
            assertTrue(ServerLocks.wanted(off));
            on.setState(false);
            assertFalse(ServerLocks.wanted(on));
            server.leave();
            assertFalse(on.isEnabled());
            assertTrue(off.isEnabled());
            assertTrue(allowed.isEnabled());
            assertNull(ServerLocks.here());
            assertNull(ServerLocks.verdict(on));
        }
    }

    @Test
    void jelloLocksNothing() throws Exception {
        Module on = new MiniMap();
        Module off = new MiniMap();
        try (TestServer server = new TestServer(ClientMode.JELLO, on, off)) {
            on.setState(true);
            server.join("mc.hypixel.net");
            assertFalse(ServerLocks.active());
            assertNull(ServerLocks.here());
            assertEquals(List.of(), ServerLocks.lockedHere());
            assertNull(ServerLocks.verdict(on));
            assertTrue(on.isEnabled());
            off.setState(true);
            on.setState(false);
            assertTrue(off.isEnabled());
            assertFalse(ServerLocks.wanted(off));
            server.leave();
            assertFalse(on.isEnabled());
            assertTrue(off.isEnabled());
        }
    }

    /** A profile loaded there keeps a locked module as on, and off while there. */
    @Test
    void aProfileLoadedInLegitKeepsALockedModuleAsOn() throws Exception {
        Module module = new MiniMap();
        JsonObject config = new JsonObject();
        config.addProperty("enabled", true);
        try (TestServer server = new TestServer(ClientMode.LEGIT, module)) {
            server.join("mc.hypixel.net");
            module.initialize(config);
            assertFalse(module.isEnabled());
            assertTrue(saved(module));
            assertNotNull(ServerLocks.here());
            server.leave();
            assertTrue(module.isEnabled());
        }
    }
}
