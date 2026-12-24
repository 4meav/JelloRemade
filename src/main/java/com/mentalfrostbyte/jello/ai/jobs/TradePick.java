package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeMemory;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which offer a trade job takes and how often (CR-B5-AI-TRADE): matching, prices, whole steps, payment. Only sums on what
 * is remembered of villagers, no game state.
 */
final class TradePick {
    static final String EMERALD = "minecraft:emerald";
    static final String BOOK = "minecraft:enchanted_book";
    /** An offer seen out of stock this long ago may be back: villagers restock twice a day (a day is 20 minutes). */
    static final long RESTOCK_MILLIS = 10 * 60 * 1000L;

    private TradePick() {
    }

    /** Why an offer that sells the item (or takes it) can't be used now. */
    enum Verdict {
        OK, OUT_OF_STOCK,
        /** It costs more than is allowed. */
        PRICE,
        /** One trade is more items than are still wanted. */
        STEP
    }

    /**
     * One offer of one villager. {@code steps}: whole trades that stay inside the count, the highest price and what the
     * villager has left.
     */
    record Choice(TradeMemory.Seen villager, int index, Verdict verdict, int steps) {
        TradeMemory.Offer offer() {
            return this.villager.offers().get(this.index);
        }
    }

    /** The offer sells what is wanted, or buys what is to be sold for emeralds. */
    static boolean fits(JobSpec.Trade t, TradeMemory.Offer o) {
        if (!t.buy()) {
            return is(o.costA(), t.item()) && o.costB().isEmpty() && is(o.result(), EMERALD);
        }
        return wanted(t, o.result());
    }

    /** {@code stack} is what a buy is after: the item, with the enchantment when one was asked for. */
    static boolean wanted(JobSpec.Trade t, ItemStack stack) {
        return is(stack, t.item()) && (t.enchantment() == null || level(stack, t.enchantment()) >= Math.max(1, t.level()));
    }

    /** The level of {@code enchantment} on it (or in it, for a book); 0 for none. */
    static int level(ItemStack stack, String enchantment) {
        for (var type : List.of(DataComponents.STORED_ENCHANTMENTS, DataComponents.ENCHANTMENTS)) {
            ItemEnchantments all = stack.getOrDefault(type, ItemEnchantments.EMPTY);
            for (Object2IntMap.Entry<Holder<Enchantment>> e : all.entrySet()) {
                if (e.getKey().getRegisteredName().equals(enchantment)) {
                    return e.getIntValue();
                }
            }
        }
        return 0;
    }

    private static boolean is(ItemStack stack, String id) {
        return !stack.isEmpty() && Bag.id(stack).equals(id);
    }

    /** Emeralds for one trade: paid when buying, received when selling. */
    static int emeralds(JobSpec.Trade t, TradeMemory.Offer o) {
        if (!t.buy()) {
            return o.result().getCount();
        }
        return (is(o.costA(), EMERALD) ? o.costA().getCount() : 0) + (is(o.costB(), EMERALD) ? o.costB().getCount() : 0);
    }

    /** Items one trade brings (selling: takes). */
    static int perStep(JobSpec.Trade t, TradeMemory.Offer o) {
        return Math.max(1, t.buy() ? o.result().getCount() : o.costA().getCount());
    }

    /**
     * Whole trades of {@code o} that fit: no more than {@code left} items, and with a highest price never past it.
     *
     * @param spent emeralds the job has paid so far
     */
    static int steps(JobSpec.Trade t, TradeMemory.Offer o, int left, int spent) {
        int per = perStep(t, o);
        int steps = Math.max(0, left) / per;
        int price = emeralds(t, o);
        if (!t.buy() || t.maxPrice() == 0 || price == 0) {
            return steps;
        }
        if (t.each()) {
            return (long) price > (long) t.maxPrice() * per ? 0 : steps;
        }
        return Math.min(steps, Math.max(0, t.maxPrice() - spent) / price);
    }

    static Verdict verdict(JobSpec.Trade t, TradeMemory.Offer o, int left, int spent, boolean stale) {
        if (o.outOfStock() && !stale) {
            return Verdict.OUT_OF_STOCK;
        }
        return perStep(t, o) > left ? Verdict.STEP : steps(t, o, left, spent) == 0 ? Verdict.PRICE : Verdict.OK;
    }

    /** The cheaper offer per item first (selling: the one that pays more). */
    static int byPrice(JobSpec.Trade t, TradeMemory.Offer a, TradeMemory.Offer b) {
        long left = (long) emeralds(t, a) * perStep(t, b);
        long right = (long) emeralds(t, b) * perStep(t, a);
        return t.buy() ? Long.compare(left, right) : Long.compare(right, left);
    }

    /**
     * Every offer that fits, of villagers in {@code dimension} within {@code range} blocks (or of the one the trade names): usable ones first, then the
     * cheapest, then the nearest.
     */
    static List<Choice> order(JobSpec.Trade t, Collection<TradeMemory.Seen> known, ResourceKey<Level> dimension, BlockPos at, int range,
                              int left, int spent, long now) {
        List<Choice> out = new ArrayList<>();
        for (TradeMemory.Seen seen : known) {
            if (!seen.dimension().equals(dimension) || !seen.pos().closerThan(at, range) || t.villager() != null && !t.villager().equals(seen.id())) {
                continue;
            }
            boolean stale = now - seen.seenAt() > RESTOCK_MILLIS;
            for (int i = 0; i < seen.offers().size(); i++) {
                TradeMemory.Offer o = seen.offers().get(i);
                if (fits(t, o)) {
                    Verdict v = verdict(t, o, left, spent, stale);
                    int steps = v == Verdict.OK ? steps(t, o, left, spent) : 0;
                    out.add(new Choice(seen, i, v, stale || o.left() <= 0 ? steps : Math.min(steps, o.left())));
                }
            }
        }
        out.sort(Comparator.comparing((Choice c) -> c.verdict() != Verdict.OK)
                .thenComparing((a, b) -> byPrice(t, a.offer(), b.offer()))
                .thenComparingDouble(c -> c.villager().pos().distSqr(at)));
        return out;
    }

    /** What {@code steps} trades cost, by item id. */
    static Map<String, Integer> payment(TradeMemory.Offer o, int steps) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (ItemStack cost : List.of(o.costA(), o.costB())) {
            if (!cost.isEmpty()) {
                out.merge(Bag.id(cost), cost.getCount() * steps, Integer::sum);
            }
        }
        return out;
    }

    /** How many of {@code steps} trades {@code have} pays for. */
    static int payable(TradeMemory.Offer o, int steps, Map<String, Integer> have) {
        int out = steps;
        for (Map.Entry<String, Integer> one : payment(o, 1).entrySet()) {
            out = Math.min(out, have.getOrDefault(one.getKey(), 0) / one.getValue());
        }
        return out;
    }

    /** What is missing from {@code have} for {@code steps} trades: the first item short, or null when nothing is. */
    static Map.@Nullable Entry<String, Integer> missing(TradeMemory.Offer o, int steps, Map<String, Integer> have) {
        for (Map.Entry<String, Integer> need : payment(o, steps).entrySet()) {
            int short_ = need.getValue() - have.getOrDefault(need.getKey(), 0);
            if (short_ > 0) {
                return Map.entry(need.getKey(), short_);
            }
        }
        return null;
    }
}
