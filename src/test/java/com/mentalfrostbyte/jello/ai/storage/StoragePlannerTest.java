package com.mentalfrostbyte.jello.ai.storage;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What goes where, and that a plan moves things without losing or making any. */
class StoragePlannerTest {
    private static final List<StoragePlanner.Kind> KINDS = List.of(kind("iron_ingot", 64), kind("diamond", 64), kind("oak_log", 64),
            kind("birch_planks", 64), kind("cobblestone", 64), kind("stone", 64), kind("bread", 64), kind("wheat_seeds", 64),
            kind("repeater", 64), kind("iron_pickaxe", 1), kind("ender_pearl", 16), kind("egg", 16), kind("dirt", 64),
            new StoragePlanner.Kind("shulker", "minecraft:shulker_box", StorageGroups.of("minecraft:shulker_box"), 1, true),
            new StoragePlanner.Kind("shulker#2", "minecraft:shulker_box", StorageGroups.of("minecraft:shulker_box"), 1, true));
    private final StoragePlanner planner = new StoragePlanner(KINDS);

    private static StoragePlanner.Kind kind(String id, int max) {
        return new StoragePlanner.Kind(id, "minecraft:" + id, StorageGroups.of("minecraft:" + id), max, false);
    }

    private static StoragePlanner.Box box(Set<String> labels, Object... holds) {
        Map<String, Integer> in = new HashMap<>();
        for (int i = 0; i < holds.length; i += 2) {
            in.put((String) holds[i], (Integer) holds[i + 1]);
        }
        return new StoragePlanner.Box(27, false, labels, in, 0, 0, 0);
    }

    private StoragePlanner.Plan plan(List<StoragePlanner.Box> boxes, Map<String, Integer> rules) {
        return this.planner.plan(boxes, Map.of(), rules, 20, 0, 0, 0);
    }

    @Test
    void aLabelComesBeforeARuleAndBothBeforeWhatIsThere() {
        List<StoragePlanner.Box> boxes = List.of(box(Set.of(), "iron_ingot", 640, "oak_log", 64),
                box(Set.of("minecraft:iron_ingot")), box(Set.of("wood")), box(Set.of(), "bread", 64, "iron_ingot", 10));
        StoragePlanner.Plan p = this.plan(boxes, Map.of("minecraft:iron_ingot", 3, "food", 0));
        assertEquals(650, p.target().get(1).get("iron_ingot"));
        assertEquals(64, p.target().get(2).get("oak_log"));
        assertEquals(64, p.target().get(0).get("bread"), "the rule for food");
    }

    @Test
    void whatABoxMostlyHoldsStays() {
        List<StoragePlanner.Box> boxes = List.of(box(Set.of(), "cobblestone", 300, "bread", 3), box(Set.of(), "bread", 200, "stone", 30));
        StoragePlanner.Plan p = this.plan(boxes, Map.of());
        assertEquals(Map.of("cobblestone", 300, "stone", 30), p.target().get(0));
        assertEquals(Map.of("bread", 203), p.target().get(1));
        assertEquals(1, p.trips());
        assertTrue(p.visits().size() <= 3, "there, across and back: " + p.visits());
    }

    @Test
    void aSortedRoomStaysAsItIs() {
        List<StoragePlanner.Box> boxes = List.of(box(Set.of(), "cobblestone", 1700), box(Set.of(), "bread", 200), box(Set.of(), "diamond", 5));
        assertTrue(this.plan(boxes, Map.of()).visits().isEmpty());
    }

    @Test
    void puttingAwayMovesNothingElse() {
        List<StoragePlanner.Box> boxes = List.of(box(Set.of(), "cobblestone", 300, "bread", 3), box(Set.of(), "bread", 200));
        StoragePlanner.Plan p = this.planner.putAway(boxes, Map.of("bread", 10, "cobblestone", 64), Map.of(), 10, 0, 0, 0);
        assertEquals(Map.of("cobblestone", 364, "bread", 3), p.target().get(0));
        assertEquals(Map.of("bread", 210), p.target().get(1));
        assertTrue(p.visits().stream().flatMap(v -> v.ops().stream()).noneMatch(StoragePlanner.Op::take));
        assertTrue(p.left().isEmpty());
    }

