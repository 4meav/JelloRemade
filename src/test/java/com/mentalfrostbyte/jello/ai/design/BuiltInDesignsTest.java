package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.ai.design.BuiltInDesigns.Kind;
import com.mentalfrostbyte.jello.ai.design.BuiltInDesigns.Spec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.mentalfrostbyte.jello.ai.design.DesignExpanderTest.at;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Designs without a model: the words, and that what comes out stands. */
class BuiltInDesignsTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    private static Spec read(String words) {
        try {
            return BuiltInDesigns.read(words);
        } catch (BuiltInDesigns.Unreadable e) {
            throw new AssertionError(words + ": " + e.getMessage());
        }
    }

    private static Spec change(Spec spec, String words) {
        try {
            return BuiltInDesigns.change(spec, words);
        } catch (BuiltInDesigns.Unreadable e) {
            throw new AssertionError(words + ": " + e.getMessage());
        }
    }

    private static DesignExpander.Result built(Spec spec) {
        DesignExpander.Result r = DesignExpander.expand(BuiltInDesigns.design(spec), false);
        assertNotNull(r.schematic(), () -> spec + ": " + r.problems());
        return r;
    }

    private static void size(String words, Kind kind, int w, int d, int h, String material) {
        Spec s = read(words);
        assertEquals(List.of(kind, w, d, h, material), List.of(s.kind(), s.width(), s.depth(), s.height(), s.material()), words);
        built(s);
    }

    @Test
    void wordsNumbersAndMaterials() {
        assertAll(
                () -> size("a small oak cabin with a porch", Kind.CABIN, 7, 5, 3, "oak_planks"),
                () -> size("house", Kind.HOUSE, 11, 9, 5, "oak_planks"),
                () -> size("a big dark oak house with windows", Kind.HOUSE, 15, 12, 7, "dark_oak_planks"),
                () -> size("spruce cabin 9 by 11", Kind.CABIN, 9, 11, 4, "spruce_planks"),
                () -> size("a tower twelve blocks high out of cobble", Kind.TOWER, 5, 5, 12, "cobblestone"),
                () -> size("a tower 7x7x20 of deepslate bricks", Kind.TOWER, 7, 7, 20, "deepslate_bricks"),
                () -> size("a stone brick wall 20 long and 5 high", Kind.WALL, 20, 1, 5, "stone_bricks"),
                () -> size("a wall 10 by 4", Kind.WALL, 10, 1, 4, "stone_bricks"),
                () -> size("birch bridge 20 long, 4 wide", Kind.BRIDGE, 4, 20, 1, "birch_planks"),
                () -> size("an animal pen 8 x 6", Kind.PEN, 8, 6, 1, "oak_planks"),
                () -> size("a quartz platform 12 by 12", Kind.PLATFORM, 12, 12, 1, "quartz_block"));
        assertTrue(read("a small oak cabin with a porch").porch());
        assertEquals("spruce_planks", read("an oak cabin with a spruce roof").roof());
        assertEquals("flat", read("a stone house with a flat roof").shape());
    }

    @Test
    void everyKindInEveryWoodAndStoneStands() {
        for (String kind : List.of("cabin", "house with a porch", "house with a flat roof and porch", "cabin with a pointed roof", "tower", "wall", "bridge", "pen", "platform")) {
            for (String of : List.of("oak", "spruce", "birch", "jungle", "acacia", "dark oak", "mangrove", "cherry", "pale oak", "crimson", "warped",
                    "bamboo", "cobblestone", "stone brick", "brick", "sandstone", "stone")) {
                if (kind.equals("pen") && of.equals("stone")) {
                    continue; // there is no stone wall block
                }
                built(read(of + " " + kind));
            }
        }
        for (int w = 5; w <= 14; w++) {
            for (int d = 5; d <= 12; d++) {
                built(read("cabin with a porch " + w + " by " + d));
                built(read("tower " + w + " by " + d));
            }
        }
    }

    @Test
    void theCabinFacesSouthWithARoofAndADoorYouReach() {
        DesignExpander.Result r = built(read("a small oak cabin with a porch"));
        assertEquals(DoorBlock.class, at(r, 3, 1, 4).getBlock().getClass());
        assertEquals(Direction.NORTH, at(r, 3, 1, 4).getValue(DoorBlock.FACING));
        assertTrue(at(r, 3, 2, 4).is(Blocks.OAK_DOOR));
        assertTrue(at(r, 3, 0, 8).is(Blocks.OAK_STAIRS), "a step up to the porch");
        assertTrue(at(r, 3, 1, 7).isAir() || at(r, 3, 1, 7).is(Blocks.STRUCTURE_VOID), "the way in is open");
        assertTrue(at(r, 0, 1, 7).is(Blocks.OAK_FENCE));
        assertTrue(at(r, 0, 2, 0).is(Blocks.OAK_LOG));
        assertTrue(at(r, 3, 1, 2).isAir(), "a room inside");
    }

    @Test
    void theTowerCanBeClimbed() {
        DesignExpander.Result r = built(read("tower 10 high"));
        for (int y = 1; y <= 11; y++) {
            assertTrue(at(r, 2, y, 1).getBlock() instanceof LadderBlock, "y " + y);
            assertEquals(Direction.SOUTH, at(r, 2, y, 1).getValue(LadderBlock.FACING));
        }
    }

    @Test
    void thePenHasAGateAndNoOverhead() {
        DesignExpander.Result r = built(read("pen 7 by 7"));
        assertTrue(at(r, 3, 0, 6).getBlock() instanceof FenceGateBlock);
        assertEquals(1, r.schematic().sizeY());
    }

    @Test
    void changes() {
        Spec cabin = read("a small oak cabin");
        assertEquals(5, change(cabin, "make it taller").height());
        assertEquals("spruce_planks", change(cabin, "use spruce").material());
        assertTrue(change(cabin, "add a porch").porch());
        assertEquals(6, change(cabin, "make it 6 high").height());
        assertEquals("hip", change(cabin, "make the cabin have a pointed roof".replace("have", "with")).shape());
        assertTrue(change(cabin, "bigger").width() > cabin.width());
        assertEquals(cabin.width() + 3, change(cabin, "3 blocks wider").width());
        Spec both = change(cabin, "make it taller and use dark oak");
        assertEquals(List.of(5, "dark_oak_planks"), List.of(both.height(), both.material()));
        assertEquals("cobblestone", change(cabin, "with a cobblestone roof").roof());
        built(both);
        assertThrows(BuiltInDesigns.Unreadable.class, () -> BuiltInDesigns.change(cabin, "make it oak"), "nothing changes");
        assertThrows(BuiltInDesigns.Unreadable.class, () -> BuiltInDesigns.change(cabin, "add a swimming pool"));
    }

    @Test
    void whatItCantDoItSays() {
        for (String words : List.of("a dragon", "a castle", "a cabin with a chimney", "a tower with a porch", "cabin 200 by 200", "cabin 3 by 3",
                "an oak and stone house", "a tower 48 high", "a slime pen", "")) {
            BuiltInDesigns.Unreadable e = assertThrows(BuiltInDesigns.Unreadable.class, () -> BuiltInDesigns.read(words), words);
            assertTrue(e.getMessage().length() > 10, words);
        }
        assertTrue(assertThrows(BuiltInDesigns.Unreadable.class, () -> BuiltInDesigns.read("a castle")).getMessage().contains("cabin"));
    }
}
