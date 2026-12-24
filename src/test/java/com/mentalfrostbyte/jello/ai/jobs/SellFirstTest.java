package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeMemory;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "Get emeralds first": what a buy may sell, how much of it, and to whom. */
class SellFirstTest {
    private static final BlockPos HERE = new BlockPos(0, 64, 0);
    private static final long NOW = 100_000_000L;
    private static final String STICK = "minecraft:stick";
    private static final String WHEAT = "minecraft:wheat";
    private static final String EMERALD = "minecraft:emerald";

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    /** As in the game: every item has the common components (an empty lore, no enchantments). */
    private static ItemStack stack(Item item, int count) {
        if (!item.builtInRegistryHolder().areComponentsBound()) {
            item.builtInRegistryHolder().bindComponents(DataComponentMap.builder().addAll(DataComponents.COMMON_ITEM_COMPONENTS)
                    .set(DataComponents.ITEM_NAME, Component.translatable(item.getDescriptionId())).build());
        }
        return new ItemStack(item, count);
    }

    private static TradeMemory.Offer offer(Item cost, int n, Item result, int count, boolean out) {
        return new TradeMemory.Offer(stack(cost, n), ItemStack.EMPTY, stack(result, count), out);
    }

    private static TradeMemory.Seen villager(int x, TradeMemory.Offer... offers) {
        return new TradeMemory.Seen(new UUID(0, x), "minecraft:fletcher", 1, new BlockPos(x, 64, 0), Level.OVERWORLD, NOW, List.of(offers));
    }

    private static final int RANGE = 256;

    private static SellFirst.Plan plan(TradeMemory.Offer offer, int steps, Map<String, Integer> have, Map<String, Integer> spare, TradeMemory.Seen... known) {
        return SellFirst.plan(offer, steps, have, spare, List.of(known), Level.OVERWORLD, HERE, RANGE, NOW);
    }

    @Test
    void theWordsForIt() {
        for (String typed : List.of("mending book sell first", "mending book for 20 sell first", "mending book reroll and sell things first",
                "mending book get emeralds first")) {
            JobSpec.Trade t = TradeWords.parse(true, typed).trade();
            assertTrue(t != null && t.sellFirst(), typed);
            assertEquals("minecraft:mending", t.enchantment());
        }
        assertFalse(TradeWords.parse(true, "mending book").trade().sellFirst(), "off unless it is said");
        assertFalse(new JobSpec.Trade(false, STICK, null, 0, 0, 0, false, false, true, null, "sticks").sellFirst(), "selling has nothing to sell first");
        assertEquals("16 ender pearls", TradeWords.split("16 ender pearls sell first").things());
    }

