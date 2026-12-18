package com.mentalfrostbyte.jello.ai.farm;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Farm setup screen's look at a box: counts per crop, farmland, chests nearest first, the soonest crop. */
class FarmScanTest {
    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    private final Map<BlockPos, BlockState> world = new HashMap<>();

    private BlockState at(BlockPos pos) {
        return this.world.getOrDefault(pos, Blocks.AIR.defaultBlockState());
    }

    private void row(int z, BlockState crop) {
        BlockState wet = Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, 7);
        for (int x = 0; x < 4; x++) {
            this.world.put(new BlockPos(x, 0, z), wet);
            this.world.put(new BlockPos(x, 1, z), crop);
        }
    }

    @Test
    void countsEachCropFarmlandAndChests() {
        this.row(0, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
        this.row(1, ((CropBlock) Blocks.CARROTS).getStateForAge(3));
        this.world.put(new BlockPos(6, 1, 0), Blocks.SUGAR_CANE.defaultBlockState());
        this.world.put(new BlockPos(6, 2, 0), Blocks.SUGAR_CANE.defaultBlockState());
        this.world.put(new BlockPos(6, 3, 0), Blocks.SUGAR_CANE.defaultBlockState());
        this.world.put(new BlockPos(7, 1, 0), Blocks.MELON_STEM.defaultBlockState().setValue(StemBlock.AGE, 2));
        this.world.put(new BlockPos(9, 1, 9), Blocks.CHEST.defaultBlockState());
        this.world.put(new BlockPos(2, 1, 3), Blocks.BARREL.defaultBlockState());

        FarmScan scan = FarmScan.of(this::at, new BlockPos(0, 0, 0), new BlockPos(9, 3, 9), BlockPos.ZERO, null);
        assertEquals(new FarmScan.Counts(4, 0), scan.counts().get(JobSpec.Crop.WHEAT));
        assertEquals(new FarmScan.Counts(0, 4), scan.counts().get(JobSpec.Crop.CARROTS));
        assertEquals(new FarmScan.Counts(1, 0), scan.counts().get(JobSpec.Crop.SUGAR_CANE), "three tall: one to cut");
        assertEquals(new FarmScan.Counts(0, 1), scan.counts().get(JobSpec.Crop.MELON), "a stem still growing");
        assertEquals(List.of(JobSpec.Crop.WHEAT, JobSpec.Crop.CARROTS, JobSpec.Crop.SUGAR_CANE, JobSpec.Crop.MELON),
                List.copyOf(scan.counts().keySet()));
        assertEquals(5, scan.ripe());
        assertEquals(5, scan.growing());
        assertEquals(8, scan.farmland());
        assertEquals(List.of(new BlockPos(2, 1, 3), new BlockPos(9, 1, 9)), scan.chests());
        assertEquals(new BlockPos(2, 1, 3), scan.nearestChest());
        assertTrue(scan.waitTicks() > 0);
        assertEquals(JobSpec.Crop.CARROTS, scan.waitCrop(), "carrots at age 3 grow before a stem at age 2 makes a melon");
    }

    @Test
    void jelloLegitCountsOnlyWhatWasSeenButAllTheFarmland() {
        this.row(0, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
        this.world.put(new BlockPos(5, 1, 5), Blocks.CHEST.defaultBlockState());
        FarmScan scan = FarmScan.of(this::at, new BlockPos(0, 0, 0), new BlockPos(9, 3, 9), BlockPos.ZERO, (x, y, z) -> x < 2);
        assertEquals(new FarmScan.Counts(2, 0), scan.counts().get(JobSpec.Crop.WHEAT));
        assertEquals(4, scan.farmland());
        assertNull(scan.nearestChest());
    }

    @Test
    void anEmptyBoxHasNothingToWaitFor() {
        FarmScan scan = FarmScan.of(this::at, new BlockPos(0, 0, 0), new BlockPos(3, 3, 3), BlockPos.ZERO, null);
        assertTrue(scan.counts().isEmpty());
        assertEquals(-1, scan.waitTicks());
        assertNull(scan.waitCrop());
    }
}
