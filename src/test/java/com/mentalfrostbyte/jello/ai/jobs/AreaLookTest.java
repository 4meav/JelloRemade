package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.exec.Probe;
import com.mentalfrostbyte.jello.ai.world.Nav;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What is really in the box to clear. */
class AreaLookTest {
    private static final int STONE = Nav.entry(Nav.SHAPE_FULL, 0, 1.5f, Nav.TOOL_PICKAXE, true, 0);
    private static final int CHEST = Nav.entry(Nav.SHAPE_FULL, Nav.F_NEVER_BREAK, 2.5f, Nav.TOOL_AXE, false, 0);
    private static final int LAVA = Nav.entry(Nav.SHAPE_OPEN, Nav.F_LAVA | Nav.F_SOURCE | Nav.F_REPLACEABLE, -1, 0, false, 0);

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    private static AreaLook look(BlockPos a, BlockPos b, Probe world) {
        return AreaLook.of(new JobSpec.Area(a, b, JobSpec.AreaOrder.LAYERS, JobSpec.Keep.ORES, false, true, MineRules.DEFAULTS, ""),
                world, null, -64, 319);
    }

    @Test
    void aHollowHouseCountsItsWallsOnly() {
        // 5 x 4 x 5, open above the floor inside
        AreaLook look = look(new BlockPos(4, 73, 4), new BlockPos(0, 70, 0),
                (x, y, z) -> y == 70 || x == 0 || x == 4 || z == 0 || z == 4 ? STONE : Nav.AIR);
        assertEquals(25 + 3 * 16, look.blocks());
        assertEquals(new BlockPos(0, 70, 0), look.min());
        assertEquals(new BlockPos(4, 73, 4), look.max());
        assertTrue(look.exact());
    }

    @Test
    void whatIsLeftShrinksTheBox() {
        AreaLook look = look(BlockPos.ZERO, new BlockPos(9, 9, 9), (x, y, z) -> y < 2 && x > 5 ? STONE : Nav.AIR);
        assertEquals(new BlockPos(6, 0, 0), look.min());
        assertEquals(new BlockPos(9, 1, 9), look.max());
    }

    @Test
    void chestsStayAndLavaIsCounted() {
        AreaLook look = look(BlockPos.ZERO, new BlockPos(2, 0, 0), (x, y, z) -> x == 0 ? CHEST : x == 1 ? LAVA : STONE);
        assertEquals(1, look.blocks());
        assertEquals(1, look.lava());
    }

    @Test
    void anEmptyBoxHasNoCorners() {
        AreaLook look = look(BlockPos.ZERO, new BlockPos(3, 3, 3), (x, y, z) -> Nav.AIR);
        assertEquals(0, look.blocks());
        assertNull(look.min());
    }

    @Test
    void aBigBoxIsLookedAtInPart() {
        int[] asked = {0};
        AreaLook look = look(new BlockPos(0, 0, 0), new BlockPos(255, 63, 255), (x, y, z) -> {
            asked[0]++;
            return y < 32 ? STONE : Nav.AIR;
        });
        assertEquals(256 * 256 * 32, look.blocks(), 256 * 256);
        assertFalse(look.exact());
        assertTrue(asked[0] < 500_000, "asked " + asked[0]);
    }
}
