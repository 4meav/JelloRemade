package com.mentalfrostbyte.jello.script;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.testutil.TestServer;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A script module on a server whose rules ban automation: locked while the player is there, in Jello and Jello Legit. */
class ScriptLockTest {
    private static final String EATS = """
            module "Snack" in Player
            on health.changed {
              inventory.eat("golden_apple")
            }
            """;
    private static final String SHOWS = """
            module "Snack" in Player
            on health.changed {
              toast("Ouch")
            }
            """;

    private static ScriptChecker.Program program(String source) {
        return ScriptChecker.check(source, new ArrayList<>());
    }

    private static boolean saved(ScriptModule module) {
        return module.buildUpModuleData(new JsonObject()).get("enabled").getAsBoolean();
    }

    @ParameterizedTest
    @EnumSource(value = ClientMode.class, names = {"JELLO", "LEGIT"})
    void whatActsLocksAndComesBackOnAsItWas(ClientMode mode) throws Exception {
        ScriptModule on = ScriptSlots.create(0, program(EATS));
        ScriptModule off = ScriptSlots.create(1, program(EATS));
        ScriptModule shows = ScriptSlots.create(2, program(SHOWS));
        try (TestServer server = new TestServer(mode, on, off, shows)) {
            on.setState(true);
            shows.setState(true);
            server.join("mc.hypixel.net");
            on.update(null);
            assertFalse(on.isEnabled());
            assertEquals(List.of(on, off), ServerLocks.lockedHere());
            assertEquals("Hypixel's rules ban automation. Modules you build can't act for you here.", ServerLocks.verdict(on).why());
            assertEquals("Hypixel", ServerLocks.joined().name());
            assertTrue(shows.isEnabled());
            assertNull(ServerLocks.verdict(shows));

            // The config keeps each as the player left it, not as the server has it.
            assertTrue(saved(on));
            assertFalse(saved(off));
            assertTrue(saved(shows));

            // Switching one on there does nothing, now or later: only what was on comes back on.
            off.setEnabled(true);
            off.setState(true);
            assertFalse(off.isEnabled());
            assertFalse(saved(off));
            server.leave();
            assertTrue(on.isEnabled());
            assertFalse(off.isEnabled());
            assertTrue(shows.isEnabled());
            assertFalse(ServerLocks.locked(on));

            // A server with no rules on file locks nothing.
            server.join("play.example.net");
            assertFalse(ServerLocks.locked(on));
            assertTrue(on.isEnabled());
        }
    }

    @ParameterizedTest
    @EnumSource(value = ClientMode.class, names = {"JELLO", "LEGIT"})
    void aLiveReloadChecksAgain(ClientMode mode) throws Exception {
        ScriptModule on = ScriptSlots.create(0, program(SHOWS));
        ScriptModule off = ScriptSlots.create(1, program(SHOWS));
        try (TestServer server = new TestServer(mode, on, off)) {
            on.setState(true);
            server.join("mc.hypixel.net");
            on.reload(program(EATS));
            off.reload(program(EATS));
            assertFalse(on.isEnabled());
            assertTrue(ServerLocks.locked(on));
            assertTrue(saved(on));

            on.reload(program(SHOWS));
            off.reload(program(SHOWS));
            assertTrue(on.isEnabled());
            assertFalse(ServerLocks.locked(on));
            assertFalse(off.isEnabled());

            // Switched off by the player after that: leaving doesn't bring it back.
            on.setState(false);
            server.leave();
            assertFalse(on.isEnabled());
            assertFalse(saved(on));
        }
    }

    /** A profile loaded there (or a reload that needs a new module, which loads one) keeps it as on. */
    @ParameterizedTest
    @EnumSource(value = ClientMode.class, names = {"JELLO", "LEGIT"})
    void aProfileLoadedThereKeepsItAsOn(ClientMode mode) throws Exception {
        ScriptModule module = ScriptSlots.create(0, program(EATS));
        JsonObject config = new JsonObject();
        config.addProperty("enabled", true);
        try (TestServer server = new TestServer(mode, module)) {
            server.join("mc.hypixel.net");
            module.initialize(config);
            assertFalse(module.isEnabled());
            assertTrue(saved(module));
            server.leave();
            assertTrue(module.isEnabled());
        }
    }

    @Test
    void switchedOffThereItStaysOff() throws Exception {
        ScriptModule module = ScriptSlots.create(0, program(EATS));
        try (TestServer server = new TestServer(ClientMode.JELLO, module)) {
            module.setState(true);
            server.join("mc.hypixel.net");
            module.update(null);
            module.setEnabled(false);
            assertFalse(saved(module));
            server.leave();
            assertFalse(module.isEnabled());
        }
    }
}
