package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.schematic.build.KnownStock;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Materials tab's words and times (board R6). */
class NeedsLookTest {
    private static final Set<String> GROUND = Set.of("minecraft:spruce_log", "minecraft:sand");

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

    private static NeedsPlan plan(Map<String, Integer> needs, Map<String, Integer> bag, Map<String, Integer> chests) {
        Map<String, String> names = new LinkedHashMap<>();
        chests.keySet().forEach(id -> names.put(id, "Storage"));
        return NeedsPlan.of(needs, new NeedsPlan.Known(bag, chests, names, RecipeBook.GAME::get, id -> GROUND.contains(id) ? GoalPlan.source(id) : null),
                false).plan();
    }

    /** One chest 18 blocks away, sand and trees 38 blocks away, a second for each block. */
    private static NeedsLook.World world(Map<String, Integer> chests, boolean tools) {
        return new NeedsLook.World() {
            @Override
            public KnownStock.@Nullable Held chest(String item) {
                Integer n = chests.get(item);
                return n == null ? null : new KnownStock.Held(n, 1, BlockPos.ZERO, "Storage", 18);
            }

            @Override
            public double near(String item) {
                return 38;
            }

            @Override
            public double dig(String item, int n) {
                return tools ? 1200 + n * 20.0 : -1;
            }
        };
    }

    private static List<String> said(NeedsLook look) {
        return look.lines().stream().map(l -> l.mark() + " | " + l.title() + " | " + l.sub()).toList();
    }

    @Test
    void creativeNeedsNothing() {
        Map<String, Integer> needs = items("glass", 6);
        NeedsLook look = NeedsLook.creative(plan(needs, needs, Map.of()), 48);
        assertEquals(List.of("HAVE | Creative gives it | "), said(look));
        assertEquals(List.of("Build it"), look.steps());
        assertEquals(48, look.ticks());
        assertTrue(!look.fetches());
    }

    @Test
    void saysHowItGetsEachThing() {
        Map<String, Integer> chests = items("spruce_planks", 103, "cobblestone", 212, "coal", 5, "furnace", 1);
        NeedsPlan plan = plan(items("spruce_planks", 167, "spruce_log", 24, "cobblestone", 169, "glass", 6, "bell", 2),
                items("spruce_planks", 64), chests);
        NeedsLook look = NeedsLook.of(plan, world(chests, true), 800);
        assertEquals(List.of(
                "HAVE | 64 in your bag, 103 from Storage | 18 m away",
                "GET | Chop 24 | Trees 38 m away · about 1 min",
                "HAVE | 212 in Storage | Takes 169 · 18 m away",
                "GET | Smelt 6 sand | Digs the sand, uses 1 coal · about 2 min",
                "LACKS | Can't get this by itself | Put 2 in your bag, or it leaves them out"), said(look));
        assertEquals(List.of("Take from Storage", "Chop 24 spruce log", "Dig sand and smelt glass", "Come back and build"), look.steps());
    }

    @Test
    void whatOtherCraftsUseTooHasNoCount() {
        NeedsPlan plan = plan(items("spruce_planks", 4, "spruce_stairs", 4), items("crafting_table", 1, "spruce_log", 64), Map.of());
        assertEquals("GET | Craft 4 | From spruce log", said(NeedsLook.of(plan, world(Map.of(), true), 0)).getFirst());
    }

    @Test
    void craftsAreOneStep() {
        NeedsPlan plan = plan(items("spruce_door", 1, "spruce_stairs", 8, "spruce_fence", 3), items("crafting_table", 1, "spruce_planks", 64), Map.of());
        NeedsLook look = NeedsLook.of(plan, world(Map.of(), true), 0);
        assertEquals("GET | Craft it | From 6 spruce planks", said(look).getFirst());
        assertTrue(look.steps().getFirst().startsWith("Craft spruce door and 2 more"), look.steps().toString());
        assertEquals(2, look.steps().size());
    }

    @Test
    void theTimeAddsUpOrIsLeftOut() {
        Map<String, Integer> chests = items("cobblestone", 212);
        NeedsPlan chest = plan(items("cobblestone", 100), Map.of(), chests);
        double once = NeedsLook.of(chest, world(chests, true), 800).ticks();
        assertEquals(800 + 18 * 2 * 20 / 4.3 + 60, once, 0.01);
        NeedsPlan logs = plan(items("spruce_log", 10), Map.of(), Map.of());
        assertEquals(800 + 1400, NeedsLook.of(logs, world(Map.of(), true), 800).ticks(), 0.01);
        NeedsLook unknown = NeedsLook.of(logs, world(Map.of(), false), 800);
        assertEquals(-1, unknown.ticks(), "no tool for it: nobody can say");
        assertEquals("GET | Chop 10 | Trees 38 m away", said(unknown).getFirst());
        assertEquals(-1, NeedsLook.of(new NeedsPlan(logs.rows(), logs.steps(), true), world(Map.of(), true), 800).ticks(), "still looking");
    }

    @Test
    void nothingToGetIsJustBuilding() {
        NeedsLook look = NeedsLook.of(plan(items("spruce_planks", 5), items("spruce_planks", 64), Map.of()), world(Map.of(), true), 40);
        assertEquals(List.of("HAVE | 5 in your bag | "), said(look));
        assertEquals(List.of("Build it"), look.steps());
        assertEquals(40, look.ticks());
    }

    @Test
    void aStepKnowsWhatItUses() {
        NeedsPlan plan = plan(items("glass", 6), items("sand", 6, "coal", 9, "furnace", 1), Map.of());
        NeedsPlan.Step smelt = plan.steps().getFirst();
        assertEquals(List.of(new NeedsPlan.Stack("minecraft:sand", 6), new NeedsPlan.Stack("minecraft:coal", 1)), smelt.from());
    }
}
