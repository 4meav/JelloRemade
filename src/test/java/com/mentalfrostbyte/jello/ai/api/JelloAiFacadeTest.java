package com.mentalfrostbyte.jello.ai.api;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JelloAiFacadeTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    @Test
    void idleUntilInstalled() {
        JelloAi.install(null);
        JelloAi ai = JelloAi.get();
        assertSame(JelloAi.IDLE, ai);
        assertSame(AiStatus.IDLE, ai.status());
        assertSame(RouteView.NONE, ai.route());
        assertFalse(ai.available());
        assertNotNull(ai.unavailableReason());
        StartResult result = ai.start(JobSpec.GoTo.near(BlockPos.ZERO, Level.OVERWORLD, "Spawn"));
        assertEquals(StartResult.Outcome.REFUSED, result.outcome());
        assertFalse(result.accepted());
        assertTrue(ai.queue().isEmpty());
        assertTrue(ai.history().isEmpty());
        assertEquals(2, ai.engines().size());
        assertEquals(1, ai.known(List.of("minecraft:diamond_ore")).size());
    }

    @Test
    void installSwapsTheEngine() {
        JelloAi fake = new IdleJelloAi();
        JelloAi.install(fake);
        try {
            assertSame(fake, JelloAi.get());
        } finally {
            JelloAi.install(null);
        }
        assertSame(JelloAi.IDLE, JelloAi.get());
    }

    @Test
    void settingsClampAndSave() {
        AiSettings settings = new AiSettings();
        int[] saves = {0};
        settings.setOnChange(() -> saves[0]++);
        settings.setMaxDrop(9);
        assertEquals(5, settings.maxDrop());
        settings.setParkour(true);
        assertTrue(settings.effectiveParkour(false));
        assertFalse(settings.effectiveParkour(true));
        settings.setTurning(AiSettings.Turning.QUICK);
        assertEquals(AiSettings.Turning.HUMAN, settings.effectiveTurning(true));
        settings.setServerAnswer("smp.example.net", true);
        assertEquals(Boolean.TRUE, settings.serverAnswers().get("smp.example.net"));
        assertEquals(4, saves[0]);
    }

    @Test
    void areaSize() {
        JobSpec.Area area = new JobSpec.Area(new BlockPos(100, 60, -200), new BlockPos(112, 49, -188),
                JobSpec.AreaOrder.LAYERS, JobSpec.Keep.ORES, true, true, MineRules.DEFAULTS, "Box");
        assertEquals(13, area.sizeX());
        assertEquals(12, area.sizeY());
        assertEquals(13, area.sizeZ());
        assertEquals(2028, area.volume());
    }
}
