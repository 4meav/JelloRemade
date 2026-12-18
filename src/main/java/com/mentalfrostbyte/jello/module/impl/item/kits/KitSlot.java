package com.mentalfrostbyte.jello.module.impl.item.kits;

/**
 * One slot of a kit: the item ({@link KitItems#key}), how many, and whether it must sit in exactly this slot (the blue
 * dot on the board) or only has to be somewhere in the inventory.
 */
public record KitSlot(String key, int count, boolean locked) {
    public KitSlot withLocked(boolean locked) {
        return new KitSlot(this.key, this.count, locked);
    }
}
