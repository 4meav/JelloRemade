package com.mentalfrostbyte.jello.ai.storage;

import com.mentalfrostbyte.jello.ai.storage.StoragePreview.Reason;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A plan told container by container, its time, and the order inside a container. */
class SortPlanTest {
    private static StoragePlanner.Kind kind(String id) {
        return new StoragePlanner.Kind("minecraft:" + id, "minecraft:" + id, StorageGroups.of("minecraft:" + id), 64, false);
    }

    private static StoragePlanner.Box box(Set<String> labels, Map<String, Integer> holds) {
        return new StoragePlanner.Box(27, false, labels, holds, 0, 0, 0);
    }

    private static SortRows.Row row(List<SortRows.Row> rows, int box) {
        return rows.stream().filter(r -> r.box() == box).findFirst().orElseThrow();
    }

    @Test
    void everyChestSaysWhy() {
        List<StoragePlanner.Kind> kinds = List.of(kind("iron_ingot"), kind("coal"), kind("cobblestone"), kind("oak_log"), kind("bread"));
        StoragePlanner planner = new StoragePlanner(kinds);
        List<StoragePlanner.Box> boxes = List.of(
                box(Set.of("minecraft:iron_ingot", "ores"), Map.of()),
                box(Set.of(), Map.of("minecraft:cobblestone", 640, "minecraft:iron_ingot", 12, "minecraft:bread", 5)),
                box(Set.of(), Map.of("minecraft:coal", 30)),
                box(Set.of("food"), Map.of()),
                box(Set.of(), Map.of("minecraft:oak_log", 64)));
        Map<String, Integer> rules = Map.of("wood", 4);
        StoragePlanner.Plan plan = planner.plan(boxes, Map.of(), rules, 20, 0, 0, 0);
        List<SortRows.Row> rows = SortRows.of(planner, boxes, List.of(Set.of("minecraft:iron_ingot"), Set.of(), Set.of(), Set.of(), Set.of()), rules, plan);

        SortRows.Row iron = row(rows, 0);
        assertEquals(Reason.FRAME, iron.reason());
        assertEquals("minecraft:iron_ingot", iron.of());
        assertEquals(42, iron.in(), "the iron and the coal");
        assertEquals(0, iron.out());
        SortRows.Row stone = row(rows, 1);
        assertEquals(Reason.MOSTLY, stone.reason());
        assertEquals("stone", stone.of());
        assertEquals(17, stone.out());
        assertEquals(List.of("minecraft:cobblestone"), stone.items());
        assertEquals(Reason.SIGN, row(rows, 3).reason());
        assertEquals(Reason.RULE, row(rows, 4).reason());
        assertEquals(0, row(rows, 4).in() + row(rows, 4).out());
        int in = rows.stream().mapToInt(SortRows.Row::in).sum();
        assertEquals(in, rows.stream().mapToInt(SortRows.Row::out).sum(), "what comes in went out somewhere");
        assertEquals(47, in);
    }

    @Test
    void whatThePlayerSaidIsNamedFirst() {
        List<StoragePlanner.Kind> kinds = List.of(kind("bread"), kind("bone"));
        StoragePlanner planner = new StoragePlanner(kinds);
        List<StoragePlanner.Box> boxes = List.of(box(Set.of(), Map.of("minecraft:bread", 200, "minecraft:bone", 5)));
        Map<String, Integer> rules = Map.of("mobs", 0);
        SortRows.Row row = SortRows.of(planner, boxes, List.of(Set.of()), rules, planner.plan(boxes, Map.of(), rules, 20, 0, 0, 0)).getFirst();
        assertEquals(Reason.RULE, row.reason());
        assertEquals(List.of("mobs", "food"), row.words());
    }

    @Test
    void theLastRowIsForEverythingElse() {
        List<StoragePlanner.Kind> kinds = List.of(kind("iron_ingot"), kind("oak_log"), kind("bread"), kind("cobblestone"));
        StoragePlanner planner = new StoragePlanner(kinds);
        List<StoragePlanner.Box> boxes = List.of(box(Set.of(), Map.of("minecraft:iron_ingot", 5, "minecraft:oak_log", 5, "minecraft:bread", 5, "minecraft:cobblestone", 5)));
        List<SortRows.Row> rows = SortRows.of(planner, boxes, List.of(Set.of()), Map.of(), planner.plan(boxes, Map.of(), Map.of(), 20, 0, 0, 0));
        assertEquals(1, rows.size());
        assertEquals(Reason.SHARED, rows.getFirst().reason());
        assertEquals(4, rows.getFirst().words().size());
    }

    @Test
    void timeGrowsWithTheWayAndTheWork() {
        double[] near = {2, 0, 0};
        double[] far = {30, 0, 0};
        int look = SortTime.ticks(0, 0, 0, List.of(near, far), List.of(), 0);
        assertEquals(look, SortTime.ticks(0, 0, 0, List.of(far, near), List.of(), 0), "the nearest first, however they are listed");
        assertTrue(SortTime.ticks(0, 0, 0, List.of(near, far), List.of(near, far), 40) > look + 40);
        assertEquals(0, SortTime.ticks(0, 0, 0, List.of(), List.of(), 0));
    }

    @Test
    void aTidyChestIsInOrderWithNoGaps() {
        Random random = new Random(6);
        for (int round = 0; round < 500; round++) {
            List<Integer> slots = new ArrayList<>(Collections.nCopies(27, null));
            for (int i = 0; i < 27; i++) {
                slots.set(i, random.nextBoolean() ? random.nextInt(9) : null);
            }
            List<Integer> sorted = new ArrayList<>(slots.stream().filter(java.util.Objects::nonNull).sorted().toList());
            int swaps = 0;
            for (int[] s = ChestOrder.swap(slots, Comparator.<Integer>naturalOrder()); s != null; s = ChestOrder.swap(slots, Comparator.<Integer>naturalOrder())) {
                Collections.swap(slots, s[0], s[1]);
                assertTrue(++swaps <= 27);
            }
            while (sorted.size() < 27) {
                sorted.add(null);
            }
            assertEquals(sorted, slots);
        }
        assertEquals(null, ChestOrder.swap(Arrays.asList(1, 1, null), Comparator.<Integer>naturalOrder()));
    }
}
