package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Where a build's materials come from, with the game's own recipes. */
class NeedsPlanTest {
    private Map<String, Integer> bag = Map.of();
    private Map<String, Integer> chests = Map.of();
    /** Items there is something to dig for. */
    private Set<String> ground = Set.of();

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    private static Map<String, Integer> items(Object... pairs) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            out.put("minecraft:" + pairs[i], (Integer) pairs[i + 1]);
        }
        return out;
    }

    private NeedsPlan.Work plan(Map<String, Integer> needs) {
        Map<String, String> names = new LinkedHashMap<>();
        this.chests.keySet().forEach(id -> names.put(id, "Storage"));
        return NeedsPlan.of(needs, new NeedsPlan.Known(this.bag, this.chests, names, RecipeBook.GAME::get,
                id -> this.ground.contains(id) ? GoalPlan.source(id) : null), false);
    }

    private static List<String> steps(NeedsPlan.Work work) {
        return work.plan().steps().stream().map(s -> s.how() + " " + s.count() + " " + s.item().replace("minecraft:", "")).toList();
    }

    @Test
    void readsTheGamesRecipes() {
        RecipeBook.Entry stairs = RecipeBook.GAME.get("minecraft:oak_stairs");
        assertNotNull(stairs);
        assertEquals(4, stairs.makes());
        assertEquals(6, stairs.cells().stream().filter(c -> c.equals(List.of("minecraft:oak_planks"))).count());
        RecipeBook.Entry planks = RecipeBook.GAME.get("minecraft:oak_planks");
        assertNotNull(planks);
        assertTrue(planks.cells().getFirst().contains("minecraft:oak_log"), "through the tag: " + planks.cells());
        RecipeBook.Entry glass = RecipeBook.GAME.get("minecraft:glass");
        assertTrue(glass != null && glass.smelted() && glass.cells().getFirst().contains("minecraft:sand"));
        assertNull(RecipeBook.GAME.get("minecraft:cobblestone"));
        assertNull(RecipeBook.GAME.get("minecraft:no_such_thing"));
    }

    @Test
    void bagThenChestThenCrafting() {
        this.bag = items("oak_stairs", 5, "crafting_table", 1);
        this.chests = items("oak_stairs", 3, "oak_planks", 40);
        NeedsPlan.Work work = this.plan(items("oak_stairs", 22));
        NeedsPlan.Row row = work.plan().rows().getFirst();
        assertEquals(List.of(new NeedsPlan.Part(NeedsPlan.How.BAG, 5, null), new NeedsPlan.Part(NeedsPlan.How.CHEST, 3, "Storage"),
                new NeedsPlan.Part(NeedsPlan.How.CRAFT, 14, null)), row.parts());
        assertEquals("5 in your bag · 3 in “Storage” · craft 14", row.text());
        assertTrue(work.plan().complete());
        // 14 stairs are 4 crafts of 6 planks
        assertEquals(List.of("CHEST 3 oak_stairs", "CHEST 24 oak_planks", "CRAFT 16 oak_stairs"), steps(work));
    }

    @Test
    void makesWhatItNeedsOnTheWay() {
        this.bag = items("oak_log", 8);
        NeedsPlan.Work work = this.plan(items("oak_stairs", 8));
        assertTrue(work.plan().complete(), work.plan().toString());
        // 12 planks for the stairs and 4 for a table; everything is made before it is used
        List<String> made = work.make().stream().map(NeedsPlan.Make::output).toList();
        assertTrue(made.indexOf("minecraft:oak_planks") < made.indexOf("minecraft:crafting_table"), made.toString());
        assertEquals("minecraft:oak_stairs", made.getLast());
        assertEquals(16, work.make().stream().filter(m -> m.output().equals("minecraft:oak_planks")).mapToInt(NeedsPlan.Make::count).sum());
    }

    @Test
    void saysWhatItCantGet() {
        this.bag = items("oak_planks", 6, "crafting_table", 1);
        NeedsPlan plan = this.plan(items("oak_stairs", 10, "bell", 2)).plan();
        assertFalse(plan.complete());
        assertEquals(6, plan.rows().getFirst().missing());
        assertEquals("craft 4 · Jello can't get 6 by itself", plan.rows().getFirst().text());
        assertEquals("Jello can't get this by itself", plan.rows().get(1).text());
        assertEquals("6 Oak Stairs, 2 Bell", plan.missingText(3));
        assertEquals("6 Oak Stairs, …", plan.missingText(1));
    }

    @Test
    void neverUsesUpWhatTheBuildTakesItself() {
        this.bag = items("oak_planks", 10, "crafting_table", 1);
        NeedsPlan plan = this.plan(items("oak_stairs", 4, "oak_planks", 10)).plan();
        assertEquals(4, plan.rows().getFirst().missing());
        assertEquals(0, plan.rows().get(1).missing());
    }

    @Test
    void smelts() {
        this.bag = items("sand", 20, "furnace", 1, "coal", 2);
        NeedsPlan.Work work = this.plan(items("glass", 16));
        assertTrue(work.plan().complete());
        assertEquals(List.of("SMELT 16 glass"), steps(work));
        // No fuel at all: it says so and doesn't start.
        this.bag = items("sand", 20, "furnace", 1);
        assertEquals(16, this.plan(items("glass", 16)).plan().rows().getFirst().missing());
        // Coal in reach of a pickaxe, sand to dig.
        this.ground = Set.of("minecraft:sand", "minecraft:coal");
        this.bag = items("furnace", 1);
        work = this.plan(items("glass", 40));
        assertEquals(items("sand", 40, "coal", 5), work.mine());
        assertEquals(List.of("MINE 40 sand", "MINE 5 coal", "SMELT 40 glass"), steps(work));
    }

    @Test
    void minesWhatIsThere() {
        this.ground = Set.of("minecraft:spruce_log", "minecraft:cobblestone");
        NeedsPlan.Work work = this.plan(items("spruce_planks", 30, "cobblestone", 100, "oak_log", 3));
        assertEquals(8, work.mine().get("minecraft:spruce_log"));
        assertEquals(100, work.mine().get("minecraft:cobblestone"));
        assertEquals(3, work.plan().rows().get(2).missing(), "no oak here");
    }

    @Test
    void oneKindOfWoodDoes() {
        this.ground = Set.of("minecraft:spruce_log", "minecraft:oak_log", "minecraft:coal");
        NeedsPlan.Work work = this.plan(items("spruce_planks", 8, "torch", 4));
        assertEquals(Set.of("minecraft:spruce_log", "minecraft:coal"), work.mine().keySet());
    }

    @Test
    void digsTheKindOfLogAskedFor() {
        GoalPlan.Target spruce = GoalPlan.source("minecraft:spruce_log");
        assertNotNull(spruce);
        assertEquals(List.of("minecraft:spruce_log"), spruce.blocks());
        assertNull(GoalPlan.source("minecraft:stripped_oak_log"));
        assertNull(GoalPlan.source("minecraft:bell"));
        GoalPlan.Target andesite = GoalPlan.source("minecraft:andesite");
        assertTrue(andesite != null && andesite.tier() == 0, "takes a pickaxe");
    }

    @Test
    void bigNeedsStayQuick() {
        this.bag = items("oak_log", 40);
        Map<String, Integer> needs = new LinkedHashMap<>();
        net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet().forEach(id -> needs.put(id.toString(), 100));
        long start = System.nanoTime();
        NeedsPlan plan = this.plan(needs).plan();
        assertEquals(needs.size(), plan.rows().size());
        assertTrue(System.nanoTime() - start < 5_000_000_000L, "every item of the game at once in " + (System.nanoTime() - start) / 1_000_000 + " ms");
    }
}
