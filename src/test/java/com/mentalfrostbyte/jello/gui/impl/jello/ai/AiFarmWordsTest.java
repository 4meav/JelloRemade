package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What the farm's screens say (boards f01 to f08). */
class AiFarmWordsTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    private static AiStatus running(long job, AiStatus.Farming farming) {
        JobSpec.Farm farm = JobSpec.Farm.around(BlockPos.ZERO, 20, List.of(), true, null, false, true, "all crops");
        return new AiStatus(AiStatus.Phase.RUNNING, job, farm, "Jello AI", AiStatus.StepKind.NONE, 0, 0, -1, -1, 0, 0, 0L, null,
                null, null, null, null, null, false, List.of(), farming);
    }

    private static AiStatus.Farming farming(int harvested, int ripe, int round) {
        return new AiStatus.Farming(AiStatus.Farming.Stage.HARVESTING, harvested, 0, ripe, 0, null, round, -1, null, null, -1, Map.of(),
                null, 0);
    }

    @Test
    void cropsByName() {
        assertEquals("all crops", AiFarmWords.crops(List.of()));
        assertEquals("all crops", AiFarmWords.crops(List.of(JobSpec.Crop.values())));
        assertEquals("wheat", AiFarmWords.crops(List.of(JobSpec.Crop.WHEAT)));
        assertEquals("wheat and carrots", AiFarmWords.crops(List.of(JobSpec.Crop.WHEAT, JobSpec.Crop.CARROTS)));
        assertEquals("wheat, carrots and potatoes",
                AiFarmWords.crops(List.of(JobSpec.Crop.WHEAT, JobSpec.Crop.CARROTS, JobSpec.Crop.POTATOES)));
        assertEquals("wheat, carrots and 2 more",
                AiFarmWords.crops(List.of(JobSpec.Crop.WHEAT, JobSpec.Crop.CARROTS, JobSpec.Crop.POTATOES, JobSpec.Crop.MELON)));
    }

    @Test
    void whereItFarms() {
        assertEquals("Around you · 20 blocks",
                AiFarmWords.where(JobSpec.Farm.around(BlockPos.ZERO, 20, List.of(), true, null, false, false, "")));
        assertEquals(3, AiFarmWords.radius(JobSpec.Farm.around(BlockPos.ZERO, 3, List.of(), true, null, false, false, "")));
        JobSpec.Farm box = new JobSpec.Farm(new BlockPos(5, 87, 10), new BlockPos(32, 91, 26), List.of(), true, null, false, false, "");
        assertEquals(-1, AiFarmWords.radius(box));
        assertEquals("28 × 17", AiFarmWords.where(box));
    }

    @Test
    void theBiggestKindsFirstThenTheRest() {
        Map<JobSpec.Crop, Integer> cut = new EnumMap<>(JobSpec.Crop.class);
        cut.put(JobSpec.Crop.POTATOES, 28);
        cut.put(JobSpec.Crop.WHEAT, 28);
        cut.put(JobSpec.Crop.CARROTS, 52);
        cut.put(JobSpec.Crop.BEETROOT, 20);
        cut.put(JobSpec.Crop.MELON, 0);
        cut.put(JobSpec.Crop.SUGAR_CANE, 42);
        assertEquals("52 carrots · 42 sugar cane · 28 wheat · 48 more", AiFarmWords.byCrop(cut, 3));
        assertEquals("52 carrots, 42 sugar cane, 28 wheat and 48 more", AiFarmWords.byCropList(cut, 3));
        assertEquals("5 wheat", AiFarmWords.byCropList(Map.of(JobSpec.Crop.WHEAT, 5), 3));
        assertEquals("", AiFarmWords.byCrop(Map.of(), 3));
    }

    @Test
    void aRoundCountsFromItsStart() {
        assertEquals(62, AiFarmWords.inRound(running(7001, farming(62, 170, 1))));
        assertEquals(170, AiFarmWords.inRound(running(7001, farming(170, 170, 1))));
        assertEquals(0, AiFarmWords.inRound(running(7001, farming(170, 40, 2))));
        assertEquals(12, AiFarmWords.inRound(running(7001, farming(182, 40, 2))));
        // first seen in its third round: no more than the round found can be from it
        assertEquals(40, AiFarmWords.inRound(running(7002, farming(500, 40, 3))));
    }
}
