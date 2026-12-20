package com.mentalfrostbyte.jello.ai.farm;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Set;

/**
 * When a farm's bag is full: not by counting free slots alone, since one stack of each seed stays in the bag and the
 * next crop may still go onto a stack that is there. Pure.
 */
public final class FarmBag {
    /** A slot's item ({@link Items#AIR} when empty) and how many more of it go in. */
    public record Slot(Item item, int room) {
        boolean empty() {
            return this.item == Items.AIR;
        }
    }

    /** One crop drops up to this many of an item. */
    static final int CROP = 8;

    private FarmBag() {
    }

    public static int free(List<Slot> bag) {
        int n = 0;
        for (Slot s : bag) {
            if (s.empty()) {
                n++;
            }
        }
        return n;
    }

    /** Everything one crop drops still goes in: onto a stack with room for it, or into a free slot of its own. */
    public static boolean fits(List<Slot> bag, Set<Item> drops) {
        int slots = 0;
        for (Item drop : drops) {
            if (!room(bag, drop, CROP)) {
                slots++;
            }
        }
        return slots <= free(bag);
    }

    /** At least one more of {@code item} goes in. */
    public static boolean takes(List<Slot> bag, Item item) {
        return free(bag) > 0 || room(bag, item, 1);
    }

    /** Off to the chest before the bag is quite full: it nearly is, and the trip empties more than one slot. */
    public static boolean worthATrip(List<Slot> bag, int stacks) {
        return free(bag) <= 1 && stacks >= 2;
    }

    private static boolean room(List<Slot> bag, Item item, int count) {
        for (Slot s : bag) {
            if (s.item() == item && s.room() >= count) {
                return true;
            }
        }
        return false;
    }
}