    @Test
    void movesAddUpToThePlan() {
        List<StoragePlanner.Box> boxes = List.of(box(Set.of(), "cobblestone", 300, "bread", 3), box(Set.of(), "bread", 200, "stone", 30));
        assertEquals(List.of(new StoragePlanner.Move("bread", 0, 1, 3), new StoragePlanner.Move("stone", 1, 0, 30)),
                StoragePlanner.moves(boxes, Map.of(), this.plan(boxes, Map.of())));
    }

    /** 4000 random rooms, many full to the last slot, with a small bag: played out item by item. */
    @Test
    void nothingIsLostOrMade() {
        Random random = new Random(20261224);
        for (int round = 0; round < 4000; round++) {
            int n = 1 + random.nextInt(8);
            int full = random.nextInt(4); // 0: packed
            List<StoragePlanner.Box> boxes = new ArrayList<>();
            for (int b = 0; b < n; b++) {
                boolean shulker = random.nextInt(5) == 0;
                int slots = shulker || random.nextInt(3) > 0 ? 9 : 18;
                Map<String, Integer> holds = new TreeMap<>();
                int fill = full == 0 ? slots : random.nextInt(slots + 1);
                for (int s = 0; s < fill; s++) {
                    StoragePlanner.Kind k = KINDS.get(random.nextInt(KINDS.size()));
                    if (!(shulker && k.noBox())) {
                        // adding to a kind that is there never takes more than the one slot this stands for
                        holds.merge(k.key(), 1 + random.nextInt(k.max()), Integer::sum);
                    }
                }
                Set<String> labels = random.nextInt(4) == 0 ? Set.of(StorageGroups.ALL.get(random.nextInt(StorageGroups.ALL.size()))) : Set.of();
                boxes.add(new StoragePlanner.Box(slots, shulker, labels, holds, random.nextInt(20), random.nextInt(4), random.nextInt(20)));
            }
            Map<String, Integer> rules = random.nextInt(3) == 0 ? Map.of("minecraft:dirt", random.nextInt(n), "food", random.nextInt(n)) : Map.of();
            int bag = 2 + random.nextInt(8);
            StoragePlanner.Plan p = this.planner.plan(boxes, Map.of(), rules, bag, 0, 0, 0);
            String where = "round " + round + " " + boxes + " bag " + bag + " " + p;
            List<Map<String, Integer>> room = this.play(boxes, Map.of(), p, bag, where);
            assertTrue(p.left().isEmpty(), "nothing stays in the bag: " + where);
            assertEquals(p.target(), room, where);
            assertEquals(totals(boxes.stream().map(StoragePlanner.Box::holds).toList()), totals(room), where);

            List<StoragePlanner.Box> sorted = new ArrayList<>();
            for (int b = 0; b < n; b++) {
                StoragePlanner.Box o = boxes.get(b);
                sorted.add(new StoragePlanner.Box(o.slots(), o.shulker(), o.labels(), room.get(b), o.x(), o.y(), o.z()));
            }
            StoragePlanner.Plan again = this.planner.again(p.homes(), sorted, Map.of(), bag, 0, 0, 0);
            assertTrue(again.visits().isEmpty(), "sorted, so nothing to do: " + where + " then " + again);
        }
    }

