package com.mentalfrostbyte.jello.ai.farm;

import com.mentalfrostbyte.jello.ai.farm.FarmBag.Slot;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A nearly full bag doesn't end a farm while the next crop still goes in. */
class FarmBagTest {
    private static Set<Item> WHEAT;

    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
        WHEAT = Set.of(Items.WHEAT, Items.WHEAT_SEEDS); // not before the registries are there
    }

    private static List<Slot> bag(int free, Slot... slots) {
        List<Slot> out = new ArrayList<>(List.of(slots));
        for (int i = 0; i < free; i++) {
            out.add(new Slot(Items.AIR, 64));
        }
        while (out.size() < 36) {
            out.add(new Slot(Items.DIRT, 0));
        }
        return out;
    }

    @Test
    void aStackWithRoomNeedsNoFreeSlot() {
        assertTrue(FarmBag.fits(bag(0, new Slot(Items.WHEAT, 40), new Slot(Items.WHEAT_SEEDS, 20)), WHEAT));
        assertTrue(FarmBag.fits(bag(1, new Slot(Items.WHEAT_SEEDS, 20)), WHEAT), "the wheat takes the free slot");
        assertFalse(FarmBag.fits(bag(0, new Slot(Items.WHEAT_SEEDS, 20)), WHEAT));
        assertFalse(FarmBag.fits(bag(1), WHEAT), "two kinds, one slot");
        assertTrue(FarmBag.fits(bag(2), WHEAT));
        assertFalse(FarmBag.fits(bag(0, new Slot(Items.CARROT, 3)), Set.of(Items.CARROT)), "a crop can drop more than that");
    }

    @Test
    void aDropGoesInWithRoomForOne() {
        assertTrue(FarmBag.takes(bag(0, new Slot(Items.CARROT, 1)), Items.CARROT));
        assertFalse(FarmBag.takes(bag(0, new Slot(Items.CARROT, 0)), Items.CARROT));
        assertTrue(FarmBag.takes(bag(1), Items.POISONOUS_POTATO));
    }

    @Test
    void goesToTheChestEarlyOnlyWhenThatEmptiesSlots() {
        assertTrue(FarmBag.worthATrip(bag(1), 2));
        assertFalse(FarmBag.worthATrip(bag(1), 1), "one stack: cut on while it fits");
        assertFalse(FarmBag.worthATrip(bag(2), 5));
        assertFalse(FarmBag.worthATrip(bag(0), 0), "only seeds it keeps");
    }
}
