package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The farm's choices from the user's picks (CR-B5-AI-FARM): the round's store, seeds from anywhere, Skip them by itself. */
class FarmJobTest {
    private static final BlockPos CHEST = new BlockPos(6, 150, 9);

    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    private static JobSpec.Farm farm(boolean keep, boolean store, BlockPos chest) {
        return new JobSpec.Farm(BlockPos.ZERO, new BlockPos(18, 4, 18), List.of(), store, chest, false, keep, "farm");
    }

    @Test
    void keepFarmingWithAChosenChestStoresOnceARound() {
        assertTrue(FarmJob.storesAtRoundEnd(farm(true, true, CHEST), false, true));
        assertFalse(FarmJob.storesAtRoundEnd(farm(true, true, CHEST), true, true), "once a round");
        assertFalse(FarmJob.storesAtRoundEnd(farm(true, true, CHEST), false, false), "nothing to put in");
        assertFalse(FarmJob.storesAtRoundEnd(farm(true, true, null), false, true), "no chosen chest: only a full bag stores");
        assertFalse(FarmJob.storesAtRoundEnd(farm(false, true, CHEST), false, true), "once round: no round's end store");
        assertFalse(FarmJob.storesAtRoundEnd(farm(true, false, CHEST), false, true), "nochest");
    }

    @Test
    void seedsComeFromTheHotbarFirstThenTheMainInventory() {
        Item[] bag = new Item[36];
        Arrays.fill(bag, Items.AIR);
        for (int i = 0; i < 9; i++) {
            bag[i] = Items.DIRT;
        }
        bag[20] = Items.WHEAT_SEEDS;
        assertEquals(20, FarmJob.seedSlot(i -> bag[i], Items.WHEAT_SEEDS), "Jello Legit swaps these in now");
        bag[4] = Items.WHEAT_SEEDS;
        assertEquals(4, FarmJob.seedSlot(i -> bag[i], Items.WHEAT_SEEDS));
        assertEquals(-1, FarmJob.seedSlot(i -> bag[i], Items.CARROT));
    }

    @Test
    void jelloLegitSwapsOnlyStandingStill() {
        assertTrue(FarmJob.standingStill(Vec3.ZERO, true));
        assertTrue(FarmJob.standingStill(new Vec3(0.004, -0.08, 0.004), true), "gravity on the ground, a drift");
        assertFalse(FarmJob.standingStill(new Vec3(0.1, 0, 0), true), "still walking");
        assertFalse(FarmJob.standingStill(Vec3.ZERO, false), "in the air");
    }

    @Test
    void keepFarmingSkipsByItselfAfterThirtySeconds() {
        assertEquals(AiChoice.SKIP_THEM, FarmJob.autoAnswer(farm(true, true, null)));
        assertNull(FarmJob.autoAnswer(farm(false, true, null)), "once round: it waits for the player");
        assertFalse(JelloAiEngine.autoAnswerDue(1000, 1000 + 30 * 20 - 1));
        assertTrue(JelloAiEngine.autoAnswerDue(1000, 1000 + 30 * 20));
    }
}
