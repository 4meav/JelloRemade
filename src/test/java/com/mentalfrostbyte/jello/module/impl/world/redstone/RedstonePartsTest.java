package com.mentalfrostbyte.jello.module.impl.world.redstone;

import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RedstonePartsTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static BlockState dust(int power) {
        return Blocks.REDSTONE_WIRE.defaultBlockState().setValue(RedstoneWireBlock.POWER, power);
    }

    @Test
    void dustShowsItsStrength() {
        RedstoneParts.Label label = RedstoneParts.label(dust(13), null);
        assertEquals(RedstoneParts.Kind.DUST, label.kind());
        assertEquals("13", label.main());
        assertNull(label.sub());
        assertEquals(13, label.strength());
        assertArrayEquals(new String[]{"Redstone dust", " · strength 13"}, RedstoneParts.line(label));
    }

    @Test
    void repeatersShowRedstoneTicksAndSeconds() {
        BlockState three = Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.DELAY, 3);
        RedstoneParts.Label label = RedstoneParts.label(three, null);
        assertEquals("3 ticks", label.main());
        assertEquals("0.3 s", label.sub());
        assertArrayEquals(new String[]{"Repeater", " · 3 ticks · 0.3 s"}, RedstoneParts.line(label));

        RedstoneParts.Label one = RedstoneParts.label(Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.DELAY, 1), null);
        assertEquals("1 tick", one.main());
        assertEquals("0.1 s", one.sub());

        RedstoneParts.Label locked = RedstoneParts.label(three.setValue(RepeaterBlock.LOCKED, true), null);
        assertEquals("Locked", locked.main());
        assertNull(locked.sub());
    }

    @Test
    void comparatorsReadTheirOutputFromTheDustInFront() {
        BlockState compare = Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.EAST);
        assertEquals(Direction.WEST, RedstoneParts.comparatorOutput(compare));

        RedstoneParts.Label out = RedstoneParts.label(compare.setValue(ComparatorBlock.POWERED, true), dust(5));
        assertEquals("Compare", out.main());
        assertEquals("out 5", out.sub());

        // unlit with nothing to read: nothing comes out
        assertEquals("out 0", RedstoneParts.label(compare, Blocks.STONE.defaultBlockState()).sub());
        // lit, but the strength is not in any state the client has
        assertNull(RedstoneParts.label(compare.setValue(ComparatorBlock.POWERED, true), null).sub());

        RedstoneParts.Label subtract = RedstoneParts.label(compare.setValue(ComparatorBlock.MODE, ComparatorMode.SUBTRACT), dust(2));
        assertEquals("Subtract", subtract.main());
        assertArrayEquals(new String[]{"Comparator", " · Subtract · out 2"}, RedstoneParts.line(subtract));
    }

    @Test
    void observersPulseForOneTick() {
        RedstoneParts.Label label = RedstoneParts.label(Blocks.OBSERVER.defaultBlockState(), null);
        assertEquals("Pulse", label.main());
        assertEquals("1 tick", label.sub());
        assertArrayEquals(new String[]{"Observer", " · pulse 1 tick"}, RedstoneParts.line(label));
    }

    @Test
    void otherBlocksGetNoLabel() {
        assertNull(RedstoneParts.label(Blocks.STONE.defaultBlockState(), null));
        assertNull(RedstoneParts.label(Blocks.REDSTONE_LAMP.defaultBlockState(), null));
        assertFalse(RedstoneParts.isPart(Blocks.LEVER.defaultBlockState()));
        assertTrue(RedstoneParts.isPart(Blocks.OBSERVER.defaultBlockState()));
    }

    @Test
    void strengthColourRunsFromGreyThroughDarkToBrightRed() {
        assertEquals(0xFF8A8F98, RedstoneParts.colour(0));
        assertEquals(0xFF8E241C, RedstoneParts.colour(1));
        assertEquals(0xFFFF4A3D, RedstoneParts.colour(15));
        // the comparator row on the board
        assertEquals(0xFFAE2F25, RedstoneParts.colour(5));
        int last = 0;
        for (int s = 1; s <= 15; s++) {
            int red = RedstoneParts.colour(s) >> 16 & 0xFF;
            assertTrue(red > last, "brighter at " + s);
            last = red;
        }
    }

    @Test
    void redstoneItemsAreRedstoneAndThePartsYouBuildWith() {
        for (var item : new Item[]{Items.REDSTONE, Items.REPEATER, Items.COMPARATOR, Items.OBSERVER,
                Items.LEVER, Items.STONE_BUTTON, Items.OAK_PRESSURE_PLATE, Items.REDSTONE_TORCH, Items.REDSTONE_BLOCK,
                Items.PISTON, Items.STICKY_PISTON, Items.REDSTONE_LAMP, Items.HOPPER, Items.DROPPER, Items.TARGET}) {
            assertTrue(RedstoneParts.redstoneItem(item), item.toString());
        }
        for (var item : new Item[]{Items.STONE, Items.DIAMOND_SWORD, Items.TORCH, Items.AIR}) {
            assertFalse(RedstoneParts.redstoneItem(item), item.toString());
        }
    }
}