    @Test
    void neverSellsWhatIsThePlayersOwn() {
        ItemStack named = stack(Items.PAPER, 24);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Letter"));
        ItemStack tool = stack(Items.IRON_PICKAXE, 1);
        tool.set(DataComponents.MAX_DAMAGE, 250);
        ItemStack food = stack(Items.CARROT, 40);
        food.set(DataComponents.FOOD, new FoodProperties(3, 3.6F, false));
        Map<String, Integer> spare = SellFirst.spare(List.of(stack(Items.STICK, 64), stack(Items.STICK, 30), stack(Items.WHEAT, 20), named, stack(Items.PAPER, 64),
                tool, food, stack(Items.DIAMOND, 5), stack(Items.EMERALD, 7), stack(Items.BOOK, 9), stack(Items.STRING, 20), ItemStack.EMPTY),
                Set.of("minecraft:string"), Set.of(EMERALD, "minecraft:book"));
        assertEquals(Map.of(STICK, 94, WHEAT, 20), spare,
                "not the named paper nor the plain one the screen could take for it, no tool, food, diamond, payment or anything on the keep list");
        assertTrue(SellFirst.own(tool));
        ItemStack told = stack(Items.STICK, 1);
        told.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("From the first house"))));
        assertTrue(SellFirst.own(told));
        assertFalse(SellFirst.own(stack(Items.STICK, 1)));
    }

    @Test
    void sellsJustEnough() {
        TradeMemory.Offer book = offer(Items.EMERALD, 10, Items.BOOKSHELF, 1, false);
        TradeMemory.Seen fletcher = villager(5, offer(Items.STICK, 32, Items.EMERALD, 1, false));
        // 7 of 10 emeralds: three are missing, 96 of the 200 sticks.
        SellFirst.Plan three = plan(book, 1, Map.of(EMERALD, 7), Map.of(STICK, 200), fletcher);
        assertEquals(1, three.steps());
        assertEquals(Map.of(STICK, 96), SellFirst.items(three.sales()));
        assertEquals(3, three.emeralds());
        // Enough already, or not even with everything sold: nothing is sold.
        assertEquals(new SellFirst.Plan(1, List.of()), plan(book, 1, Map.of(EMERALD, 10), Map.of(STICK, 200), fletcher));
        assertEquals(new SellFirst.Plan(0, List.of()), plan(book, 1, Map.of(EMERALD, 1), Map.of(STICK, 200), fletcher));
        assertEquals(new SellFirst.Plan(0, List.of()), plan(book, 1, Map.of(EMERALD, 7), Map.of(STICK, 95), fletcher), "31 sticks are no trade");
        assertEquals(new SellFirst.Plan(0, List.of()), plan(book, 1, Map.of(EMERALD, 7), Map.of(STICK, 200)), "nobody is known to buy them");
    }

    @Test
    void asManyAsItCanPayForAndNoMore() {
        TradeMemory.Offer pearl = offer(Items.EMERALD, 5, Items.ENDER_PEARL, 1, false);
        TradeMemory.Seen fletcher = villager(5, offer(Items.STICK, 32, Items.EMERALD, 1, false));
        // 4 pearls are 20 emeralds; 6 and four for the sticks make two, for which four are needed.
        SellFirst.Plan two = plan(pearl, 4, Map.of(EMERALD, 6), Map.of(STICK, 200), fletcher);
        assertEquals(2, two.steps());
        assertEquals(Map.of(STICK, 128), SellFirst.items(two.sales()));
        // 7 emeralds: one can be bought already; with 6 more it would be two, but only three are needed for that.
        SellFirst.Plan from7 = plan(pearl, 4, Map.of(EMERALD, 7), Map.of(STICK, 200), fletcher);
        assertEquals(2, from7.steps());
        assertEquals(Map.of(STICK, 96), SellFirst.items(from7.sales()));
    }

    @Test
    void theBestBuyersAndFewKindsAndMetalsLast() {
        TradeMemory.Offer dear = offer(Items.EMERALD, 6, Items.BOOKSHELF, 1, false);
        TradeMemory.Seen low = villager(2, offer(Items.STICK, 32, Items.EMERALD, 1, false));
        TradeMemory.Seen high = villager(30, offer(Items.STICK, 20, Items.EMERALD, 1, false));
        TradeMemory.Seen out = villager(1, offer(Items.STICK, 5, Items.EMERALD, 1, true));
        TradeMemory.Seen farmer = villager(9, offer(Items.WHEAT, 20, Items.EMERALD, 1, false), offer(Items.IRON_INGOT, 4, Items.EMERALD, 1, false));
        Map<String, Integer> spare = Map.of(STICK, 80, WHEAT, 40, "minecraft:iron_ingot", 64);
        List<SellFirst.Sale> sales = plan(dear, 1, Map.of(), spare, low, high, out, farmer).sales();
        assertEquals(List.of(STICK, WHEAT), sales.stream().map(SellFirst.Sale::item).toList());
        assertEquals(30, sales.getFirst().to().villager().pos().getX(), "who pays the most, and has not run out");
        assertEquals(List.of(80, 40), sales.stream().map(SellFirst.Sale::count).toList());
        assertEquals("minecraft:iron_ingot", plan(dear, 1, Map.of(), Map.of(STICK, 80, "minecraft:iron_ingot", 64), high, farmer).sales().getLast().item());
    }

    @Test
    void theRestOfThePriceHasToBeThere() {
        TradeMemory.Offer mending = new TradeMemory.Offer(stack(Items.EMERALD, 8), stack(Items.BOOK, 1), stack(Items.ENCHANTED_BOOK, 1), false);
        TradeMemory.Seen fletcher = villager(5, offer(Items.STICK, 32, Items.EMERALD, 1, false));
        assertEquals(List.of(), plan(mending, 1, Map.of(EMERALD, 7), Map.of(STICK, 64), fletcher).sales(), "no book, so the emeralds are no use");
        assertEquals(1, plan(mending, 1, Map.of(EMERALD, 7, "minecraft:book", 1), Map.of(STICK, 64), fletcher).steps());
        JobSpec.Trade sale = plan(mending, 1, Map.of(EMERALD, 7, "minecraft:book", 1), Map.of(STICK, 64), fletcher).sales().getFirst().spec();
        assertFalse(sale.buy());
        assertEquals(32, sale.count());
    }
}
