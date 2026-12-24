package com.mentalfrostbyte.jello.schematic;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.StairsShape;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Swapped blocks and repeated placements: what the view shows, counts and saves. */
class SwapRepeatTest {
    private static final BlockPos ORIGIN = new BlockPos(10, 64, -20);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Block block(String id) {
        Block block = Swaps.block(id);
        assertNotNull(block, id);
        return block;
    }

    private static Placement placement() {
        return new Placement(UUID.randomUUID(), "a.schem", "w", ORIGIN);
    }

    /** 3 x 2 x 1: oak planks, air, a stair at the end of the lower layer, a log above the planks. */
    private static Schematic small() {
        Schematic.Builder b = new Schematic.Builder("small", SchematicFormat.SPONGE, 0, 0, 0, 3, 2, 1);
        b.fill(Blocks.AIR.defaultBlockState());
        b.set(0, 0, 0, block("oak_planks").defaultBlockState());
        b.set(2, 0, 0, stairs("oak_stairs"));
        b.set(0, 1, 0, block("oak_log").defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        return b.build();
    }

    private static BlockState stairs(String id) {
        return block(id).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST).setValue(BlockStateProperties.HALF, Half.TOP)
                .setValue(BlockStateProperties.STAIRS_SHAPE, StairsShape.INNER_LEFT).setValue(BlockStateProperties.WATERLOGGED, true);
    }

    private static Map<Block, Block> found(String from, String to, String... used) {
        SwapFinder.Found found = SwapFinder.find(from, to, false, java.util.Arrays.stream(used).map(SwapRepeatTest::block).toList());
        assertNull(found.problem());
        return found.blocks();
    }

    // ---- swaps ----

    @Test
    void aSwapKeepsTheState() {
        Swaps swaps = Swaps.NONE.with(Map.of(block("oak_stairs"), block("spruce_stairs")));
        assertEquals(stairs("spruce_stairs"), swaps.apply(stairs("oak_stairs")));
        assertSame(Blocks.STONE.defaultBlockState(), swaps.apply(Blocks.STONE.defaultBlockState()));
    }

    @Test
    void aSwapSeesTheEarlierOnes() {
        Block oak = block("oak_planks");
        Block spruce = block("spruce_planks");
        Block birch = block("birch_planks");
        Swaps swaps = Swaps.NONE.with(Map.of(oak, spruce)).with(Map.of(spruce, birch));
        assertEquals(Map.of(oak, birch, spruce, birch), swaps.blocks());
        assertTrue(Swaps.NONE.with(Map.of(oak, spruce)).with(Map.of(spruce, oak)).blocks().get(oak) == null, "there and back is no swap");
        assertEquals(Map.of(oak, spruce, spruce, oak), Swaps.NONE.with(Map.of(oak, spruce, spruce, oak)).blocks());
        assertEquals(Map.of(spruce, birch), swaps.without(oak).blocks());
    }

    @Test
    void aWoodSwapsAllItsBlocks() {
        assertEquals(Map.of(block("oak_planks"), block("spruce_planks"), block("oak_stairs"), block("spruce_stairs"), block("stripped_oak_log"),
                        block("stripped_spruce_log"), block("oak_door"), block("spruce_door"), block("oak_wall_sign"), block("spruce_wall_sign")),
                found("Oak", "spruce wood", "oak_planks", "oak_stairs", "stripped_oak_log", "oak_door", "oak_wall_sign", "dark_oak_planks", "stone"));
        assertEquals(Map.of(block("oak_log"), block("crimson_stem"), block("oak_wood"), block("crimson_hyphae")), found("oak", "crimson", "oak_log", "oak_wood"));
        assertEquals(Map.of(block("oak_log"), block("bamboo_block"), block("oak_sapling"), block("mangrove_propagule")).keySet(),
                java.util.Set.of(block("oak_log"), block("oak_sapling")));
        assertEquals(Map.of(block("oak_sapling"), block("mangrove_propagule")), found("oak", "mangrove", "oak_sapling"));
        assertEquals(Map.of(block("dark_oak_fence"), block("oak_fence")), found("dark oak", "oak", "dark_oak_fence", "oak_fence"));
    }

