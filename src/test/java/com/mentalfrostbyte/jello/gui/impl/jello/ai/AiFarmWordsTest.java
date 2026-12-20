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
import static org.junit.jupiter.api.Assertions.assertNull;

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
    void betweenTwoCropsTheSeedsAreTheMostCutOnes() {
        Map<JobSpec.Crop, Integer> cut = new EnumMap<>(Map.of(JobSpec.Crop.SUGAR_CANE, 40, JobSpec.Crop.POTATOES, 20, JobSpec.Crop.BEETROOT, 10));
        AiStatus.Farming between = new AiStatus.Farming(AiStatus.Farming.Stage.HARVESTING, 70, 30, 154, 0, null, 1, -1, null, null, -1, cut,
                null, 0);
        assertEquals(JobSpec.Crop.POTATOES, AiFarmWords.seedCrop(between)); // cane isn't planted back
        AiStatus.Farming wheat = new AiStatus.Farming(AiStatus.Farming.Stage.HARVESTING, 70, 30, 154, 0, JobSpec.Crop.WHEAT, 1, -1, null, null,
                -1, cut, null, 0);
        assertEquals(JobSpec.Crop.WHEAT, AiFarmWords.seedCrop(wheat));
        assertNull(AiFarmWords.seedCrop(farming(0, 12, 1)));
        assertNull(AiFarmWords.seedCrop(null));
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

    private static AiStatus.Farming at(AiStatus.Farming.Stage stage, double wait, BlockPos chest) {
        return new AiStatus.Farming(stage, 5, 4, 40, 1, null, 2, wait, null, chest, -1, Map.of(), null, 0);
    }

    @Test
    void theStageWordHoldsWhileCuttingAndPlantingTakeTurns() {
        AiStatus cut = running(7101, at(AiStatus.Farming.Stage.HARVESTING, -1, null));
        AiStatus plant = running(7101, at(AiStatus.Farming.Stage.REPLANTING, -1, null));
        AiFarmWords.follow(cut, 1_000L);
        AiFarmWords.follow(plant, 1_500L);
        assertEquals(AiStatus.Farming.Stage.HARVESTING, AiFarmWords.stage(plant));
        AiFarmWords.follow(cut, 2_000L);
        AiFarmWords.follow(plant, 2_500L);
        AiFarmWords.follow(plant, 3_600L);
        assertEquals(AiStatus.Farming.Stage.HARVESTING, AiFarmWords.stage(plant));
        AiFarmWords.follow(plant, 3_700L);
        assertEquals(AiStatus.Farming.Stage.REPLANTING, AiFarmWords.stage(plant));
        // storing and waiting show at once
        AiStatus store = running(7101, at(AiStatus.Farming.Stage.STORING, -1, new BlockPos(1, 2, 3)));
        AiFarmWords.follow(store, 3_750L);
        assertEquals(AiStatus.Farming.Stage.STORING, AiFarmWords.stage(store));
        assertEquals(new BlockPos(1, 2, 3), AiFarmWords.storedIn(7101));
        assertEquals(null, AiFarmWords.storedIn(7100));
    }

    @Test
    void theWaitFillsTheBar() {
        AiFarmWords.follow(running(7201, at(AiStatus.Farming.Stage.WAITING, 4800, null)), 1_000L);
        AiStatus later = running(7201, at(AiStatus.Farming.Stage.WAITING, 1200, null));
        AiFarmWords.follow(later, 2_000L);
        assertEquals(0.75F, AiFarmWords.waited(later), 1.0E-4F);
        assertEquals(-1.0F, AiFarmWords.waited(running(7202, at(AiStatus.Farming.Stage.WAITING, 1200, null))));
    }

    @Test
    void whyAFarmEndedShort() {
        AiStatus.Farming f = at(AiStatus.Farming.Stage.HARVESTING, -1, null);
        assertEquals(null, AiFarmWords.shortReason("Harvested 5, replanted 4", f));
        assertEquals("The chest is full", AiFarmWords.shortReason("The chest is full · Harvested 5, replanted 4", f));
        assertEquals("No seeds left for some crops", AiFarmWords.shortReason("Harvested 5, replanted 4 · No seeds left for some crops", f));
        assertEquals("Inventory full and no chest in the farm", AiFarmWords.shortReason("Inventory full and no chest in the farm", f));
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
