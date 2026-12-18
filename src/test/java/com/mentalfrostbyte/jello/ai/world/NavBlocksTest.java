package com.mentalfrostbyte.jello.ai.world;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The block classification over real block states (the ai/world dev check, plan 7 AI-1), with the vanilla data
 * pack's tags bound the way a server sends them.
 */
class NavBlocksTest {
    private static boolean tagsBound;

    /** Registries plus the vanilla data pack's tags (tool classes, tiers, climbable), as a server would send them. */
    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
        try {
            int bound = VanillaBlockTags.bind();
            tagsBound = Blocks.STONE.defaultBlockState().is(BlockTags.MINEABLE_WITH_PICKAXE);
            System.out.println("[NavBlocks] vanilla block tags bound: " + bound);
        } catch (IOException | RuntimeException e) {
            System.out.println("[NavBlocks] vanilla tags not bound: " + e);
        }
        NavBlocks.reset();
    }

    private static int e(BlockState state) {
        return NavBlocks.entry(state);
    }

    @Test
    void everyStateClassifiesAndFitsTheTable() {
        Set<Integer> distinct = new HashSet<>();
        int states = 0;
        for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
            int entry = e(state);
            assertFalse(Nav.unknown(entry), () -> "unknown shape for " + state);
            distinct.add(entry);
            states++;
        }
        System.out.println("[NavBlocks] " + states + " states -> " + distinct.size() + " nav entries");
        assertTrue(distinct.size() <= 253, "vanilla must fit the 8-bit table without stand-ins: " + distinct.size());
    }

    @Test
    void basics() {
        assertEquals(Nav.AIR, e(Blocks.AIR.defaultBlockState()));
        assertEquals(Nav.AIR, e(Blocks.CAVE_AIR.defaultBlockState()));
        int stone = e(Blocks.STONE.defaultBlockState());
        assertEquals(Nav.SHAPE_FULL, Nav.shape(stone));
        assertTrue(Nav.floor(stone));
        assertTrue(Nav.breakable(stone));
        assertTrue(Nav.placeAgainst(stone));
        assertTrue(Nav.needsTool(stone));
        assertEquals(1.5f, Nav.hardness(stone));
    }

    @Test
    void toolsAndTiers() {
        assertTrue(tagsBound, "vanilla tags must bind for this check");
        assertEquals(Nav.TOOL_PICKAXE, Nav.tool(e(Blocks.STONE.defaultBlockState())));
        assertEquals(Nav.TOOL_AXE, Nav.tool(e(Blocks.OAK_LOG.defaultBlockState())));
        assertEquals(Nav.TOOL_SHOVEL, Nav.tool(e(Blocks.DIRT.defaultBlockState())));
        assertEquals(Nav.TOOL_HOE, Nav.tool(e(Blocks.OAK_LEAVES.defaultBlockState())));
        assertEquals(Nav.TOOL_SWORD, Nav.tool(e(Blocks.COBWEB.defaultBlockState())));
        assertEquals(0, Nav.tier(e(Blocks.COAL_ORE.defaultBlockState())));
        assertEquals(1, Nav.tier(e(Blocks.IRON_ORE.defaultBlockState())));
        assertEquals(2, Nav.tier(e(Blocks.DIAMOND_ORE.defaultBlockState())));
        assertEquals(3, Nav.tier(e(Blocks.OBSIDIAN.defaultBlockState())));
        assertTrue(Nav.needsTool(e(Blocks.DIAMOND_ORE.defaultBlockState())));
        assertFalse(Nav.needsTool(e(Blocks.DIRT.defaultBlockState())));
        assertEquals(Nav.SHAPE_LADDER, Nav.shape(e(Blocks.TWISTING_VINES.defaultBlockState())), "climbable by tag");
    }

    @Test
    void liquids() {
        int water = e(Blocks.WATER.defaultBlockState());
        assertEquals(Nav.SHAPE_OPEN, Nav.shape(water));
        assertTrue(Nav.has(water, Nav.F_WATER) && Nav.has(water, Nav.F_SOURCE));
        assertFalse(Nav.breakable(water));
        assertTrue(Nav.replaceable(water));
        int lava = e(Blocks.LAVA.defaultBlockState());
        assertTrue(Nav.dangerous(lava));
        assertFalse(Nav.passable(lava, true));
        assertFalse(Nav.replaceable(lava));
        int flowing = e(Blocks.WATER.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 3));
        assertFalse(Nav.has(flowing, Nav.F_SOURCE));
        int logged = e(Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.WATERLOGGED, true));
        assertTrue(Nav.has(logged, Nav.F_WATER));
    }

    @Test
    void shapes() {
        int bottom = e(Blocks.OAK_SLAB.defaultBlockState());
        assertEquals(Nav.SHAPE_FULL, Nav.shape(bottom));
        assertTrue(Nav.has(bottom, Nav.F_LOW_STEP));
        int top = e(Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        assertFalse(Nav.has(top, Nav.F_LOW_STEP));
        assertEquals(Nav.SHAPE_TALL, Nav.shape(e(Blocks.OAK_FENCE.defaultBlockState())));
        assertEquals(Nav.SHAPE_TALL, Nav.shape(e(Blocks.COBBLESTONE_WALL.defaultBlockState())));
        assertEquals(Nav.SHAPE_PARTIAL, Nav.shape(e(Blocks.GLASS_PANE.defaultBlockState())));
        assertEquals(Nav.SHAPE_PARTIAL, Nav.shape(e(Blocks.LANTERN.defaultBlockState())));
        assertEquals(Nav.SHAPE_OPEN, Nav.shape(e(Blocks.MOSS_CARPET.defaultBlockState())));
        assertEquals(Nav.SHAPE_OPEN, Nav.shape(e(Blocks.TORCH.defaultBlockState())));
        int grass = e(Blocks.SHORT_GRASS.defaultBlockState());
        assertEquals(Nav.SHAPE_OPEN, Nav.shape(grass));
        assertTrue(Nav.has(grass, Nav.F_REPLACEABLE));
        assertTrue(Nav.has(e(Blocks.SNOW.defaultBlockState()), Nav.F_REPLACEABLE));
        int deepSnow = e(Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 4));
        assertEquals(Nav.SHAPE_FULL, Nav.shape(deepSnow));
        assertTrue(Nav.has(deepSnow, Nav.F_LOW_STEP));
    }

    @Test
    void doorsGatesLaddersScaffolding() {
        int door = e(Blocks.OAK_DOOR.defaultBlockState());
        assertEquals(Nav.SHAPE_DOOR, Nav.shape(door));
        assertTrue(Nav.has(door, Nav.F_OPENABLE));
        assertEquals(Nav.SHAPE_OPEN, Nav.shape(e(Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.OPEN, true))));
        assertEquals(Nav.SHAPE_PARTIAL, Nav.shape(e(Blocks.IRON_DOOR.defaultBlockState())));
        assertEquals(Nav.SHAPE_DOOR, Nav.shape(e(Blocks.OAK_FENCE_GATE.defaultBlockState())));
        assertEquals(Nav.SHAPE_OPEN, Nav.shape(e(Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.OPEN, true))));
        int ladder = e(Blocks.LADDER.defaultBlockState());
        assertEquals(Nav.SHAPE_LADDER, Nav.shape(ladder));
        assertTrue(Nav.has(ladder, Nav.F_CLIMB));
        assertEquals(Nav.SHAPE_LADDER, Nav.shape(e(Blocks.VINE.defaultBlockState())));
        int scaffold = e(Blocks.SCAFFOLDING.defaultBlockState());
        assertEquals(Nav.SHAPE_SCAFFOLD, Nav.shape(scaffold));
        assertTrue(Nav.floor(scaffold));
    }

    @Test
    void dangerAndNeverBreak() {
        assertTrue(Nav.has(e(Blocks.CACTUS.defaultBlockState()), Nav.F_AVOID));
        assertTrue(Nav.has(e(Blocks.SWEET_BERRY_BUSH.defaultBlockState()), Nav.F_AVOID));
        assertTrue(Nav.has(e(Blocks.POWDER_SNOW.defaultBlockState()), Nav.F_AVOID));
        int magma = e(Blocks.MAGMA_BLOCK.defaultBlockState());
        assertTrue(Nav.has(magma, Nav.F_AVOID));
        assertFalse(Nav.floor(magma));
        assertTrue(Nav.has(e(Blocks.FIRE.defaultBlockState()), Nav.F_FIRE));
        assertTrue(Nav.has(e(Blocks.CHEST.defaultBlockState()), Nav.F_NEVER_BREAK));
        assertTrue(Nav.has(e(Blocks.SPAWNER.defaultBlockState()), Nav.F_NEVER_BREAK));
        assertTrue(Nav.has(e(Blocks.BED.red().defaultBlockState()), Nav.F_NEVER_BREAK));
        assertTrue(Nav.has(e(Blocks.NETHER_PORTAL.defaultBlockState()), Nav.F_NEVER_BREAK));
        int bedrock = e(Blocks.BEDROCK.defaultBlockState());
        assertFalse(Nav.breakable(bedrock));
        assertTrue(Nav.floor(bedrock));
        assertTrue(Nav.has(e(Blocks.SAND.defaultBlockState()), Nav.F_FALLS));
        assertTrue(Nav.has(e(Blocks.GRAVEL.defaultBlockState()), Nav.F_FALLS));
        int web = e(Blocks.COBWEB.defaultBlockState());
        assertEquals(Nav.SHAPE_OPEN, Nav.shape(web));
        assertTrue(Nav.has(web, Nav.F_SLOW));
        assertTrue(Nav.breakable(web));
        assertTrue(Nav.has(e(Blocks.SOUL_SAND.defaultBlockState()), Nav.F_SLOW));
        assertEquals(50f, Nav.hardness(e(Blocks.OBSIDIAN.defaultBlockState())));
    }

    @Test
    void idsAreCachedAndStable() {
        BlockState stone = Blocks.STONE.defaultBlockState();
        int id = NavBlocks.id(stone);
        assertTrue(tagsBound, "vanilla tags must bind for this check");
        assertEquals(NavTable.ID_HIDDEN, id, "stone is exactly the Legit stand-in for unseen blocks");
        assertEquals(id, NavBlocks.id(stone));
        assertEquals(NavTable.ID_AIR, NavBlocks.id(Blocks.AIR.defaultBlockState()));
        NavBlocks.reset();
        assertEquals(id, NavBlocks.id(stone));
    }

    @Test
    void sectionConversion() {
        PalettedContainer<BlockState> states = new PalettedContainer<>(Blocks.AIR.defaultBlockState(),
                Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY));
        assertTrue(NavBlocks.section(states).isUniform());
        assertEquals(NavTable.ID_AIR, NavBlocks.section(states).get(3, 3, 3));
        states.set(1, 2, 3, Blocks.STONE.defaultBlockState());
        states.set(15, 15, 15, Blocks.LAVA.defaultBlockState());
        NavSection section = NavBlocks.section(states);
        assertFalse(section.isUniform());
        int stone = NavBlocks.id(Blocks.STONE.defaultBlockState());
        assertEquals(stone, section.get(1, 2, 3));
        assertTrue(Nav.has(NavBlocks.TABLE.entry(section.get(15, 15, 15)), Nav.F_LAVA));
        assertEquals(NavTable.ID_AIR, section.get(3, 2, 1));
        NavSection changed = section.with(2, new int[]{NavSection.index(1, 2, 3), NavSection.index(0, 0, 0)},
                new int[]{NavTable.ID_AIR, NavTable.ID_HIDDEN});
        assertEquals(NavTable.ID_AIR, changed.get(1, 2, 3));
        assertEquals(NavTable.ID_HIDDEN, changed.get(0, 0, 0));
        assertEquals(stone, section.get(1, 2, 3), "sections are immutable");
    }
}
