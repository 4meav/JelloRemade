package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * "Get emeralds first": what a buy sells from the bag when it is short of emeralds, and how much of it. Never tools, armour,
 * enchanted or named items, food, torches, spare building blocks, diamonds or what is on the keep list; and of an item
 * that comes in both kinds, neither. Only sums on what is remembered of villagers, no game state.
 */
final class SellFirst {
    private static final String DIAMOND = "minecraft:diamond";
    /** Sold only when everything else isn't enough. */
    private static final Set<String> LAST = Set.of("minecraft:iron_ingot", "minecraft:gold_ingot");

    private SellFirst() {
    }

    /** Some of one item, sold to the villager that pays the most for it: {@code steps} whole trades. */
    record Sale(TradePick.Choice to, String item, int steps) {
        int count() {
            return this.steps * Math.max(1, this.to.offer().costA().getCount());
        }

        int emeralds() {
            return this.steps * this.to.offer().result().getCount();
        }

        /** As a job of its own. */
        JobSpec.Trade spec() {
            return sell(this.item, this.count());
        }
    }

    /**
     * What a buy does about its price.
     *
     * @param steps whole trades that can be paid after the sales (0: selling doesn't help)
     * @param sales what to sell for that, in order; empty when nothing has to be
     */
    record Plan(int steps, List<Sale> sales) {
        int emeralds() {
            return this.sales.stream().mapToInt(Sale::emeralds).sum();
        }
    }

    private static JobSpec.Trade sell(String item, int count) {
        return new JobSpec.Trade(false, item, null, 0, count, 0, false, false, TradeWords.label(item, null, 0, count));
    }

    /** What in {@code bag} may be sold, by item id. {@code pays}: what the buy itself is paid with. */
    static Map<String, Integer> spare(Iterable<ItemStack> bag, Set<String> keep, Set<String> pays) {
        Map<String, Integer> out = new HashMap<>();
        Set<String> not = new HashSet<>(keep);
        not.addAll(pays);
        not.add(DIAMOND);
        not.add(TradePick.EMERALD);
        for (ItemStack stack : bag) {
            if (stack.isEmpty()) {
                continue;
            }
            if (own(stack)) {
                not.add(Bag.id(stack)); // the trade screen would take either of the two
            }
            out.merge(Bag.id(stack), stack.getCount(), Integer::sum);
        }
        out.keySet().removeAll(not);
        return out;
    }

    /** The player's own, whatever a villager pays for it. */
    static boolean own(ItemStack stack) {
        return Bag.keeps(stack) || stack.has(DataComponents.MAX_DAMAGE) || stack.has(DataComponents.CUSTOM_NAME)
                || !stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().isEmpty() // every item has an empty one
                || !stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty()
                || !stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty()
                || !stack.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY).isEmpty()
                || !stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).equals(ItemContainerContents.EMPTY);
    }

    /**
     * How a buy of {@code steps} trades of {@code offer} gets paid: with {@code have} (the bag and chests), and by selling
     * from {@code spare} no more than that takes. When even that isn't enough for all, for as many trades as it is.
     */
    static Plan plan(TradeMemory.Offer offer, int steps, Map<String, Integer> have, Map<String, Integer> spare, Collection<TradeMemory.Seen> known,
                     ResourceKey<Level> dimension, BlockPos at, int range, long now) {
        int already = TradePick.payable(offer, steps, have);
        int each = TradePick.payment(offer, 1).getOrDefault(TradePick.EMERALD, 0);
        if (already == steps || each == 0) {
            return new Plan(already, List.of());
        }
        Map<String, Integer> rich = new HashMap<>(have);
        rich.put(TradePick.EMERALD, Integer.MAX_VALUE);
        int most = TradePick.payable(offer, steps, rich); // the rest of the price (a book) has to be there
        int has = have.getOrDefault(TradePick.EMERALD, 0);
        List<Sale> all = sales(spare, known, dimension, at, range, most * each - has, now);
        int after = Math.min(most, (has + all.stream().mapToInt(Sale::emeralds).sum()) / each);
        if (after <= already) {
            return new Plan(already, List.of());
        }
        return new Plan(after, sales(spare, known, dimension, at, range, after * each - has, now));
    }

    /** What to sell for {@code need} emeralds: what brings the most first, so few villagers are visited; metals last. */
    private static List<Sale> sales(Map<String, Integer> spare, Collection<TradeMemory.Seen> known, ResourceKey<Level> dimension, BlockPos at, int range,
                                    int need, long now) {
        List<Sale> can = new ArrayList<>();
        spare.forEach((item, count) -> TradePick.order(sell(item, count), known, dimension, at, range, count, 0, now).stream()
                .filter(c -> c.verdict() == TradePick.Verdict.OK).findFirst().ifPresent(c -> can.add(new Sale(c, item, c.steps()))));
        can.sort(Comparator.comparing((Sale s) -> LAST.contains(s.item())).thenComparing(s -> -s.emeralds()).thenComparing(Sale::item));
        List<Sale> out = new ArrayList<>();
        int left = need;
        for (Sale s : can) {
            if (left <= 0) {
                break;
            }
            int per = Math.max(1, s.to().offer().result().getCount());
            Sale some = new Sale(s.to(), s.item(), Math.min(s.steps(), (left + per - 1) / per));
            out.add(some);
            left -= some.emeralds();
        }
        return out;
    }

    /** {@code sales} as counts by item id. */
    static Map<String, Integer> items(List<Sale> sales) {
        Map<String, Integer> out = new LinkedHashMap<>();
        sales.forEach(s -> out.merge(s.item(), s.count(), Integer::sum));
        return out;
    }
}
