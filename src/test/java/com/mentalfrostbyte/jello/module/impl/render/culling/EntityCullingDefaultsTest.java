package com.mentalfrostbyte.jello.module.impl.render.culling;

import com.mentalfrostbyte.jello.module.impl.render.EntityCulling;
import com.mentalfrostbyte.jello.network.ServerRules;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** EntityCulling is on by default and allowed on every server (user, 2026-12-18). */
class EntityCullingDefaultsTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void aResetLeavesItOn() {
        EntityCulling culling = new EntityCulling();
        culling.resetModuleState(false);
        try {
            assertTrue(culling.enabled, "a profile with no EntityCulling entry loads it on");
            assertEquals(culling, EntityCulling.active);
        } finally {
            culling.onDisable();
        }
    }

    @Test
    void itIsInThePerformanceGroupAndAllowedOnEveryCheckedServer() {
        ServerRules.Book book = ServerRules.book();
        String group = book.groupOf.get("EntityCulling");
        assertEquals("G24", group);
        LocalDate today = LocalDate.of(2026, 12, 18);
        for (ServerRules.Server server : book.servers) {
            ServerRules.Verdict verdict = book.verdict(server, "EntityCulling", today);
            assertFalse(verdict.locks(), server.id());
            if (!server.unchecked()) {
                assertEquals(ServerRules.Kind.ALLOWED, verdict.kind(), server.id());
            }
        }
        // singleplayer and servers with no rules on file: nothing to say
        assertNull(book.verdict(null, "EntityCulling", today));
    }
}
