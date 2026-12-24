package com.mentalfrostbyte.jello.ai.storage;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The room, the rules and what to keep, on disk; and what a sign says. */
class StorageStoreTest {
    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    @Test
    void comesBackAsItWas(@TempDir Path folder) {
        Path file = folder.resolve("sp_World.json");
        StorageStore store = StorageStore.load(file);
        assertNull(store.room("minecraft:overworld"));
        assertFalse(store.restockFirst(), "off until switched on");
        StorageRoom room = StorageRoom.of("Cellar", new BlockPos(10, 70, -5), new BlockPos(-3, 60, 8)).leaveOut(new BlockPos(1, 64, 1), true)
                .rule("ores", new BlockPos(2, 64, 2));
        store.setRoom("minecraft:overworld", room);
        store.setRoom("minecraft:the_nether", StorageRoom.of("Hut", BlockPos.ZERO, new BlockPos(4, 4, 4)));
        store.setKeep("minecraft:torch", 64);
        store.setKeep("minecraft:cooked_beef", 32);
        store.setKeep("minecraft:bread", 5);
        store.setKeep("minecraft:bread", 0);
        store.setRestockFirst(true);

        StorageStore again = StorageStore.load(file);
        assertEquals(room, again.room("minecraft:overworld"));
        assertEquals(new BlockPos(-3, 60, -5), room.min());
        assertEquals("Hut", again.room("minecraft:the_nether").name());
        assertEquals(List.of("minecraft:torch", "minecraft:cooked_beef"), List.copyOf(again.keep().keySet()));
        assertEquals(32, again.keep().get("minecraft:cooked_beef"));
        assertTrue(again.restockFirst());
        again.setRoom("minecraft:the_nether", null);
        assertNull(StorageStore.load(file).room("minecraft:the_nether"));
    }

    @Test
    void switchesStartAsTheyShouldAndComeBack(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("w.json");
        StorageStore store = StorageStore.load(file);
        assertEquals(Set.of(StorageSwitch.FRAMES, StorageSwitch.SIGNS, StorageSwitch.TIDY), store.switches(), "all restocking is off at first");
        store.set(StorageSwitch.RESTOCK_DURING, true);
        store.set(StorageSwitch.SIGNS, false);
        assertEquals(Set.of(StorageSwitch.FRAMES, StorageSwitch.TIDY, StorageSwitch.RESTOCK_DURING), StorageStore.load(file).switches());
        Files.writeString(file, "{\"rooms\": {}, \"keep\": {}, \"restock_first\": true}");
        assertEquals(Set.of(StorageSwitch.FRAMES, StorageSwitch.SIGNS, StorageSwitch.TIDY, StorageSwitch.RESTOCK_FIRST),
                StorageStore.load(file).switches(), "a file from before the others");
    }

    @Test
    void howFarARoomIs() {
        StorageRoom room = StorageRoom.of("A", new BlockPos(0, 60, 0), new BlockPos(9, 69, 9));
        assertEquals(0, room.distance(5.5, 65, 9.9));
        assertEquals(5, room.distance(13, 65, 14), 0.001, "3 and 4 past the last block");
        assertEquals(20, room.distance(5, 40, 5), 0.001);
    }

    @Test
    void whatAStoppedSortLeftIsOnlyWhatIsOnTopOfThePlayersOwn() {
        assertEquals(64, Leftover.still(64, 10, 74));
        assertEquals(20, Leftover.still(64, 10, 30), "some were used");
        assertEquals(0, Leftover.still(64, 10, 10), "put away by hand");
        assertEquals(64, Leftover.still(64, 10, 200));
        assertEquals(0, Leftover.still(64, 10, 0));
    }

    @Test
    void aBrokenFileIsEmpty(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("x.json");
        Files.writeString(file, "{\"rooms\": 3, \"keep\": {\"a\": \"b\"}");
        assertEquals(Map.of(), StorageStore.load(file).keep());
    }

    @Test
    void aSignNamesItemsAndGroups() {
        assertEquals(Set.of("ores"), StorageScan.words(List.of("", "Ores", "", "")));
        assertEquals(Set.of("mobs"), StorageScan.words(List.of("Mob", "drops", "", "")));
        assertEquals(Set.of("minecraft:cobblestone", "food"), StorageScan.words(List.of("Cobblestone", "Food", "", "")));
        assertEquals(Set.of("wood", "minecraft:torch"), StorageScan.words(List.of("wood, torches", "", "", "")));
        assertEquals(Set.of(), StorageScan.words(List.of("Pranks", "keep out", "", "")));
    }
}
