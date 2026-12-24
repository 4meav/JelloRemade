package com.mentalfrostbyte.jello.ai.storage;

/** What the player can switch on and off for storage, kept for each world. */
public enum StorageSwitch {
    /** Jobs fetch what is missing before they start. */
    RESTOCK_FIRST("restock_first", false),
    /** Something on the keep list ran out during a long job: it is fetched from the storage room, and the job goes on. */
    RESTOCK_DURING("restock_during", false),
    /** A restock first puts the rest of the bag in the storage room. */
    PUT_AWAY("put_away", false),
    /** An item frame on a container says what goes in it. */
    FRAMES("follow_frames", true),
    /** A sign on a container says what goes in it. */
    SIGNS("follow_signs", true),
    /** A sort also makes full stacks inside each container and puts them in order. */
    TIDY("tidy_inside", true);

    final String key;
    final boolean first;

    StorageSwitch(String key, boolean first) {
        this.key = key;
        this.first = first;
    }
}