    @Test
    void whatHasNoCounterpartIsSaid() {
        SwapFinder.Found found = SwapFinder.find("oak", "crimson", false, List.of(block("oak_planks"), block("oak_leaves")));
        assertEquals(Map.of(block("oak_planks"), block("crimson_planks")), found.blocks());
        assertEquals(List.of(block("oak_leaves")), found.without());
    }

    @Test
    void coloursLeaveUndyedNamesAlone() {
        assertEquals(Map.of(block("light_blue_wool"), block("red_wool"), block("light_blue_stained_glass"), block("red_stained_glass")),
                found("light blue", "red", "light_blue_wool", "light_blue_stained_glass", "blue_wool"));
        assertEquals(Map.of(block("red_wool"), block("white_wool")), found("red", "white", "red_wool", "red_tulip", "red_sandstone"));
    }

    @Test
    void oneBlockSwapsOnlyItselfAndItsWallVersion() {
        SwapFinder.Found found = SwapFinder.find("stone bricks", "deepslate_bricks", false, List.of(block("stone_bricks"), block("stone_brick_stairs")));
        assertEquals(Map.of(block("stone_bricks"), block("deepslate_bricks")), found.blocks());
        assertEquals(List.of(block("stone_brick_stairs")), found.others());
        assertEquals(Map.of(block("torch"), block("soul_torch"), block("wall_torch"), block("soul_wall_torch")),
                found("torches", "soul torch", "torch", "wall_torch"));
    }

    @Test
    void allTakesTheStairsAndSlabsAlong() {
        SwapFinder.Found found = SwapFinder.find("stone_bricks", "deepslate_bricks", true,
                List.of(block("stone_bricks"), block("stone_brick_stairs"), block("stone_brick_wall"), block("stone")));
        assertEquals(Map.of(block("stone_bricks"), block("deepslate_bricks"), block("stone_brick_stairs"), block("deepslate_brick_stairs"),
                block("stone_brick_wall"), block("deepslate_brick_wall")), found.blocks());
    }

    @Test
    void badSwapsSayWhy() {
        List<Block> used = List.of(block("oak_planks"), block("stone"));
        assertNotNull(SwapFinder.find("oak planks", "air", false, used).problem());
        assertNotNull(SwapFinder.find("oak planks", "oak door", false, used).problem(), "a door takes two blocks");
        assertNotNull(SwapFinder.find("oak planks", "water", false, used).problem());
        assertNotNull(SwapFinder.find("birch", "oak", false, used).problem(), "none here");
        assertNotNull(SwapFinder.find("oak", "stone", false, used).problem(), "a kind to one block");
        assertNotNull(SwapFinder.find("oak", "blorb", false, used).problem());
        assertNotNull(SwapFinder.find("stone", "stone", false, used).problem());
    }

    @Test
    void theViewAndTheMaterialsSeeTheSwap() {
        Placement placement = placement();
        placement.setRotation(Rotation.CLOCKWISE_90);
        PlacementView before = new PlacementView(small(), placement);
        placement.setSwaps(Swaps.NONE.with(found("oak", "spruce", "oak_planks", "oak_stairs", "oak_log")));
        assertTrue(!before.isCurrent());
        PlacementView view = new PlacementView(small(), placement);
        assertSame(block("spruce_planks"), view.desiredAt(ORIGIN).getBlock());
        assertEquals(stairs("spruce_stairs").rotate(Rotation.CLOCKWISE_90), view.desiredAt(view.transform().toWorld(2, 0, 0)));
        assertEquals(List.of(Items.SPRUCE_LOG, Items.SPRUCE_PLANKS, Items.SPRUCE_STAIRS),
                Materials.compute(view, null, null).stream().map(Materials.Entry::item).sorted(java.util.Comparator.comparing(Object::toString)).toList());
        assertSame(block("oak_planks"), view.schematic().get(0, 0, 0).getBlock(), "the file stays as it is");
    }

    // ---- the Swap blocks tab ----

