package com.mentalfrostbyte.jello.module.impl.item.kits;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KitPlannerTest {
    private static final String SWORD = "minecraft:netherite_sword";
    private static final String TOTEM = "minecraft:totem_of_undying";
    private static final String OBSIDIAN = "minecraft:obsidian";
    private static final String CRYSTAL = "minecraft:end_crystal";

    private static KitSlot[] kit() {
        KitSlot[] kit = new KitSlot[KitPlanner.SLOTS];
        kit[0] = new KitSlot(SWORD, 1, true);
        kit[1] = new KitSlot(CRYSTAL, 64, true);
        kit[KitPlanner.OFFHAND] = new KitSlot(TOTEM, 1, true);
        kit[9] = new KitSlot(TOTEM, 1, false);
        kit[10] = new KitSlot(TOTEM, 1, false);
        kit[11] = new KitSlot(OBSIDIAN, 64, false);
        return kit;
    }

    private static KitPlanner.Stack[] empty() {
        return new KitPlanner.Stack[KitPlanner.SLOTS];
    }

    @Test
    void anInventoryThatMatchesNeedsNothing() {
        KitPlanner.Stack[] inventory = empty();
        inventory[0] = new KitPlanner.Stack(SWORD, 1);
        inventory[1] = new KitPlanner.Stack(CRYSTAL, 64);
        inventory[KitPlanner.OFFHAND] = new KitPlanner.Stack(TOTEM, 1);
        inventory[20] = new KitPlanner.Stack(TOTEM, 1);
        inventory[30] = new KitPlanner.Stack(TOTEM, 1);
        inventory[4] = new KitPlanner.Stack(OBSIDIAN, 64);
        assertTrue(KitPlanner.plan(kit(), inventory).done());
    }

    @Test
    void lockedItemsAreMovedBackToTheirSlots() {
        KitPlanner.Stack[] inventory = empty();
        inventory[5] = new KitPlanner.Stack(SWORD, 1);
        inventory[0] = new KitPlanner.Stack(CRYSTAL, 64);
        inventory[20] = new KitPlanner.Stack(TOTEM, 1);
        inventory[21] = new KitPlanner.Stack(TOTEM, 1);
        inventory[22] = new KitPlanner.Stack(TOTEM, 1);
        inventory[23] = new KitPlanner.Stack(OBSIDIAN, 64);
        KitPlanner.Plan plan = KitPlanner.plan(kit(), inventory);
        assertEquals(List.of(new KitPlanner.Move(5, 0), new KitPlanner.Move(5, 1), new KitPlanner.Move(20, KitPlanner.OFFHAND)),
                plan.moves());
        assertTrue(plan.missing().isEmpty());
    }

    @Test
    void missingItemsAreCountedAndTheirSlotsMarked() {
        KitPlanner.Stack[] inventory = empty();
        inventory[0] = new KitPlanner.Stack(SWORD, 1);
        inventory[1] = new KitPlanner.Stack(CRYSTAL, 64);
        inventory[12] = new KitPlanner.Stack(OBSIDIAN, 52);
        KitPlanner.Plan plan = KitPlanner.plan(kit(), inventory);
        assertEquals(Map.of(TOTEM, 3, OBSIDIAN, 12), plan.missing());
        // the locked off hand stays empty first, then the totems from the back of the main inventory
        assertEquals(1, plan.shortBy()[KitPlanner.OFFHAND]);
        assertEquals(1, plan.shortBy()[9]);
        assertEquals(1, plan.shortBy()[10]);
        assertEquals(12, plan.shortBy()[11]);
        assertFalse(plan.unmet(0));
        assertFalse(plan.unmet(1));
    }

    @Test
    void anEmptyLockedSlotShowsMissingBeforeAFullOne() {
        KitSlot[] kit = new KitSlot[KitPlanner.SLOTS];
        kit[7] = new KitSlot(TOTEM, 1, true);
        kit[KitPlanner.OFFHAND] = new KitSlot(TOTEM, 1, true);
        kit[9] = new KitSlot(TOTEM, 1, false);
        KitPlanner.Stack[] inventory = empty();
        inventory[KitPlanner.OFFHAND] = new KitPlanner.Stack(TOTEM, 1);
        KitPlanner.Plan plan = KitPlanner.plan(kit, inventory);
        assertTrue(plan.unmet(7));
        assertTrue(plan.unmet(9));
        assertFalse(plan.unmet(KitPlanner.OFFHAND));
    }

    @Test
    void aStackAlreadyInItsLockedSlotIsNotTakenForAnother() {
        KitSlot[] kit = new KitSlot[KitPlanner.SLOTS];
        kit[0] = new KitSlot(TOTEM, 1, true);
        kit[1] = new KitSlot(TOTEM, 1, true);
        KitPlanner.Stack[] inventory = empty();
        inventory[0] = new KitPlanner.Stack(TOTEM, 1);
        inventory[30] = new KitPlanner.Stack(TOTEM, 1);
        assertEquals(List.of(new KitPlanner.Move(30, 1)), KitPlanner.plan(kit, inventory).moves());
    }

    @Test
    void containersGiveOnlyWhatIsMissing() {
        Map<String, Integer> missing = Map.of(TOTEM, 2, OBSIDIAN, 12);
        List<KitPlanner.Stack> chest = new java.util.ArrayList<>();
        chest.add(new KitPlanner.Stack(TOTEM, 1));
        chest.add(null);
        chest.add(new KitPlanner.Stack(SWORD, 1));
        chest.add(new KitPlanner.Stack(TOTEM, 1));
        chest.add(new KitPlanner.Stack(TOTEM, 1));
        chest.add(new KitPlanner.Stack(OBSIDIAN, 64));
        assertEquals(List.of(0, 3, 5), KitPlanner.take(chest, missing));
        assertEquals(14, KitPlanner.covers(List.of(new KitPlanner.Stack(TOTEM, 1), new KitPlanner.Stack(TOTEM, 1),
                new KitPlanner.Stack(TOTEM, 1), new KitPlanner.Stack(OBSIDIAN, 64)), missing));
    }

    @Test
    void savingKeepsLocksOfUnchangedSlots() {
        Kit kit = new Kit("Crystal PvP", new KitSlot[KitPlanner.SLOTS]);
        KitPlanner.Stack[] inventory = empty();
        inventory[0] = new KitPlanner.Stack(SWORD, 1);
        inventory[15] = new KitPlanner.Stack(OBSIDIAN, 64);
        kit.saveFrom(inventory);
        assertTrue(kit.slot(0).locked());
        assertFalse(kit.slot(15).locked());
        kit.toggleLock(15);
        kit.toggleLock(0);
        inventory[15] = new KitPlanner.Stack(OBSIDIAN, 32);
        kit.saveFrom(inventory);
        assertFalse(kit.slot(0).locked());
        assertTrue(kit.slot(15).locked());
        assertEquals(32, kit.slot(15).count());
    }

    @Test
    void theStoreReadsWhatItWrites() {
        KitStore store = new KitStore(Path.of("unused-kits.json"));
        store.read(com.google.gson.JsonParser.parseString(
                "{\"selected\": 0, \"kits\": [{\"name\": \"Mining\", \"slots\": [{\"slot\": 40, \"item\": \"minecraft:totem_of_undying\", \"count\": 1, \"locked\": true}, {\"slot\": 99, \"item\": \"minecraft:dirt\"}]}]}"));
        assertEquals("Mining", store.kits().get(0).name());
        assertEquals(new KitSlot(TOTEM, 1, true), store.kits().get(0).slot(KitPlanner.OFFHAND));
        KitStore again = new KitStore(Path.of("unused-kits.json"));
        again.read(store.write());
        assertEquals("Mining", again.kits().get(0).name());
        assertEquals(new KitSlot(TOTEM, 1, true), again.kits().get(0).slot(KitPlanner.OFFHAND));
        assertEquals(0, again.selectedIndex());
    }
}
