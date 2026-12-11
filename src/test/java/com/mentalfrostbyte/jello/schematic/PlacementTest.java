package com.mentalfrostbyte.jello.schematic;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Placement transforms, views, the material list, block matching and the placements file. */
class PlacementTest {
    private static final BlockPos ORIGIN = new BlockPos(100, 64, -200);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void knownRotations() {
        assertEquals(ORIGIN.offset(0, 0, 1), new PlacementTransform(ORIGIN, Rotation.CLOCKWISE_90, Mirror.NONE).toWorld(1, 0, 0));
        assertEquals(ORIGIN.offset(-1, 0, 0), new PlacementTransform(ORIGIN, Rotation.CLOCKWISE_90, Mirror.NONE).toWorld(0, 0, 1));
        assertEquals(ORIGIN.offset(0, 0, -1), new PlacementTransform(ORIGIN, Rotation.COUNTERCLOCKWISE_90, Mirror.NONE).toWorld(1, 0, 0));
        assertEquals(ORIGIN.offset(-2, 3, -1), new PlacementTransform(ORIGIN, Rotation.CLOCKWISE_180, Mirror.NONE).toWorld(2, 3, 1));
        assertEquals(ORIGIN.offset(2, 0, -1), new PlacementTransform(ORIGIN, Rotation.NONE, Mirror.LEFT_RIGHT).toWorld(2, 0, 1));
        assertEquals(ORIGIN.offset(-2, 0, 1), new PlacementTransform(ORIGIN, Rotation.NONE, Mirror.FRONT_BACK).toWorld(2, 0, 1));
    }

    @Test
    void inverseAndFastFormsAgree() {
        for (Rotation rotation : Rotation.values()) {
            for (Mirror mirror : Mirror.values()) {
                PlacementTransform t = new PlacementTransform(ORIGIN, rotation, mirror);
                for (int x = -3; x <= 3; x++) {
                    for (int z = -3; z <= 3; z++) {
                        BlockPos world = t.toWorld(x, 5, z);
                        assertEquals(new BlockPos(x, 5, z), t.toLocal(world), rotation + " " + mirror);
                        assertEquals(world.getX(), t.worldX(x, z), rotation + " " + mirror);
                        assertEquals(world.getZ(), t.worldZ(x, z), rotation + " " + mirror);
                        assertEquals(x, t.localX(world.getX(), world.getZ()), rotation + " " + mirror);
                        assertEquals(z, t.localZ(world.getX(), world.getZ()), rotation + " " + mirror);
                    }
                }
            }
        }
    }

