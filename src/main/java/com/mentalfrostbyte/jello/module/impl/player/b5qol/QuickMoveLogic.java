package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Quick Move's choices over a screen's slots, by menu slot index. A slot is on side 0 (the container, or the main
 * inventory when there is no container) or side 1 (your inventory, or the hotbar), or -1 when Quick Move leaves it
 * alone (armour, crafting results). Pure, for the tests.
 */
public final class QuickMoveLogic {
    /** {@code key} groups stacks that merge; null for an empty slot. */
    public record SlotInfo(int side, @Nullable String key, int count, int max) {
        boolean isEmpty() {
            return this.key == null || this.count <= 0;
        }
    }

    private QuickMoveLogic() {
    }

    /** Where one item from {@code from} goes: a stack of the same kind with room on the other side, else an empty slot there. */
    public static int targetForOne(List<SlotInfo> slots, int from) {
        SlotInfo source = slots.get(from);
        if (source.side() < 0 || source.isEmpty()) {
            return -1;
        }
        int empty = -1;
        for (int i = 0; i < slots.size(); i++) {
            SlotInfo slot = slots.get(i);
            if (i == from || slot.side() < 0 || slot.side() == source.side()) {
                continue;
            }
            if (!slot.isEmpty() && slot.key().equals(source.key()) && slot.count() < slot.max()) {
                return i;
            }
            if (slot.isEmpty() && empty < 0) {
                empty = i;
            }
        }
        return empty;
    }

    /** Where one more item for {@code into} comes from: the last stack of the same kind on the other side. */
    public static int sourceForOne(List<SlotInfo> slots, int into) {
        SlotInfo target = slots.get(into);
        if (target.side() < 0 || target.isEmpty() || target.count() >= target.max()) {
            return -1;
        }
        for (int i = slots.size() - 1; i >= 0; i--) {
            SlotInfo slot = slots.get(i);
            if (i != into && slot.side() >= 0 && slot.side() != target.side() && !slot.isEmpty() && slot.key().equals(target.key())) {
                return i;
            }
        }
        return -1;
    }

    /** Every slot on {@code from}'s side that holds the same kind, {@code from} first. */
    public static List<Integer> sameKind(List<SlotInfo> slots, int from) {
        SlotInfo source = slots.get(from);
        List<Integer> out = new ArrayList<>();
        if (source.side() < 0 || source.isEmpty()) {
            return out;
        }
        out.add(from);
        for (int i = 0; i < slots.size(); i++) {
            SlotInfo slot = slots.get(i);
            if (i != from && slot.side() == source.side() && !slot.isEmpty() && slot.key().equals(source.key())) {
                out.add(i);
            }
        }
        return out;
    }
}
