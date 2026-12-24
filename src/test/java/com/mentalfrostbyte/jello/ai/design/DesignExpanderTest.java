package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.ai.design.Design.Problem;
import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicLoader;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.StairsShape;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Operations to blocks: roofs, doors, beds, joins, air, limits, and the file. */
class DesignExpanderTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    private static DesignExpander.Result expand(String ops) {
        DesignParser.Result read = DesignParserTest.ops(ops);
        assertNotNull(read.design(), () -> read.problems().toString());
        return DesignExpander.expand(read.design(), false);
    }

    /** The block at a place in the design's own coordinates. */
    static BlockState at(DesignExpander.Result r, int x, int y, int z) {
        assertNotNull(r.schematic(), () -> r.problems().toString());
        return r.schematic().get(x - r.min().getX(), y - r.min().getY(), z - r.min().getZ());
    }

    private static Direction facing(DesignExpander.Result r, int x, int y, int z) {
        return at(r, x, y, z).getValue(StairBlock.FACING);
    }

    @Test
    void aGableRoofFacesItsRidge() {
        DesignExpander.Result r = expand("{\"op\":\"roof\",\"style\":\"gable\",\"from\":[0,5,0],\"to\":[8,5,6],\"block\":\"oak_stairs\",\"overhang\":1,"
                + "\"gable\":\"oak_planks\"}");
        assertEquals(new BlockPos(-1, 4, -1), r.min(), "one out and one down for the overhang");
        assertEquals(11, r.schematic().sizeX());
        assertEquals(9, r.schematic().sizeZ());
        for (int i = -1; i < 3; i++) {
            assertEquals(Direction.SOUTH, facing(r, 4, 5 + i, i), "north slope");
            assertEquals(Direction.NORTH, facing(r, 4, 5 + i, 6 - i), "south slope");
        }
        assertTrue(at(r, 4, 8, 3).is(Blocks.OAK_SLAB), "the ridge of an odd width");
        assertTrue(at(r, 0, 5, 3).is(Blocks.OAK_PLANKS), "the end is filled");
        assertTrue(at(r, 8, 6, 2).is(Blocks.OAK_PLANKS));
        assertFalse(at(r, 4, 5, 3).is(Blocks.OAK_PLANKS), "the attic isn't");
    }

    @Test
    void aGableRoofTheOtherWayAndEven() {
        DesignExpander.Result r = expand("{\"op\":\"roof\",\"style\":\"gable\",\"ridge\":\"z\",\"from\":[0,3,0],\"to\":[5,3,9],\"block\":\"spruce_stairs\"}");
        assertEquals(Direction.EAST, facing(r, 0, 3, 4));
        assertEquals(Direction.WEST, facing(r, 5, 3, 4));
        assertEquals(Direction.EAST, facing(r, 2, 5, 4), "two rows of stairs meet at the top");
        assertEquals(Direction.WEST, facing(r, 3, 5, 4));
        assertEquals(3, r.schematic().sizeY());
    }

    @Test
    void aHipRoofTurnsItsCorners() {
        DesignExpander.Result r = expand("{\"op\":\"roof\",\"style\":\"hip\",\"from\":[0,3,0],\"to\":[6,3,6],\"block\":\"oak_stairs\"}");
        assertEquals(Direction.SOUTH, facing(r, 3, 3, 0));
        assertEquals(Direction.NORTH, facing(r, 3, 3, 6));
        assertEquals(Direction.EAST, facing(r, 0, 3, 3));
        assertEquals(Direction.WEST, facing(r, 6, 3, 3));
        // North-west corner faces south, the row east of it does too, the column south of it faces east.
        assertEquals(StairsShape.OUTER_LEFT, at(r, 0, 3, 0).getValue(StairBlock.SHAPE));
        assertEquals(StairsShape.OUTER_RIGHT, at(r, 6, 3, 0).getValue(StairBlock.SHAPE));
        assertEquals(StairsShape.STRAIGHT, at(r, 3, 3, 0).getValue(StairBlock.SHAPE));
        assertTrue(at(r, 3, 6, 3).is(Blocks.OAK_SLAB));
    }

    @Test
    void doorsAndBedsComeWhole() {
        DesignExpander.Result r = expand("{\"op\":\"floor\",\"from\":[0,0,0],\"to\":[4,0,4],\"block\":\"stone\"},"
                + "{\"op\":\"door\",\"at\":[2,1,4],\"outside\":\"south\",\"block\":\"oak_door\",\"hinge\":\"right\"},"
                + "{\"op\":\"bed\",\"at\":[1,1,2],\"head\":\"north\",\"block\":\"red_bed\"}");
        assertEquals(DoubleBlockHalf.LOWER, at(r, 2, 1, 4).getValue(DoorBlock.HALF));
        assertEquals(DoubleBlockHalf.UPPER, at(r, 2, 2, 4).getValue(DoorBlock.HALF));
        assertEquals(DoorHingeSide.RIGHT, at(r, 2, 2, 4).getValue(DoorBlock.HINGE));
        assertEquals(Direction.NORTH, at(r, 2, 2, 4).getValue(DoorBlock.FACING));
        assertEquals(BedPart.FOOT, at(r, 1, 1, 2).getValue(BedBlock.PART));
        assertEquals(BedPart.HEAD, at(r, 1, 1, 1).getValue(BedBlock.PART));
        assertEquals(Direction.NORTH, at(r, 1, 1, 1).getValue(BedBlock.FACING));
    }

    @Test
    void halfADoorIsAProblem() {
        DesignExpander.Result r = expand("{\"op\":\"door\",\"at\":[0,0,0],\"outside\":\"south\",\"block\":\"oak_door\"},"
                + "{\"op\":\"block\",\"at\":[0,1,0],\"block\":\"stone\"}");
        assertNull(r.schematic());
        assertTrue(r.problems().getFirst().message().contains("other half"));
    }

    @Test
    void mirrorTurnsBlocksAndHinges() {
        DesignExpander.Result r = expand("{\"op\":\"mirror\",\"axis\":\"x\",\"at\":2.5,\"ops\":["
                + "{\"op\":\"door\",\"at\":[2,0,0],\"outside\":\"south\",\"block\":\"oak_door\"},"
                + "{\"op\":\"stairs\",\"at\":[0,0,0],\"climb\":\"east\",\"steps\":1,\"block\":\"oak_stairs\"}]}");
        assertEquals(DoorHingeSide.LEFT, at(r, 2, 0, 0).getValue(DoorBlock.HINGE));
        assertEquals(DoorHingeSide.RIGHT, at(r, 3, 1, 0).getValue(DoorBlock.HINGE), "a double door");
        assertEquals(Direction.EAST, facing(r, 0, 0, 0));
        assertEquals(Direction.WEST, facing(r, 5, 0, 0));
        DesignExpander.Result bed = expand("{\"op\":\"mirror\",\"axis\":\"z\",\"at\":3,\"ops\":[{\"op\":\"bed\",\"at\":[0,0,1],\"head\":\"north\",\"block\":\"red_bed\"}]}");
        assertEquals(BedPart.HEAD, at(bed, 0, 0, 0).getValue(BedBlock.PART));
        assertEquals(BedPart.FOOT, at(bed, 0, 0, 5).getValue(BedBlock.PART));
        assertEquals(Direction.SOUTH, at(bed, 0, 0, 6).getValue(BedBlock.FACING));
    }

    @Test
    void stairsClimbAndRepeatMoves() {
        DesignExpander.Result r = expand("{\"op\":\"stairs\",\"at\":[2,0,5],\"climb\":\"north\",\"steps\":3,\"width\":2,\"block\":\"stone_stairs\",\"under\":\"stone\"},"
                + "{\"op\":\"repeat\",\"times\":3,\"step\":[0,0,-4],\"ops\":[{\"op\":\"block\",\"at\":[9,0,0],\"block\":\"stone\"}]}");
        assertEquals(Direction.NORTH, facing(r, 2, 0, 5));
        assertEquals(Direction.NORTH, facing(r, 3, 2, 3), "right of someone going north is east");
        assertTrue(at(r, 2, 1, 3).is(Blocks.STONE));
        assertTrue(at(r, 9, 0, -8).is(Blocks.STONE));
    }

    @Test
    void neighboursJoin() {
        DesignExpander.Result r = expand("{\"op\":\"line\",\"from\":[0,0,0],\"to\":[3,0,0],\"block\":\"oak_fence\"},{\"op\":\"block\",\"at\":[4,0,0],\"block\":\"stone\"},"
                + "{\"op\":\"line\",\"from\":[0,0,3],\"to\":[2,0,3],\"block\":\"cobblestone_wall\"}");
        // Fence to fence goes by the game's tags, which only a world has: the ai-design-cabin scenario shows those.
        assertTrue(at(r, 3, 0, 0).getValue(FenceBlock.EAST), "to a whole block");
        assertFalse(at(r, 0, 0, 0).getValue(FenceBlock.WEST));
        assertEquals("low", at(r, 1, 0, 3).getValue(net.minecraft.world.level.block.WallBlock.EAST).getSerializedName());
        assertFalse(at(r, 1, 0, 3).getValue(net.minecraft.world.level.block.WallBlock.UP), "straight on: no post");
        assertTrue(at(r, 0, 0, 3).getValue(net.minecraft.world.level.block.WallBlock.UP));
    }

    @Test
    void roomsAreAirAndTheOutsideIsLeftAlone() {
        DesignExpander.Result r = expand("{\"op\":\"hollow\",\"from\":[0,0,0],\"to\":[4,4,4],\"block\":\"stone\"},{\"op\":\"block\",\"at\":[7,0,7],\"block\":\"stone\"}");
        assertTrue(at(r, 2, 2, 2).isAir());
        assertTrue(at(r, 6, 1, 6).is(Blocks.STRUCTURE_VOID));
        assertEquals(98 + 1, r.schematic().blockCount());
    }

    @Test
    void whatNothingHoldsIsToldThenLeftOut() {
        String ops = "{\"op\":\"block\",\"at\":[0,0,0],\"block\":\"stone\"},{\"op\":\"block\",\"at\":[0,2,0],\"block\":\"torch\"},"
                + "{\"op\":\"block\",\"at\":[0,0,1],\"block\":\"wall_torch[facing=south]\"},{\"op\":\"block\",\"at\":[3,0,0],\"block\":\"torch\"}";
        DesignExpander.Result first = expand(ops);
        assertNull(first.schematic());
        assertEquals(1, first.problems().size(), "only the one in the air: the ground holds the other");
        assertEquals(Problem.Kind.LOOSE, first.problems().getFirst().kind());
        DesignExpander.Result last = DesignExpander.expand(DesignParserTest.ops(ops).design(), true);
        assertNotNull(last.schematic());
        assertEquals(1, last.leftOut().size());
        assertEquals(3, last.schematic().blockCount());
    }

    @Test
    void whatFacesTheWrongWayIsTurnedToItsWall() {
        // The wall is north of the ladder; the model had it face the wall.
        DesignExpander.Result r = expand("{\"op\":\"box\",\"from\":[0,0,0],\"to\":[2,5,0],\"block\":\"stone\"},"
                + "{\"op\":\"pillar\",\"at\":[1,0,1],\"height\":6,\"block\":\"ladder[facing=north]\"},"
                + "{\"op\":\"block\",\"at\":[0,3,1],\"block\":\"wall_torch[facing=east]\"},"
                + "{\"op\":\"box\",\"from\":[2,5,1],\"to\":[2,5,2],\"block\":\"stone\"},"
                + "{\"op\":\"block\",\"at\":[2,4,2],\"block\":\"lantern\"}");
        for (int y = 0; y < 6; y++) {
            assertEquals(Direction.SOUTH, at(r, 1, y, 1).getValue(net.minecraft.world.level.block.LadderBlock.FACING), "rung " + y);
        }
        assertEquals(Direction.SOUTH, at(r, 0, 3, 1).getValue(net.minecraft.world.level.block.WallTorchBlock.FACING));
        assertTrue(at(r, 2, 4, 2).getValue(net.minecraft.world.level.block.LanternBlock.HANGING));
        assertTrue(r.leftOut().isEmpty());
    }

    @Test
    void tooBigTooManyAndEmpty() {
        assertEquals(Problem.Kind.TOO_BIG, expand("{\"op\":\"block\",\"at\":[0,0,0],\"block\":\"stone\"},{\"op\":\"block\",\"at\":[48,0,0],\"block\":\"stone\"}")
                .problems().getFirst().kind());
        assertEquals(Problem.Kind.TOO_MANY, expand("{\"op\":\"box\",\"from\":[0,0,0],\"to\":[47,47,47],\"block\":\"stone\"}").problems().getFirst().kind());
        assertEquals(Problem.Kind.TOO_MANY, expand("{\"op\":\"repeat\",\"times\":48,\"step\":[0,0,0],\"ops\":[{\"op\":\"repeat\",\"times\":48,\"step\":[0,0,0],"
                + "\"ops\":[{\"op\":\"box\",\"from\":[0,0,0],\"to\":[47,47,47],\"block\":\"stone\"}]}]}").problems().getFirst().kind(), "stops early");
        assertEquals(Problem.Kind.EMPTY, expand("{\"op\":\"block\",\"at\":[0,0,0],\"block\":\"air\"}").problems().getFirst().kind());
    }

    @Test
    void theFileReadsBackTheSame(@TempDir Path dir) throws Exception {
        DesignExpander.Result r = expand("{\"op\":\"hollow\",\"from\":[0,0,0],\"to\":[6,4,6],\"block\":\"oak_planks\"},"
                + "{\"op\":\"door\",\"at\":[3,1,6],\"outside\":\"south\",\"block\":\"oak_door\"},"
                + "{\"op\":\"roof\",\"style\":\"hip\",\"from\":[0,5,0],\"to\":[6,5,6],\"block\":\"oak_stairs\",\"overhang\":1}");
        Schematic wrote = r.schematic();
        DesignFiles.Saved saved = DesignFiles.save(dir, "Oak cabin", wrote, null);
        assertEquals("designs/oak-cabin.schem", saved.relative());
        Schematic read = SchematicLoader.load(saved.path());
        assertEquals(wrote.blockCount(), read.blockCount());
        assertEquals(wrote.dataVersion(), read.dataVersion());
        for (int y = 0; y < wrote.sizeY(); y++) {
            for (int z = 0; z < wrote.sizeZ(); z++) {
                for (int x = 0; x < wrote.sizeX(); x++) {
                    assertEquals(wrote.get(x, y, z), read.get(x, y, z), x + " " + y + " " + z);
                }
            }
        }
    }

    @Test
    void neverWritesOverSomeoneElsesFile(@TempDir Path dir) throws Exception {
        Schematic s = expand("{\"op\":\"block\",\"at\":[0,0,0],\"block\":\"stone\"}").schematic();
        Path theirs = Files.createDirectories(dir.resolve("designs")).resolve("oak-cabin.schem");
        Files.writeString(theirs, "mine");
        DesignFiles.Saved first = DesignFiles.save(dir, "Oak cabin", s, null);
        assertEquals("designs/oak-cabin-2.schem", first.relative());
        assertEquals("mine", Files.readString(theirs));
        DesignFiles.Saved again = DesignFiles.save(dir, "Oak cabin", s, first);
        assertEquals(first.relative(), again.relative(), "its own file, untouched");
        Files.setLastModifiedTime(again.path(), java.nio.file.attribute.FileTime.fromMillis(1000));
        assertFalse(again.untouched());
        assertNotEquals(first.relative(), DesignFiles.save(dir, "Oak cabin", s, again).relative(), "the player changed it");
        assertEquals("design-con", DesignFiles.slug("CON"));
        assertEquals("a-b", DesignFiles.slug("../a\\b/"));
    }
}
