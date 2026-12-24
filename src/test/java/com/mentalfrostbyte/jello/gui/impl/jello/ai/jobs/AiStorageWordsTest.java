package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.storage.StorageView;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the Storage screen says about a container, and about what is short. */
class AiStorageWordsTest {
    private static AiStorageWords.Look look(List<String> labels, Map<String, Integer> items) {
        return AiStorageWords.Look.of(labels, List.of(), items, id -> 64);
    }

    @Test
    void aContainerIsWhatFillsMostOfIt() {
        assertEquals(List.of("stone"), look(List.of(), Map.of("minecraft:cobblestone", 640, "minecraft:bread", 3)).words());
        AiStorageWords.Look mixed = look(List.of(), Map.of("minecraft:cobblestone", 64, "minecraft:bread", 3, "minecraft:oak_log", 5, "minecraft:bone", 1));
        assertEquals(List.of(), mixed.words());
        assertTrue(mixed.messy());
        assertFalse(look(List.of(), Map.of()).messy());
    }

    @Test
    void aLabelNamesItWhateverIsInIt() {
        AiStorageWords.Look ores = look(List.of("minecraft:iron_ingot", "ores"), Map.of("minecraft:cobblestone", 640, "minecraft:bread", 3, "minecraft:coal", 5));
        assertEquals(List.of("ores", "minecraft:iron_ingot"), ores.words(), "the group first");
        assertTrue(ores.messy());
        assertFalse(look(List.of("ores"), Map.of("minecraft:coal", 640, "minecraft:bread", 3, "minecraft:diamond", 5)).messy());
    }

    @Test
    void bigCountsAreShort() {
        assertEquals("812", AiStorageWords.brief(812));
        assertEquals("4.2k", AiStorageWords.brief(4215));
        assertEquals("4k", AiStorageWords.brief(4000));
        assertEquals("38k", AiStorageWords.brief(38_400));
        assertEquals("1.2M", AiStorageWords.brief(1_250_000));
    }

    @Test
    void whatIsShortAndWhere() {
        List<StorageView.Keep> keep = List.of(new StorageView.Keep("a", 64, 41, 200, 200), new StorageView.Keep("b", 32, 32, 0, 0),
                new StorageView.Keep("c", 16, 1, 14, 14), new StorageView.Keep("d", 1, 0, 0, 0), new StorageView.Keep("e", 2, 0, 5, 0));
        assertEquals("4 things are short", AiStorageWords.nowTitle(keep));
        assertEquals("1 is in Main storage, 18 m away. 1 is in another chest near by. c: only 14 there. d: in no chest Jello knows.",
                AiStorageWords.nowBody(keep, "Main storage", 18.2, id -> id));
        assertEquals("You have all of it", AiStorageWords.nowTitle(keep.subList(1, 2)));
        assertEquals("Nothing to fetch.", AiStorageWords.nowBody(keep.subList(1, 2), null, -1, id -> id));
    }
}