    /** A block facing toward a neighbour still faces that neighbour after the transform. */
    @Test
    void statesTurnWithPositions() {
        for (Rotation rotation : Rotation.values()) {
            for (Mirror mirror : Mirror.values()) {
                PlacementTransform t = new PlacementTransform(ORIGIN, rotation, mirror);
                for (Direction facing : Direction.Plane.HORIZONTAL) {
                    BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
                    BlockPos step = t.toWorld(facing.getStepX(), 0, facing.getStepZ()).subtract(t.toWorld(0, 0, 0));
                    Direction turned = t.apply(stairs).getValue(BlockStateProperties.HORIZONTAL_FACING);
                    assertEquals(Direction.getNearest(step, null), turned, rotation + " " + mirror + " " + facing);
                }
                Direction.Axis axis = t.apply(Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X))
                        .getValue(BlockStateProperties.AXIS);
                BlockPos xStep = t.toWorld(1, 0, 0).subtract(t.toWorld(0, 0, 0));
                assertEquals(xStep.getX() != 0 ? Direction.Axis.X : Direction.Axis.Z, axis, rotation + " " + mirror);
            }
        }
    }

    private static Schematic tower() {
        // 2 x 3 x 1 with a void cell: layer 0 stone + stone, layer 1 planks + void, layer 2 air + glass.
        return new Schematic.Builder("tower", SchematicFormat.SPONGE, 0, 0, 0, 2, 3, 1)
                .set(0, 0, 0, Blocks.STONE.defaultBlockState())
                .set(1, 0, 0, Blocks.STONE.defaultBlockState())
                .set(0, 1, 0, Blocks.OAK_PLANKS.defaultBlockState())
                .set(1, 1, 0, Blocks.STRUCTURE_VOID.defaultBlockState())
                .set(1, 2, 0, Blocks.GLASS.defaultBlockState())
                .build();
    }

    @Test
    void viewHonoursLayersVoidAndTransform() {
        Schematic tower = tower();
        Placement placement = new Placement(UUID.randomUUID(), "tower.schem", "local:test|minecraft:overworld", ORIGIN);
        placement.setRotation(Rotation.CLOCKWISE_90);
        PlacementView view = new PlacementView(tower, placement);
        assertSame(Blocks.STONE.defaultBlockState(), view.desiredAt(ORIGIN));
        assertSame(Blocks.STONE.defaultBlockState(), view.desiredAt(ORIGIN.offset(0, 0, 1)));
        assertNull(view.desiredAt(ORIGIN.offset(1, 0, 0)));
        assertNull(view.desiredAt(ORIGIN.offset(0, 1, 1)), "structure void is not part of the schematic");
        assertTrue(view.desiredAt(ORIGIN.offset(0, 2, 0)).isAir());
        assertEquals(4L, view.visibleBlockCount());
        assertEquals(ORIGIN, view.min());
        assertEquals(ORIGIN.offset(0, 2, 1), view.max());

        placement.setLayers(1, 1);
        assertFalse(view.isCurrent());
        PlacementView layer = new PlacementView(tower, placement);
        assertNull(layer.desiredAt(ORIGIN));
        assertSame(Blocks.OAK_PLANKS.defaultBlockState(), layer.desiredAt(ORIGIN.offset(0, 1, 0)));
        assertNull(layer.desiredAt(ORIGIN.offset(0, 2, 1)));
        assertEquals(1L, layer.visibleBlockCount());
        assertEquals(ORIGIN.offset(0, 1, 0), layer.min());
        assertEquals(ORIGIN.offset(0, 1, 1), layer.max());
    }

    @Test
    void materialsCountItemsPerBlock() {
        assertEquals(2, Materials.itemCount(Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE)));
        assertEquals(0, Materials.itemCount(Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER)));
        assertEquals(1, Materials.itemCount(Blocks.OAK_DOOR.defaultBlockState()));
        assertEquals(0, Materials.itemCount(Blocks.BED.red().defaultBlockState().setValue(BlockStateProperties.BED_PART, BedPart.HEAD)));
        assertEquals(3, Materials.itemCount(Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 3)));
        assertEquals(0, Materials.itemCount(Blocks.AIR.defaultBlockState()));
        assertSame(Items.WATER_BUCKET, Materials.itemFor(Blocks.WATER.defaultBlockState()));

        Placement placement = new Placement(UUID.randomUUID(), "tower.schem", "w", ORIGIN);
        List<Materials.Entry> list = Materials.compute(new PlacementView(tower(), placement), null, null);
        assertEquals(3, list.size());
        assertSame(Items.STONE, list.getFirst().item());
        assertEquals(2L, list.getFirst().need());
        assertEquals(Materials.Status.NONE, list.getFirst().status(false));
        assertEquals(Materials.Status.ENOUGH, list.getFirst().status(true));
    }

    @Test
    void matchingIgnoresWorldDrivenProperties() {
        BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
        assertTrue(BlockMatch.matches(fence.setValue(BlockStateProperties.NORTH, true), fence));
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState();
        assertTrue(BlockMatch.matches(stairs.setValue(BlockStateProperties.WATERLOGGED, true), stairs));
        assertFalse(BlockMatch.matches(stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), stairs));
        assertFalse(BlockMatch.matches(Blocks.SPRUCE_STAIRS.defaultBlockState(), stairs));
        assertTrue(BlockMatch.matches(Blocks.AIR.defaultBlockState(), Blocks.CAVE_AIR.defaultBlockState()));
        assertFalse(BlockMatch.matches(Blocks.STONE.defaultBlockState(), Blocks.AIR.defaultBlockState()));

        // A single slab grows into a double one, candles count up; neither grows past what is wanted.
        BlockState slab = Blocks.STONE_SLAB.defaultBlockState();
        BlockState doubleSlab = slab.setValue(BlockStateProperties.SLAB_TYPE, net.minecraft.world.level.block.state.properties.SlabType.DOUBLE);
        assertTrue(BlockMatch.grows(slab, doubleSlab));
        assertFalse(BlockMatch.grows(doubleSlab, doubleSlab));
        assertFalse(BlockMatch.grows(slab, slab.setValue(BlockStateProperties.SLAB_TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP)));
        BlockState candles = Blocks.CANDLE.defaultBlockState();
        assertTrue(BlockMatch.grows(candles, candles.setValue(BlockStateProperties.CANDLES, 3)));
        assertFalse(BlockMatch.grows(candles.setValue(BlockStateProperties.CANDLES, 3), candles));
        assertFalse(BlockMatch.grows(Blocks.SMOOTH_STONE_SLAB.defaultBlockState(), doubleSlab));
    }

    @Test
    void storeRoundTrip(@TempDir Path dir) {
        Path file = dir.resolve("sigma5").resolve("schematics").resolve("placements.json");
        PlacementStore store = new PlacementStore(file);
        Placement a = new Placement(UUID.randomUUID(), "houses/tower.litematic", "server:play.example.net|minecraft:overworld", ORIGIN);
        a.setRotation(Rotation.COUNTERCLOCKWISE_90);
        a.setMirror(Mirror.FRONT_BACK);
        a.setLayers(2, 7);
        Placement b = new Placement(UUID.randomUUID(), "farm.schem", "local:World|minecraft:the_nether", BlockPos.ZERO);
        store.add(a);
        store.add(b);
        store.setActive(a.world(), a);
        store.setPreview(false);
        store.save();

        PlacementStore loaded = new PlacementStore(file);
        loaded.load();
        assertEquals(2, loaded.all().size());
        assertFalse(loaded.preview());
        Placement back = loaded.active(a.world());
        assertNotNull(back);
        assertEquals(a.id(), back.id());
        assertEquals("houses/tower.litematic", back.file());
        assertEquals(ORIGIN, back.origin());
        assertEquals(Rotation.COUNTERCLOCKWISE_90, back.rotation());
        assertEquals(Mirror.FRONT_BACK, back.mirror());
        assertEquals(2, back.layerMin());
        assertEquals(7, back.layerMax());
        Placement other = loaded.find("farm.schem", b.world());
        assertNotNull(other);
        assertTrue(other.allLayers());
        assertNull(loaded.active(b.world()));
    }
}
