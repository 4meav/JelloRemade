package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a build may break again on its way out. */
class BuildJobTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    @Test
    void neverGoesThroughGlass() {
        assertTrue(BuildJob.shatters(Blocks.GLASS.defaultBlockState()));
        assertTrue(BuildJob.shatters(Blocks.GLASS_PANE.defaultBlockState()));
        assertFalse(BuildJob.shatters(Blocks.OAK_PLANKS.defaultBlockState()));
        assertFalse(BuildJob.shatters(Blocks.COBBLESTONE.defaultBlockState()));
    }
}
