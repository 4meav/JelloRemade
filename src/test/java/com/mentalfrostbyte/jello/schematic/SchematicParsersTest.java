package com.mentalfrostbyte.jello.schematic;

import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Parsers for every format, from NBT built here the way each tool writes it. */
class SchematicParsersTest {
    private static int current;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        current = SharedConstants.getCurrentVersion().dataVersion().version();
    }

    // ---- Litematica ----

    /** LitematicaBitArray.setAt: entries packed back to back, straddling longs. */
    private static long[] pack(int[] values, int bits) {
        long[] data = new long[(int) (((long) values.length * bits + 63) / 64)];
        for (int i = 0; i < values.length; i++) {
            long start = (long) i * bits;
            int cell = (int) (start >> 6);
            int bit = (int) (start & 63);
            data[cell] |= (long) values[i] << bit;
            if (bit + bits > 64) {
                data[cell + 1] |= (long) values[i] >>> (64 - bit);
            }
        }
        return data;
    }

    private static CompoundTag region(int px, int py, int pz, int sx, int sy, int sz, List<BlockState> palette, int[] values) {
        CompoundTag region = new CompoundTag();
        CompoundTag position = new CompoundTag();
        position.putInt("x", px);
        position.putInt("y", py);
        position.putInt("z", pz);
        CompoundTag size = new CompoundTag();
        size.putInt("x", sx);
        size.putInt("y", sy);
        size.putInt("z", sz);
        region.put("Position", position);
        region.put("Size", size);
        ListTag paletteTag = new ListTag();
        for (BlockState state : palette) {
            paletteTag.add(NbtUtils.writeBlockState(state));
        }
        region.put("BlockStatePalette", paletteTag);
        int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
        region.putLongArray("BlockStates", pack(values, bits));
        return region;
    }

    private static CompoundTag litematic(CompoundTag regions) {
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 6);
        root.putInt("MinecraftDataVersion", current);
        CompoundTag metadata = new CompoundTag();
        metadata.putString("Name", "Test");
        metadata.putString("Author", "Me");
        root.put("Metadata", metadata);
        root.put("Regions", regions);
        return root;
    }

    @Test
    void litematicEntriesSpanLongs() {
        List<BlockState> palette = List.of(Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.DIRT.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(), Blocks.GLASS.defaultBlockState());
        int[] values = new int[10 * 3 * 2];
        for (int i = 0; i < values.length; i++) {
            values[i] = i % 5;
        }
        CompoundTag regions = new CompoundTag();
        regions.put("main", region(0, 0, 0, 10, 3, 2, palette, values));
        Schematic schematic = SchematicLoader.parse(litematic(regions), "fallback");
        assertEquals("Test", schematic.name());
        assertEquals("Me", schematic.author());
        assertEquals(SchematicFormat.LITEMATIC, schematic.format());
        for (int y = 0; y < 3; y++) {
            for (int z = 0; z < 2; z++) {
                for (int x = 0; x < 10; x++) {
                    int index = (y * 2 + z) * 10 + x;
                    assertSame(palette.get(index % 5), schematic.get(x, y, z), "at " + x + "," + y + "," + z);
                }
            }
        }
        assertEquals(48, schematic.blockCount());
    }

    @Test
    void litematicMergesRegionsWithNegativeSizes() {
        CompoundTag regions = new CompoundTag();
        regions.put("a", region(0, 0, 0, 2, 1, 1, List.of(Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState()), new int[]{1, 0}));
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        // Size -2 from x = -1: cells x = -2 and -1.
        regions.put("b", region(-1, 0, 0, -2, 1, 1, List.of(Blocks.AIR.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState(), stairs), new int[]{1, 2}));
        Schematic schematic = SchematicLoader.parse(litematic(regions), "fallback");
        assertEquals(-2, schematic.minX());
        assertEquals(4, schematic.sizeX());
        assertEquals(2, schematic.regionCount());
        assertSame(Blocks.OAK_PLANKS.defaultBlockState(), schematic.get(-2, 0, 0));
        assertSame(stairs, schematic.get(-1, 0, 0));
        assertSame(Blocks.STONE.defaultBlockState(), schematic.get(0, 0, 0));
        assertTrue(schematic.get(1, 0, 0).isAir());
        assertEquals(3, schematic.blockCount());
    }

    @Test
    void litematicRejectsTruncatedData() {
        CompoundTag regions = new CompoundTag();
        CompoundTag region = region(0, 0, 0, 40, 1, 1, List.of(Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState()), new int[40]);
        region.putLongArray("BlockStates", new long[1]);
        regions.put("r", region);
        assertThrows(SchematicException.class, () -> SchematicLoader.parse(litematic(regions), "x"));
    }

    // ---- Sponge ----

    private static byte[] varints(int... values) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int value : values) {
            while ((value & ~0x7F) != 0) {
                out.write(value & 0x7F | 0x80);
                value >>>= 7;
            }
            out.write(value);
        }
        return out.toByteArray();
    }

    @Test
    void spongeV2FixesOldNamesAndReadsMultiByteVarints() {
        CompoundTag palette = new CompoundTag();
        palette.putInt("minecraft:air", 0);
        palette.putInt("minecraft:grass", 1);
        palette.putInt("minecraft:grass_path", 2);
        // Filler entries so one id needs a two-byte varint.
        String[] instruments = {"harp", "basedrum", "snare", "hat", "bass", "flute"};
        int next = 3;
        for (String instrument : instruments) {
            for (int note = 0; note < 25; note++) {
                palette.putInt("minecraft:note_block[instrument=" + instrument + ",note=" + note + ",powered=false]", next++);
            }
        }
        palette.putInt("minecraft:oak_stairs[facing=west,half=top,shape=straight,waterlogged=false]", 200);
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 2);
        root.putInt("DataVersion", 1976);
        root.putShort("Width", (short) 2);
        root.putShort("Height", (short) 1);
        root.putShort("Length", (short) 2);
        root.put("Palette", palette);
        root.putByteArray("BlockData", varints(1, 2, 200, 0));
        Schematic schematic = SchematicLoader.parse(root, "old house");
        assertEquals(SchematicFormat.SPONGE, schematic.format());
        assertEquals("old house", schematic.name());
        assertSame(Blocks.SHORT_GRASS.defaultBlockState(), schematic.get(0, 0, 0));
        assertSame(Blocks.DIRT_PATH.defaultBlockState(), schematic.get(1, 0, 0));
        BlockState stairs = schematic.get(0, 0, 1);
        assertSame(Blocks.OAK_STAIRS, stairs.getBlock());
        assertEquals(Direction.WEST, stairs.getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Half.TOP, stairs.getValue(BlockStateProperties.HALF));
        assertTrue(schematic.get(1, 0, 1).isAir());
    }

    @Test
    void spongeV3NestsUnderSchematicAndUsesXzyOrder() {
        CompoundTag palette = new CompoundTag();
        palette.putInt("minecraft:air", 0);
        palette.putInt("minecraft:stone", 1);
        palette.putInt("minecraft:oak_log[axis=x]", 2);
        CompoundTag blocks = new CompoundTag();
        blocks.put("Palette", palette);
        // Width 3, Length 1, Height 2: index = x + z * 3 + y * 3.
        blocks.putByteArray("Data", varints(1, 0, 2, 2, 1, 0));
        CompoundTag body = new CompoundTag();
        body.putInt("Version", 3);
        body.putInt("DataVersion", current);
        body.putShort("Width", (short) 3);
        body.putShort("Height", (short) 2);
        body.putShort("Length", (short) 1);
        body.put("Blocks", blocks);
        CompoundTag root = new CompoundTag();
        root.put("Schematic", body);
        Schematic schematic = SchematicLoader.parse(root, "v3");
        assertEquals(3, schematic.sizeX());
        assertEquals(2, schematic.sizeY());
        assertSame(Blocks.STONE.defaultBlockState(), schematic.get(0, 0, 0));
        assertSame(Direction.Axis.X, schematic.get(2, 0, 0).getValue(BlockStateProperties.AXIS));
        assertSame(Blocks.OAK_LOG, schematic.get(0, 1, 0).getBlock());
        assertSame(Blocks.STONE.defaultBlockState(), schematic.get(1, 1, 0));
        assertEquals(4, schematic.blockCount());
    }

    @Test
    void spongeLargeDimensionsAreUnsigned() {
        CompoundTag palette = new CompoundTag();
        palette.putInt("minecraft:air", 0);
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 2);
        root.putShort("Width", (short) 40000);
        root.putShort("Height", (short) 1);
        root.putShort("Length", (short) 1);
        root.put("Palette", palette);
        root.putByteArray("BlockData", new byte[40000]);
        assertEquals(40000, SchematicLoader.parse(root, "wide").sizeX());
    }

    // ---- Structure ----

    private static ListTag ints(int... values) {
        ListTag list = new ListTag();
        for (int value : values) {
            list.add(IntTag.valueOf(value));
        }
        return list;
    }

    @Test
    void structureLeavesUnlistedCellsAsVoid() {
        CompoundTag root = new CompoundTag();
        root.putInt("DataVersion", current);
        root.put("size", ints(2, 1, 2));
        ListTag palette = new ListTag();
        palette.add(NbtUtils.writeBlockState(Blocks.STONE.defaultBlockState()));
        palette.add(NbtUtils.writeBlockState(Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X)));
        palette.add(NbtUtils.writeBlockState(Blocks.AIR.defaultBlockState()));
        root.put("palette", palette);
        ListTag blocks = new ListTag();
        for (int[] entry : new int[][]{{0, 0, 0, 0}, {1, 0, 0, 1}, {0, 0, 1, 2}}) {
            CompoundTag block = new CompoundTag();
            block.put("pos", ints(entry[0], entry[1], entry[2]));
            block.putInt("state", entry[3]);
            blocks.add(block);
        }
        root.put("blocks", blocks);
        root.put("entities", new ListTag());
        Schematic schematic = SchematicLoader.parse(root, "structure");
        assertEquals(SchematicFormat.STRUCTURE, schematic.format());
        assertSame(Blocks.STONE.defaultBlockState(), schematic.get(0, 0, 0));
        assertSame(Direction.Axis.X, schematic.get(1, 0, 0).getValue(BlockStateProperties.AXIS));
        assertTrue(schematic.get(0, 0, 1).isAir());
        assertTrue(Schematic.isIgnored(schematic.get(1, 0, 1)));
        assertEquals(2, schematic.blockCount());
    }

    @Test
    void structureFromOldVersionIsUpgraded() {
        CompoundTag root = new CompoundTag();
        root.putInt("DataVersion", 1976);
        root.put("size", ints(1, 1, 1));
        ListTag palette = new ListTag();
        CompoundTag grass = new CompoundTag();
        grass.putString("Name", "minecraft:grass");
        palette.add(grass);
        root.put("palette", palette);
        ListTag blocks = new ListTag();
        CompoundTag block = new CompoundTag();
        block.put("pos", ints(0, 0, 0));
        block.putInt("state", 0);
        blocks.add(block);
        root.put("blocks", blocks);
        root.put("entities", new ListTag());
        assertSame(Blocks.SHORT_GRASS.defaultBlockState(), SchematicLoader.parse(root, "old").get(0, 0, 0));
    }

    // ---- MCEdit ----

    @Test
    void legacyIdsAndMetadataAreFlattened() {
        CompoundTag root = new CompoundTag();
        root.putShort("Width", (short) 5);
        root.putShort("Height", (short) 1);
        root.putShort("Length", (short) 1);
        root.putString("Materials", "Alpha");
        root.putByteArray("Blocks", new byte[]{1, 17, 53, 35, 0});
        root.putByteArray("Data", new byte[]{0, 4, 2, 14, 0});
        Schematic schematic = SchematicLoader.parse(root, "legacy");
        assertEquals(SchematicFormat.MCEDIT, schematic.format());
        assertSame(Blocks.STONE.defaultBlockState(), schematic.get(0, 0, 0));
        BlockState log = schematic.get(1, 0, 0);
        assertSame(Blocks.OAK_LOG, log.getBlock());
        assertEquals(Direction.Axis.X, log.getValue(BlockStateProperties.AXIS));
        BlockState stairs = schematic.get(2, 0, 0);
        assertSame(Blocks.OAK_STAIRS, stairs.getBlock());
        assertEquals(Direction.SOUTH, stairs.getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Half.BOTTOM, stairs.getValue(BlockStateProperties.HALF));
        assertSame(Blocks.WOOL.red().defaultBlockState(), schematic.get(3, 0, 0));
        assertTrue(schematic.get(4, 0, 0).isAir());
    }

    // ---- Loader ----

    @Test
    void loaderReadsGzipAndPlainFiles(@TempDir Path dir) throws IOException {
        CompoundTag palette = new CompoundTag();
        palette.putInt("minecraft:stone", 0);
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 2);
        root.putInt("DataVersion", current);
        root.putShort("Width", (short) 1);
        root.putShort("Height", (short) 1);
        root.putShort("Length", (short) 1);
        root.put("Palette", palette);
        root.putByteArray("BlockData", new byte[]{0});

        Path gzip = dir.resolve("tower.schem");
        NbtIo.writeCompressed(root, gzip);
        assertSame(Blocks.STONE.defaultBlockState(), SchematicLoader.load(gzip).get(0, 0, 0));
        assertEquals("tower", SchematicLoader.load(gzip).name());

        Path plain = dir.resolve("plain.schematic");
        NbtIo.write(root, plain);
        Schematic schematic = SchematicLoader.load(plain);
        assertEquals(SchematicFormat.SPONGE, schematic.format());
        assertEquals(1, schematic.blockCount());
    }

    @Test
    void loaderRejectsUnknownContent() {
        CompoundTag root = new CompoundTag();
        root.putString("hello", "world");
        assertThrows(SchematicException.class, () -> SchematicLoader.parse(root, "x"));
    }

    @Test
    void packedVolumeGrowsItsBitWidth() {
        PackedVolume volume = new PackedVolume(100, 2);
        volume.set(3, 3);
        volume.set(99, 1000);
        volume.set(50, 70000);
        assertEquals(3, volume.get(3));
        assertEquals(1000, volume.get(99));
        assertEquals(70000, volume.get(50));
        assertEquals(0, volume.get(0));
    }
}
