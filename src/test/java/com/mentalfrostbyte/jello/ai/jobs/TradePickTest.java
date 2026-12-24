package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeMemory;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which villager a trade goes to, how many whole trades fit, what they cost, and the words that make a trade. */
class TradePickTest {
    private static final BlockPos HERE = new BlockPos(0, 64, 0);
    private static final long NOW = 100_000_000L;

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    /** A world's load binds the items' components; without one, the stack size and the name do. */
    private static ItemStack stack(Item item, int count) {
        if (!item.builtInRegistryHolder().areComponentsBound()) {
            item.builtInRegistryHolder().bindComponents(DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64)
                    .set(DataComponents.ITEM_NAME, Component.translatable(item.getDescriptionId())).build());
        }
        return new ItemStack(item, count);
    }

    private static TradeMemory.Offer offer(Item cost, int n, Item result, int count, boolean out) {
        return new TradeMemory.Offer(stack(cost, n), ItemStack.EMPTY, stack(result, count), out);
    }

    private static TradeMemory.Seen villager(int x, long seenAt, TradeMemory.Offer... offers) {
        return new TradeMemory.Seen(new UUID(0, x), "minecraft:cleric", 1, new BlockPos(x, 64, 0), Level.OVERWORLD, seenAt, List.of(offers));
    }

    private static JobSpec.Trade trade(boolean buy, String typed) {
        TradeWords.Read read = TradeWords.parse(buy, typed);
        assertNotNull(read.trade(), typed + ": " + read.error());
        return read.trade();
    }

    private static List<Integer> order(JobSpec.Trade t, int left, int spent, TradeMemory.Seen... known) {
        return TradePick.order(t, List.of(known), Level.OVERWORLD, HERE, 256, left, spent, NOW).stream()
                .filter(c -> c.verdict() == TradePick.Verdict.OK).map(c -> c.villager().pos().getX()).toList();
    }

    @Test
    void cheapestThenNearestInStock() {
        JobSpec.Trade t = trade(true, "16 ender_pearl");
        TradeMemory.Seen dear = villager(2, NOW, offer(Items.EMERALD, 6, Items.ENDER_PEARL, 1, false));
        TradeMemory.Seen far = villager(40, NOW, offer(Items.EMERALD, 5, Items.ENDER_PEARL, 1, false));
        TradeMemory.Seen near = villager(10, NOW, offer(Items.EMERALD, 5, Items.ENDER_PEARL, 1, false));
        TradeMemory.Seen out = villager(3, NOW, offer(Items.EMERALD, 1, Items.ENDER_PEARL, 1, true));
        TradeMemory.Seen outLongAgo = villager(5, NOW - TradePick.RESTOCK_MILLIS - 1, offer(Items.EMERALD, 4, Items.ENDER_PEARL, 1, true));
        TradeMemory.Seen tooFar = villager(300, NOW, offer(Items.EMERALD, 1, Items.ENDER_PEARL, 1, false));
        assertEquals(List.of(10, 40, 2), order(t, 16, 0, dear, far, near, out, tooFar));
        assertEquals(List.of(5, 10), order(t, 16, 0, near, outLongAgo));
        assertTrue(TradePick.order(t, List.of(near), Level.NETHER, HERE, 256, 16, 0, NOW).isEmpty());
        // Per item: four for 6 is cheaper than one for 2.
        TradeMemory.Seen four = villager(30, NOW, offer(Items.EMERALD, 6, Items.ENDER_PEARL, 4, false));
        TradeMemory.Seen one = villager(4, NOW, offer(Items.EMERALD, 2, Items.ENDER_PEARL, 1, false));
        assertEquals(List.of(30, 4), order(t, 16, 0, one, four));
        assertEquals(List.of(4), order(t, 3, 0, one, four), "a trade of four is more than the three still wanted");
    }

    @Test
    void sellingGoesToWhoPaysMost() {
        JobSpec.Trade t = trade(false, "all sticks");
        TradeMemory.Seen low = villager(2, NOW, offer(Items.STICK, 32, Items.EMERALD, 1, false));
        TradeMemory.Seen high = villager(30, NOW, offer(Items.STICK, 20, Items.EMERALD, 1, false));
        TradeMemory.Seen other = villager(1, NOW, offer(Items.STICK, 1, Items.ARROW, 16, false));
        assertEquals(List.of(30, 2), order(t, 100, 0, low, high, other));
        assertEquals(5, TradePick.steps(t, high.offers().getFirst(), 100, 0));
        assertEquals(3, TradePick.steps(t, low.offers().getFirst(), 100, 0));
        assertEquals(TradePick.Verdict.STEP, TradePick.verdict(t, low.offers().getFirst(), 31, 0, false));
    }

    @Test
    void neverMoreThanTheVillagerHasLeft() {
        JobSpec.Trade t = trade(false, "all sticks");
        TradeMemory.Offer sticks = new TradeMemory.Offer(stack(Items.STICK, 32), ItemStack.EMPTY, stack(Items.EMERALD, 1), false, 16);
        assertEquals(16, steps(t, 608, villager(2, NOW, sticks)));
        assertEquals(3, steps(t, 100, villager(2, NOW, sticks)));
        assertEquals(19, steps(t, 608, villager(2, NOW - TradePick.RESTOCK_MILLIS - 1, sticks)), "it has restocked since");
        assertEquals(19, steps(t, 608, villager(2, NOW, offer(Items.STICK, 32, Items.EMERALD, 1, false))), "not known");
    }

    private static int steps(JobSpec.Trade t, int left, TradeMemory.Seen known) {
        return TradePick.order(t, List.of(known), Level.OVERWORLD, HERE, 256, left, 0, NOW).getFirst().steps();
    }

    @Test
    void neverPastTheCountOrTheHighestPrice() {
        TradeMemory.Offer bread = offer(Items.EMERALD, 3, Items.BREAD, 6, false);
        assertEquals(2, TradePick.steps(trade(true, "16 bread"), bread, 16, 0));
        assertEquals(TradePick.Verdict.STEP, TradePick.verdict(trade(true, "4 bread"), bread, 4, 0, false));
        JobSpec.Trade max = trade(true, "60 bread for 10 emeralds");
        assertEquals(10, max.maxPrice());
        assertFalse(max.each());
        assertEquals(3, TradePick.steps(max, bread, 60, 0));
        assertEquals(1, TradePick.steps(max, bread, 60, 6), "6 of the 10 are spent");
        assertEquals(TradePick.Verdict.PRICE, TradePick.verdict(max, bread, 60, 9, false));
        JobSpec.Trade each = trade(true, "10 ender pearls max 5 each");
        assertTrue(each.each());
        assertEquals(10, TradePick.steps(each, offer(Items.EMERALD, 5, Items.ENDER_PEARL, 1, false), 10, 45));
        assertEquals(0, TradePick.steps(each, offer(Items.EMERALD, 6, Items.ENDER_PEARL, 1, false), 10, 0));
    }

    @Test
    void payment() {
        TradeMemory.Offer book = new TradeMemory.Offer(stack(Items.EMERALD, 10), stack(Items.BOOK, 1), stack(Items.ENCHANTED_BOOK, 1), false);
        assertEquals(Map.of("minecraft:emerald", 30, "minecraft:book", 3), TradePick.payment(book, 3));
        assertEquals(2, TradePick.payable(book, 3, Map.of("minecraft:emerald", 25, "minecraft:book", 9)));
        assertEquals(0, TradePick.payable(book, 3, Map.of("minecraft:emerald", 64)));
        assertEquals(Map.entry("minecraft:emerald", 5), TradePick.missing(book, 3, Map.of("minecraft:emerald", 25, "minecraft:book", 9)));
        assertNull(TradePick.missing(book, 1, Map.of("minecraft:emerald", 10, "minecraft:book", 1)));
    }

    @Test
    void words() {
        JobSpec.Trade mending = trade(true, "mending book for 20 reroll");
        assertEquals(new JobSpec.Trade(true, "minecraft:enchanted_book", "minecraft:mending", 0, 1, 20, false, true, "Mending book"), mending);
        JobSpec.Trade eff = trade(true, "2 efficiency v books");
        assertEquals("minecraft:efficiency", eff.enchantment());
        assertEquals(5, eff.level());
        assertEquals(2, eff.count());
        assertEquals("2 × Efficiency V book", eff.label());
        assertEquals("minecraft:vanishing_curse", trade(true, "curse of vanishing").enchantment());
        assertEquals("minecraft:fire_protection", trade(true, "fire protection 4 book").enchantment());
        assertEquals("minecraft:diamond_sword", trade(true, "sharpness 3 diamond sword").item());
        assertEquals("minecraft:experience_bottle", trade(true, "8 xp bottles").item());
        assertEquals(16, trade(true, "ender_pearl 16").count());
        assertEquals(1, trade(true, "ender pearl").count());
        assertEquals("minecraft:iron_ingot", trade(false, "all iron").item());
        assertEquals(0, trade(false, "sticks").count());
        assertEquals(64, trade(false, "64 sticks").count());
        for (String no : List.of("", "emeralds", "unobtainium", "3000 bread", "0 bread", "efficiency 9 book", "logs", "bread reroll", "bread for 0")) {
            assertNull(TradeWords.parse(true, no).trade(), no);
            assertNotNull(TradeWords.parse(true, no).error(), no);
        }
        assertNull(TradeWords.parse(false, "all emeralds").trade());
        assertNull(TradeWords.parse(false, "sticks for 5").trade());
        assertTrue(TradeWords.enchanted("a mending book"));
        assertFalse(TradeWords.enchanted("64 iron"));
        assertEquals(mending, TradeWords.of(true, "minecraft:enchanted_book", "minecraft:mending", 0, 0, 20, false, true).trade());
        assertEquals(mending, TradeWords.of(true, null, "mending", 0, 1, 20, false, true).trade());
        assertNull(TradeWords.of(true, "minecraft:bread", null, 0, 1, -1, false, false).trade());
    }

    @Test
    void whoTradesIt() {
        assertEquals(List.of("minecraft:librarian"), TradeWords.professions(true, "minecraft:enchanted_book"));
        assertEquals(List.of("minecraft:cleric"), TradeWords.professions(true, "minecraft:ender_pearl"));
        assertEquals(List.of("minecraft:fletcher"), TradeWords.professions(false, "minecraft:stick"));
        assertEquals(List.of("minecraft:mason"), TradeWords.professions(true, "minecraft:red_terracotta"));
        assertTrue(TradeWords.professions(true, "minecraft:netherite_ingot").isEmpty());
    }
}