    /** Stopped at any point, the rest of the plan is made again from there, the bag's load included. */
    @Test
    void goesOnFromAnywhere() {
        Random random = new Random(5);
        for (int round = 0; round < 1500; round++) {
            List<StoragePlanner.Box> boxes = new ArrayList<>();
            for (int b = 0; b < 5; b++) {
                Map<String, Integer> holds = new TreeMap<>();
                for (int s = 0; s < 9; s++) {
                    StoragePlanner.Kind k = KINDS.get(random.nextInt(KINDS.size()));
                    holds.merge(k.key(), 1 + random.nextInt(k.max()), Integer::sum);
                }
                boxes.add(new StoragePlanner.Box(9, false, Set.of(), holds, b * 3, 0, 0));
            }
            int bag = 2 + random.nextInt(6);
            StoragePlanner.Plan p = this.planner.plan(boxes, Map.of(), Map.of(), bag, 0, 0, 0);
            if (p.visits().isEmpty()) {
                continue;
            }
            StoragePlanner.Plan part = new StoragePlanner.Plan(p.homes(), p.target(), p.visits().subList(0, random.nextInt(p.visits().size())), Map.of(), 0);
            Map<String, Integer> carry = new TreeMap<>();
            List<Map<String, Integer>> room = this.play(boxes, carry, part, bag, "part");
            List<StoragePlanner.Box> now = new ArrayList<>();
            for (int b = 0; b < 5; b++) {
                now.add(new StoragePlanner.Box(9, false, Set.of(), room.get(b), b * 3, 0, 0));
            }
            StoragePlanner.Plan rest = this.planner.again(p.homes(), now, carry, bag, 0, 0, 0);
            Map<String, Integer> left = new TreeMap<>(carry);
            List<Map<String, Integer>> end = this.play(now, left, rest, bag, "rest " + now + carry + rest);
            assertTrue(left.isEmpty(), "round " + round + " left " + left);
            assertEquals(totals(boxes.stream().map(StoragePlanner.Box::holds).toList()), totals(end));
        }
    }

    /** Does what the plan says, checking that it can: a box and the bag never hold more than fits. {@code carry} is changed. */
    private List<Map<String, Integer>> play(List<StoragePlanner.Box> boxes, Map<String, Integer> start, StoragePlanner.Plan plan, int bag, String where) {
        List<Map<String, Integer>> room = new ArrayList<>();
        boxes.forEach(b -> room.add(new TreeMap<>(b.holds())));
        Map<String, Integer> carry = start.isEmpty() && !(start instanceof TreeMap) ? new TreeMap<>() : start;
        for (StoragePlanner.Visit v : plan.visits()) {
            assertFalse(v.ops().isEmpty(), where);
            StoragePlanner.Box box = boxes.get(v.box());
            Map<String, Integer> in = room.get(v.box());
            for (StoragePlanner.Op op : v.ops()) {
                assertTrue(op.count() > 0, where);
                Map<String, Integer> from = op.take() ? in : carry;
                Map<String, Integer> to = op.take() ? carry : in;
                int had = from.getOrDefault(op.key(), 0);
                assertTrue(had >= op.count(), "takes what isn't there: " + op + " " + where);
                from.put(op.key(), had - op.count());
                from.values().removeIf(c -> c == 0);
                to.merge(op.key(), op.count(), Integer::sum);
                assertTrue(this.planner.slots(in) <= box.slots(), "too much in the box: " + op + " " + where);
                assertTrue(this.planner.slots(carry) <= bag, "too much in the bag: " + op + " " + where);
                assertFalse(box.shulker() && in.keySet().stream().anyMatch(k -> k.startsWith("shulker")), where);
            }
        }
        return room;
    }

    private static Map<String, Integer> totals(List<Map<String, Integer>> room) {
        Map<String, Integer> out = new LinkedHashMap<>(new TreeMap<>());
        Map<String, Integer> sorted = new TreeMap<>();
        room.forEach(r -> r.forEach((k, n) -> sorted.merge(k, n, Integer::sum)));
        out.putAll(sorted);
        return out;
    }

    @Test
    void groupsByNameAlone() {
        Map.of("iron_ingot", "ores", "deepslate_iron_ore", "ores", "dark_oak_stairs", "wood", "oak_button", "redstone", "cobbled_deepslate", "stone",
                "cooked_beef", "food", "red_wool", "colour", "raw_gold", "ores", "netherite_axe", "tools", "string", "mobs")
                .forEach((id, group) -> assertEquals(group, StorageGroups.of("minecraft:" + id), id));
        assertEquals("ores", StorageGroups.word("Ores"));
        assertEquals("mobs", StorageGroups.word("Mob  Drops"));
        assertEquals(null, StorageGroups.word("iron"));
    }
}
