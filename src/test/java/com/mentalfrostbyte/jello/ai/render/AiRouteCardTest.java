package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The Jello 6 card's words while a job plans, or waits on something before it can (a stopped flight landing). */
class AiRouteCardTest {
    private static final long NOW = 1_800_000_000_000L;
    private static JobSpec.GoTo VILLAGE;

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
        VILLAGE = JobSpec.GoTo.near(new BlockPos(412, 64, -180), Level.OVERWORLD, "Village");
    }

    private static AiStatus planning(String message) {
        return new AiStatus(AiStatus.Phase.PLANNING, 7, VILLAGE, "Jello AI 1.0", AiStatus.StepKind.SEGMENT, 0, 0, -1, -1, 0, 0,
                NOW - 1_200L, message, null, null, null, null, null, false, List.of());
    }

    @Test
    void planningSaysFindingTheWayAndHowLong() {
        AiStatus s = planning(null);
        assertEquals("Finding the way", AiRouteCard.planningWords(s));
        assertEquals("1.2 s", AiRouteCard.planningTime(s, NOW));
    }

    @Test
    void aMobInTheWayLeavesTheBigWords() {
        assertEquals("Finding the way", AiRouteCard.planningWords(planning("Going around a mob")));
    }

    @Test
    void aStopDoesNotSayItsTitleTwice() {
        assertEquals("keeping away: Husk", AiRouteCard.past("Low health", "Low health, keeping away: Husk"));
        assertEquals("Lava in the next block", AiRouteCard.past("Lava ahead", "Lava in the next block"));
        assertEquals("Low health", AiRouteCard.past("Low health", "Low health"));
    }

    @Test
    void waitingForALandingSaysSoWithNoTimer() {
        AiStatus s = planning("Waiting for the landing");
        assertEquals("Waiting for the landing", AiRouteCard.planningWords(s));
        assertEquals("", AiRouteCard.planningTime(s, NOW));
    }
}
