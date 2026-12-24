package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Goals (CR-B5-AI-GOAL): the steps worked out from the bag, and what a craft needs first. */
class GoalPlanTest {
    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    private static List<GoalPlan.Kind> kinds(List<GoalPlan.Step> steps) {
        return steps.stream().map(GoalPlan.Step::kind).toList();
    }

    @Test
    void anEmptyBagStartsFromWoodAndEndsLoggedOff() {
        GoalPlan.Target t = GoalPlan.target("minecraft:diamond");
        assertNotNull(t);
        List<GoalPlan.Step> steps = GoalPlan.plan(t, 128, new GoalPlan.Bag(Map.of(), -1, 0), "Base chest", JobSpec.Away.WhenDone.LOG_OFF);
        assertEquals(List.of(GoalPlan.Kind.WOOD, GoalPlan.Kind.WOOD_TOOLS, GoalPlan.Kind.STONE, GoalPlan.Kind.STONE_TOOLS,
                GoalPlan.Kind.COAL, GoalPlan.Kind.FOOD, GoalPlan.Kind.IRON, GoalPlan.Kind.IRON_TOOLS, GoalPlan.Kind.FIRST_DIAMONDS,
                GoalPlan.Kind.MAIN, GoalPlan.Kind.STASH, GoalPlan.Kind.LOG_OFF), kinds(steps));
        assertTrue(steps.get(9).count() >= 125, "the branch mine gets what the first pickaxe's diamonds leave");
        int[] minutes = GoalPlan.minutes(t, steps);
        assertTrue(minutes[0] > 5 * 60 && minutes[1] < 12 * 60, "about 6 to 9 hours: " + minutes[0] + " to " + minutes[1]);
    }

    @Test
    void whatTheBagCoversIsSkipped() {
        GoalPlan.Target t = GoalPlan.target("minecraft:diamond");
        assertNotNull(t);
        Map<String, Integer> bag = new LinkedHashMap<>();
        bag.put("minecraft:diamond_pickaxe", 1);
        bag.put("minecraft:torch", 64);
        bag.put("minecraft:coal", 20);
        List<GoalPlan.Step> steps = GoalPlan.plan(t, 40, new GoalPlan.Bag(bag, 3, 16), null, JobSpec.Away.WhenDone.STAY);
        assertEquals(List.of(GoalPlan.Kind.MAIN), kinds(steps));
    }

    @Test
    void ironNeedsAStonePickaxeAndNoDiamonds() {
        GoalPlan.Target t = GoalPlan.target("minecraft:raw_iron");
        assertNotNull(t);
        Map<String, Integer> bag = Map.of("minecraft:wooden_pickaxe", 1, "minecraft:oak_planks", 8);
        List<GoalPlan.Kind> kinds = kinds(GoalPlan.plan(t, 10, new GoalPlan.Bag(bag, 0, 10), null, JobSpec.Away.WhenDone.STAY));
        assertFalse(kinds.contains(GoalPlan.Kind.WOOD));
        assertFalse(kinds.contains(GoalPlan.Kind.FIRST_DIAMONDS));
        assertTrue(kinds.indexOf(GoalPlan.Kind.STONE_TOOLS) < kinds.indexOf(GoalPlan.Kind.MAIN), kinds.toString());
    }

    /** What a step gathers may come out of a chest instead; a crafting or walking step has nothing to fetch. */
    @Test
    void whatAChestSavesGathering() {
        assertTrue(GoalPlan.fromChest(GoalPlan.Kind.WOOD).contains("minecraft:oak_log"));
        assertTrue(GoalPlan.fromChest(GoalPlan.Kind.STONE).contains("minecraft:cobblestone"));
        assertTrue(GoalPlan.fromChest(GoalPlan.Kind.IRON).contains("minecraft:iron_ingot"));
        for (GoalPlan.Kind kind : List.of(GoalPlan.Kind.MAIN, GoalPlan.Kind.WOOD_TOOLS, GoalPlan.Kind.STASH, GoalPlan.Kind.LOG_OFF)) {
            assertEquals(List.of(), GoalPlan.fromChest(kind), kind.name());
        }
    }

    @Test
    void nothingLeftIsNoSteps() {
        GoalPlan.Target t = GoalPlan.target("minecraft:coal");
        assertNotNull(t);
        assertEquals(List.of(), GoalPlan.plan(t, 0, new GoalPlan.Bag(Map.of(), 0, 10), null, JobSpec.Away.WhenDone.STAY));
    }

    @Test
    void aPickaxeFromLogsCraftsPlanksAndSticksFirst() {
        Map<Workbench.Ing, Integer> have = new java.util.HashMap<>();
        have.put(Workbench.Ing.LOG, 3);
        List<Workbench.Ing> missing = new ArrayList<>();
        Map<String, Integer> wanted = new LinkedHashMap<>();
        wanted.put("minecraft:crafting_table", 1);
        wanted.put("minecraft:wooden_pickaxe", 1);
        List<Workbench.Craft> crafts = Workbench.crafts(wanted, have, Map.of(), missing);
        assertTrue(missing.isEmpty(), missing.toString());
        List<String> made = crafts.stream().map(c -> c.recipe().output()).toList();
        assertTrue(made.indexOf("minecraft:oak_planks") < made.indexOf("minecraft:crafting_table"), made.toString());
        assertTrue(made.indexOf("minecraft:stick") < made.indexOf("minecraft:wooden_pickaxe"), made.toString());
    }

    @Test
    void tooFewLogsSaysWhatIsMissing() {
        Map<Workbench.Ing, Integer> have = new java.util.HashMap<>();
        have.put(Workbench.Ing.LOG, 1);
        List<Workbench.Ing> missing = new ArrayList<>();
        Workbench.crafts(Map.of("minecraft:wooden_pickaxe", 1, "minecraft:crafting_table", 1), have, Map.of(), missing);
        assertFalse(missing.isEmpty());
    }
}
