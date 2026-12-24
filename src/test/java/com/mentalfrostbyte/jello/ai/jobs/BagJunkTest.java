package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/** Junk is dropped only as far as the job itself picked it up. */
class BagJunkTest {
    private static final Set<String> JUNK = Set.of("minecraft:dirt", "minecraft:gravel", "minecraft:flint");

    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    private static Inventory bag() {
        return new Inventory(null, new EntityEquipment());
    }

    /** A world's load binds the items' components; without one, the stack size and the name do. */
    private static void put(Inventory bag, int slot, Item item, int count) {
        if (!item.builtInRegistryHolder().areComponentsBound()) {
            item.builtInRegistryHolder().bindComponents(DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64)
                    .set(DataComponents.ITEM_NAME, Component.translatable(item.getDescriptionId())).build());
        }
        bag.setItem(slot, new ItemStack(item, count));
    }

    private static int[] drops(Inventory bag, Set<String> junk, Bag.Had had) {
        return Bag.droppable(bag, junk, Set.of(), had);
    }

    @Test
    void whatThePlayerCarriedStays() {
        Inventory bag = bag();
        for (int i = 0; i < 30; i++) {
            put(bag, i, Items.GRAVEL, 64);
        }
        Bag.Had had = new Bag.Had(bag);
        assertArrayEquals(new int[0], drops(bag, JUNK, had));
        put(bag, 30, Items.GRAVEL, 64);
        put(bag, 31, Items.FLINT, 5);
        assertArrayEquals(new int[]{0, 31}, drops(bag, JUNK, had), "one stack's worth of gravel, and the flint");
    }

    @Test
    void neverBelowWhatThereWas() {
        Inventory bag = bag();
        put(bag, 0, Items.GRAVEL, 10);
        Bag.Had had = new Bag.Had(bag);
        put(bag, 0, Items.GRAVEL, 64);
        assertArrayEquals(new int[0], drops(bag, JUNK, had), "10 of that stack are the player's");
        put(bag, 1, Items.GRAVEL, 20);
        assertArrayEquals(new int[]{0}, drops(bag, JUNK, had), "20 are left, 10 were there");
    }

    @Test
    void anAreaThatKeepsNothingLeavesThePlayersThings() {
        Inventory bag = bag();
        put(bag, 0, Items.BLUE_ICE, 12);
        Bag.Had had = new Bag.Had(bag);
        put(bag, 1, Items.BONE_BLOCK, 40);
        assertArrayEquals(new int[]{1}, drops(bag, null, had));
    }

    @Test
    void afterAChestTookThePlayersOwnNewOnesAreTheJobs() {
        Inventory bag = bag();
        put(bag, 0, Items.GRAVEL, 64);
        Bag.Had had = new Bag.Had(bag);
        bag.setItem(0, ItemStack.EMPTY);
        had.lower(bag);
        put(bag, 0, Items.GRAVEL, 64);
        assertArrayEquals(new int[]{0}, drops(bag, JUNK, had));
    }
}