    private static PlacementView with(Swaps swaps) {
        Placement placement = placement();
        placement.setSwaps(swaps);
        return new PlacementView(small(), placement);
    }

    @Test
    void theTabListsTheFilesOwnBlocks() {
        Placement placement = placement();
        placement.setSwaps(Swaps.NONE.with(Map.of(block("oak_log"), block("stone"))));
        placement.setRepeat(Repeat.row(Direction.EAST, 4, 0).mirrored(true));
        List<SchematicHelper.Part> parts = SchematicHelper.parts(new PlacementView(small(), placement));
        assertEquals(List.of(new SchematicHelper.Part(block("oak_log"), block("stone"), 4, false),
                new SchematicHelper.Part(block("oak_planks"), block("oak_planks"), 4, false),
                new SchematicHelper.Part(block("oak_stairs"), block("oak_stairs"), 4, true)), parts);
    }

    @Test
    void oneRowLeavesTheOthersAlone() {
        // Oak and birch both look like spruce: the oak row changes only the oak.
        Swaps both = Swaps.NONE.with(Map.of(block("oak_planks"), block("spruce_planks"), block("birch_planks"), block("spruce_planks")));
        Swaps changed = both.set(Map.of(block("oak_planks"), block("cherry_planks")));
        assertEquals(Map.of(block("oak_planks"), block("cherry_planks"), block("birch_planks"), block("spruce_planks")), changed.blocks());
        assertEquals(Map.of(block("birch_planks"), block("spruce_planks")), both.set(Map.of(block("oak_planks"), block("oak_planks"))).blocks());
        assertEquals(Map.of(block("torch"), block("soul_torch"), block("wall_torch"), block("soul_wall_torch")),
                SwapFinder.withWallOnes(block("torch"), block("soul_torch"), List.of(block("torch"), block("wall_torch"), block("stone"))));
        assertEquals(Map.of(block("torch"), block("torch"), block("wall_torch"), block("wall_torch")),
                SwapFinder.withWallOnes(block("torch"), block("torch"), List.of(block("torch"), block("wall_torch"))));
    }

    @Test
    void knowsWhichWoodItIsIn() {
        assertEquals("oak", SchematicHelper.wood(with(Swaps.NONE)));
        assertEquals("spruce", SchematicHelper.wood(with(Swaps.NONE.with(found("oak", "spruce", "oak_planks", "oak_stairs", "oak_log")))));
        assertNull(SchematicHelper.wood(with(Swaps.NONE.with(found("oak", "spruce", "oak_planks")))), "a mix is none");
        assertTrue(SwapFinder.woods().containsAll(List.of("oak", "dark_oak", "crimson")));
        assertEquals("oak", SwapFinder.woods().getFirst());
        assertSame(block("crimson_stem"), SwapFinder.inWood(block("oak_log"), "crimson"));
        assertNull(SwapFinder.inWood(block("oak_leaves"), "crimson"));
        assertTrue(SwapFinder.fits(block("oak_door"), block("iron_door")));
        assertTrue(!SwapFinder.fits(block("oak_planks"), block("oak_door")));
    }

    // ---- repeat ----

    @Test
    void copiesStandGapsApart() {
        for (Direction way : Direction.values()) {
            for (Rotation rotation : Rotation.values()) {
                Placement placement = placement();
                placement.setRotation(rotation);
                placement.setMirror(Mirror.FRONT_BACK);
                PlacementView one = new PlacementView(small(), placement);
                placement.setRepeat(Repeat.row(way, 4, 2));
                PlacementView row = new PlacementView(small(), placement);
                Vec3i size = one.size();
                int length = way.getAxis().choose(size.getX(), size.getY(), size.getZ());
                assertEquals(4, row.copies().size());
                assertEquals(length * 4 + 6, way.getAxis().choose(row.size().getX(), row.size().getY(), row.size().getZ()), way + " " + rotation);
                int blocks = 0;
                for (BlockPos pos : BlockPos.betweenClosed(row.min().offset(-3, -3, -3), row.max().offset(3, 3, 3))) {
                    BlockState want = null;
                    for (int copy = 0; copy < 4 && want == null; copy++) {
                        want = one.desiredAt(pos.relative(way, -copy * (length + 2)));
                    }
                    assertSame(want, row.desiredAt(pos), way + " " + rotation + " " + pos);
                    blocks += want != null && !want.isAir() ? 1 : 0;
                }
                assertEquals(blocks, row.visibleBlockCount());
                assertEquals(3 * 4, blocks);
            }
        }
    }

