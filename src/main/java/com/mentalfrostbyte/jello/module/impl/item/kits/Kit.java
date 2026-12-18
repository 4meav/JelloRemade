package com.mentalfrostbyte.jello.module.impl.item.kits;

import org.jspecify.annotations.Nullable;

/** A saved inventory layout: a name and 41 slots (inventory indices, see {@link KitPlanner}), empty ones null. */
public final class Kit {
    private String name;
    private final @Nullable KitSlot[] slots;

    public Kit(String name, @Nullable KitSlot[] slots) {
        this.name = name;
        this.slots = slots.length == KitPlanner.SLOTS ? slots.clone() : java.util.Arrays.copyOf(slots, KitPlanner.SLOTS);
    }

    public String name() {
        return this.name;
    }

    public void rename(String name) {
        this.name = name;
    }

    public @Nullable KitSlot[] slots() {
        return this.slots.clone();
    }

    public @Nullable KitSlot slot(int index) {
        return this.slots[index];
    }

    /** Locks or frees one slot; an empty slot stays empty. */
    public void toggleLock(int index) {
        KitSlot slot = this.slots[index];
        if (slot != null) {
            this.slots[index] = slot.withLocked(!slot.locked());
        }
    }

    /**
     * Saves {@code inventory} into this kit. A slot keeps its lock when it held the same item before; new items in the
     * hotbar, armour and off hand start locked (where a layout matters most), the main inventory unlocked.
     */
    public void saveFrom(KitPlanner.@Nullable Stack[] inventory) {
        for (int i = 0; i < KitPlanner.SLOTS; i++) {
            KitPlanner.Stack stack = inventory[i];
            KitSlot before = this.slots[i];
            if (stack == null) {
                this.slots[i] = null;
            } else {
                boolean locked = before != null && before.key().equals(stack.key()) ? before.locked() : i < 9 || i >= 36;
                this.slots[i] = new KitSlot(stack.key(), stack.count(), locked);
            }
        }
    }

    public boolean isEmpty() {
        for (KitSlot slot : this.slots) {
            if (slot != null) {
                return false;
            }
        }
        return true;
    }
}