    @Test
    void aGridCountsBothWays() {
        Placement placement = placement();
        placement.setRepeat(new Repeat(Direction.EAST, 3, 1, Direction.NORTH, 2, 4));
        PlacementView view = new PlacementView(small(), placement);
        assertEquals(6, view.copies().size());
        assertEquals(new Vec3i(11, 2, 6), view.size());
        assertEquals(18, view.visibleBlockCount());
        assertSame(block("oak_planks"), view.desiredAt(ORIGIN.offset(8, 0, -5)).getBlock());
        assertNull(view.desiredAt(ORIGIN.offset(3, 0, 0)), "between two copies");
        assertEquals(6, Materials.compute(view, null, null).getFirst().total());
    }

    @Test
    void layersCutEveryCopyAndLeaveTheStepAlone() {
        Placement placement = placement();
        placement.setLayers(1, 1);
        placement.setRepeat(Repeat.row(Direction.UP, 3, 0));
        PlacementView view = new PlacementView(small(), placement);
        assertEquals(3, view.visibleBlockCount());
        for (int y = 0; y < 6; y++) {
            BlockState state = view.desiredAt(ORIGIN.above(y));
            assertEquals(y % 2 == 1, state != null && state.is(block("oak_log")), "y " + y);
        }
    }

    /** Copy by copy, block by block: a mirrored one is the first seen in a mirror along {@code axis}. */
    private static void assertMirrored(PlacementView one, PlacementView row, Direction.Axis axis) {
        long blocks = 0;
        int flipped = 0;
        BlockPos lo = one.min();
        BlockPos hi = one.max();
        for (Vec3i copy : row.copies()) {
            boolean mirrored = row.mirrored(copy);
            flipped += mirrored ? 1 : 0;
            for (BlockPos pos : BlockPos.betweenClosed(lo, hi)) {
                BlockPos from = !mirrored ? pos : axis == Direction.Axis.X ? new BlockPos(lo.getX() + hi.getX() - pos.getX(), pos.getY(), pos.getZ())
                        : new BlockPos(pos.getX(), pos.getY(), lo.getZ() + hi.getZ() - pos.getZ());
                BlockState want = one.desiredAt(from);
                want = want == null || !mirrored ? want : PlacementTransform.mirror(want, axis == Direction.Axis.X ? Mirror.FRONT_BACK : Mirror.LEFT_RIGHT);
                assertSame(want, row.desiredAt(pos.offset(copy)), copy + " " + pos);
                blocks += want != null && !want.isAir() ? 1 : 0;
            }
        }
        assertEquals(row.copies().size() / 2, flipped);
        assertEquals(blocks, row.visibleBlockCount());
        long counted = 0;
        for (int i = 0; i < row.paletteSize(); i++) {
            counted += Schematic.isAirOrIgnored(row.state(i)) ? 0 : row.paletteCounts()[i];
        }
        assertEquals(blocks, counted, "the palette's counts say the same");
    }

    @Test
    void everyOtherCopyIsMirroredAlongTheRow() {
        for (Direction way : Direction.Plane.HORIZONTAL) {
            for (Rotation rotation : Rotation.values()) {
                Placement placement = placement();
                placement.setRotation(rotation);
                placement.setMirror(Mirror.LEFT_RIGHT);
                PlacementView one = new PlacementView(small(), placement);
                placement.setRepeat(Repeat.row(way, 5, 1).mirrored(true));
                PlacementView row = new PlacementView(small(), placement);
                assertMirrored(one, row, way.getAxis());
                assertEquals(false, row.mirrored(row.copies().getFirst()), "the first stays as it is");
            }
        }
    }

    @Test
    void aMirroredGridIsAChessboard() {
        Placement placement = placement();
        PlacementView one = new PlacementView(small(), placement);
        placement.setRepeat(new Repeat(Direction.WEST, 3, 2, Direction.SOUTH, 3, 0, true));
        PlacementView grid = new PlacementView(small(), placement);
        assertMirrored(one, grid, Direction.Axis.X);
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                assertEquals((x + z) % 2 == 1, grid.mirrored(new Vec3i(-5 * x, 0, z)), x + " " + z);
            }
        }
        // Up first, then sideways: along the way that goes sideways, in the layers that show.
        placement.setLayers(1, 1);
        one = new PlacementView(small(), withoutRepeat(placement));
        placement.setRepeat(new Repeat(Direction.UP, 2, 0, Direction.NORTH, 2, 0, true));
        assertMirrored(one, new PlacementView(small(), placement), Direction.Axis.Z);
    }

    private static Placement withoutRepeat(Placement placement) {
        Placement out = placement();
        out.setLayers(placement.layerMin(), placement.layerMax());
        return out;
    }

    @Test
    void mirroredBlocksTurnTheRightWay() {
        Schematic.Builder b = new Schematic.Builder("row", SchematicFormat.SPONGE, 0, 0, 0, 3, 1, 1);
        BlockState door = block("oak_door").defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.DOOR_HINGE, net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT);
        BlockState log = block("oak_log").defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        b.set(0, 0, 0, stairs("oak_stairs"));
        b.set(1, 0, 0, door);
        b.set(2, 0, 0, log);
        Placement placement = placement();
        placement.setRepeat(Repeat.row(Direction.EAST, 2, 0).mirrored(true));
        PlacementView view = new PlacementView(b.build(), placement);
        assertSame(log, view.desiredAt(ORIGIN.east(3)), "a log along the row lies the same");
        assertEquals(net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT, view.desiredAt(ORIGIN.east(4)).getValue(BlockStateProperties.DOOR_HINGE));
        assertEquals(Direction.NORTH, view.desiredAt(ORIGIN.east(4)).getValue(BlockStateProperties.HORIZONTAL_FACING));
        BlockState stair = view.desiredAt(ORIGIN.east(5));
        assertEquals(Direction.EAST, stair.getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Half.TOP, stair.getValue(BlockStateProperties.HALF));
        assertEquals(StairsShape.INNER_RIGHT, stair.getValue(BlockStateProperties.STAIRS_SHAPE));
        assertEquals(List.of(2L, 2L, 2L), Materials.compute(view, null, null).stream().map(Materials.Entry::total).toList(), "as many of each as twice the first");
    }

    /** Both halves of a double chest still point at each other, whichever way it stands and is mirrored. */
    @Test
    void aMirroredDoubleChestStaysOne() {
        for (Mirror mirror : Mirror.values()) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                BlockState left = Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                        .setValue(BlockStateProperties.CHEST_TYPE, net.minecraft.world.level.block.state.properties.ChestType.LEFT);
                Direction other = net.minecraft.world.level.block.ChestBlock.getConnectedDirection(left);
                BlockState flipped = PlacementTransform.mirror(left, mirror);
                assertEquals(mirror.mirror(other), net.minecraft.world.level.block.ChestBlock.getConnectedDirection(flipped), mirror + " " + facing);
            }
        }
    }

    @Test
    void onlyARowThatGoesSidewaysMirrors() {
        assertEquals(false, Repeat.row(Direction.UP, 4, 0).mirrored(true).mirrored());
        assertEquals(false, Repeat.row(Direction.EAST, 1, 0).mirrored(true).mirrored(), "one has no other");
        assertNull(Repeat.row(Direction.EAST, 4, 0).mirrorAxis());
        assertEquals(Direction.Axis.Z, new Repeat(Direction.UP, 2, 0, Direction.SOUTH, 2, 0, true).mirrorAxis());
        assertEquals("5 in a row, east, 2 blocks apart, every other one mirrored", SchematicHelper.describe(Repeat.row(Direction.EAST, 5, 2).mirrored(true)));
    }

    @Test
    void copiesAreBuiltOneAfterTheOther() {
        Placement placement = placement();
        placement.setRepeat(new Repeat(Direction.DOWN, 2, 0, Direction.EAST, 2, 1));
        PlacementView view = new PlacementView(small(), placement);
        assertEquals(List.of(new BlockPos(10, 62, -20), new BlockPos(14, 62, -20), new BlockPos(10, 64, -20), new BlockPos(14, 64, -20)),
                view.boxes().stream().map(b -> new BlockPos(b.minX(), b.minY(), b.minZ())).toList(), "the lowest first");
        long cells = view.boxes().stream().mapToLong(b -> (long) b.getXSpan() * b.getYSpan() * b.getZSpan()).sum();
        assertEquals(4 * 3 * 2, cells);
    }

    @Test
    void repeatsHaveLimits() {
        assertNotNull(new Repeat(Direction.EAST, 20, 0, Direction.SOUTH, 20, 0).refusal(1, 1, 1));
        assertNotNull(Repeat.row(Direction.EAST, 100, 0).refusal(100, 100, 100));
        assertNull(Repeat.row(Direction.EAST, 100, 0).refusal(10, 10, 10));
        assertTrue(Repeat.row(Direction.EAST, 1, 5).isNone());
        assertNull(Repeat.NONE.refusal(4000, 200, 4000), "a big schematic by itself is fine");
        assertEquals(1, new Repeat(Direction.EAST, 3, 0, Direction.WEST, 3, 0).times2(), "two ways on one axis are no grid");
    }

    // ---- saving ----

    @Test
    void savesAndLoads(@TempDir Path dir) {
        PlacementStore store = new PlacementStore(dir.resolve("placements.json"));
        Placement placement = placement();
        placement.setSwaps(Swaps.NONE.with(Map.of(block("oak_planks"), block("spruce_planks"))));
        placement.setRepeat(new Repeat(Direction.WEST, 3, 1, Direction.UP, 2, 0));
        store.add(placement);
        store.save();
        PlacementStore again = new PlacementStore(store.file());
        again.load();
        Placement read = again.byId(placement.id());
        assertNotNull(read);
        assertEquals(placement.swaps(), read.swaps());
        assertEquals(placement.repeat(), read.repeat());
        assertEquals(false, Repeat.row(Direction.EAST, 3, 1).toJson().has("mirror"), "written as before without it");
        Repeat mirrored = new Repeat(Direction.WEST, 3, 1, Direction.UP, 2, 0, true);
        assertEquals(mirrored, Repeat.fromJson(mirrored.toJson()));
        assertEquals(0, read.revision());
    }

    @Test
    void oldPlacementsLoadUnchanged(@TempDir Path dir) throws Exception {
        String old = "{\"id\":\"00000000-0000-0001-0000-000000000002\",\"file\":\"castle.schem\",\"world\":\"local:A|minecraft:overworld\","
                + "\"origin\":[1,2,3],\"rotation\":\"clockwise_90\",\"mirror\":\"left_right\",\"layerMin\":2,\"layerMax\":7}";
        Path file = dir.resolve("placements.json");
        Files.writeString(file, "{\"version\":1,\"preview\":true,\"ghosts\":true,\"active\":{},\"placements\":[" + old + "]}");
        PlacementStore store = new PlacementStore(file);
        store.load();
        Placement placement = store.all().getFirst();
        assertTrue(placement.swaps().isEmpty());
        assertSame(Repeat.NONE, placement.repeat());
        assertEquals(JsonParser.parseString(old), placement.toJson(), "and is written as before");
    }

    @Test
    void unknownBlocksDropOnlyTheirOwnSwap() {
        JsonObject json = JsonParser.parseString("{\"minecraft:oak_planks\":\"minecraft:gone_planks\",\"mod:x\":\"minecraft:stone\","
                + "\"minecraft:stone\":\"minecraft:andesite\"}").getAsJsonObject();
        assertEquals(Map.of(block("stone"), block("andesite")), Swaps.fromJson(json).blocks());
        assertSame(Repeat.NONE, Repeat.fromJson(JsonParser.parseString("{\"way\":\"sideways\",\"times\":4}").getAsJsonObject()));
    }
}
