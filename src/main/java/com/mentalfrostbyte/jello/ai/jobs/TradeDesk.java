package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * Trading for a screen to read (CR-B5-AI-TRADE). {@link #read} makes a job from words, {@link #offers} lists who is known to
 * trade it, and {@link #view} is the trade that runs now. Starting, queueing, pausing and stopping go through
 * {@link JelloAi} like every job: {@code JelloAi.get().start(trade)}. Client thread only.
 */
public final class TradeDesk {
    private TradeDesk() {
    }

    /** What a running trade does now. */
    public enum Step {
        WALKING,
        /** Getting what it pays with (or sells) from a chest. */
        FETCHING,
        /** Selling things for the emeralds it is short of ("Get emeralds first"). */
        SELLING, OPENING, TRADING, REROLLING
    }

    /**
     * A running trade.
     *
     * @param done     items bought or sold so far
     * @param wanted   items in all (0 until it has counted the bag, when everything is sold)
     * @param spent    what buying has cost so far, by item id
     * @param gained   what selling has brought so far, by item id
     * @param villager where the villager is that it goes to or stands at, or null
     * @param rerolls  how often it has rerolled a librarian
     */
    public record View(JobSpec.Trade trade, Step step, int done, int wanted, Map<String, Integer> spent, Map<String, Integer> gained,
                       @Nullable BlockPos villager, int rerolls) {
    }

    /**
     * An offer of a villager that is known, for one trade.
     *
     * @param profession its profession in the player's language
     * @param usable     in stock, and inside the count and the highest price
     */
    public record Known(UUID villager, String profession, BlockPos pos, double distance, TradeMemory.Offer offer, boolean usable) {
    }

    /** Something a buy sells first, and to whom. */
    public record Sells(String item, int count, int emeralds, String profession, BlockPos pos) {
    }

    /**
     * What a trade would do if it started now, by what is known: the same picks and sums the job makes.
     *
     * @param from     the villager it goes to first, or null when no known one will do
     * @param items    how many it can trade there
     * @param all      how many it would, if nothing was short
     * @param cost     what {@code all} costs, by item id (selling: the items it takes)
     * @param gets     selling: the emeralds {@code items} bring
     * @param have     what the bag holds of what is in {@code cost}
     * @param chests   what known chests hold of it
     * @param fetch    what it takes from chests first, by item id
     * @param sells    what it sells before that ("Get emeralds first")
     * @param why      why {@code from} is null or {@code items} is 0, or null
     * @param reroll   it would reroll a librarian, as no known villager will do
     */
    public record Plan(@Nullable Known from, int items, int all, Map<String, Integer> cost, int gets, Map<String, Integer> have, Map<String, Integer> chests,
                       Map<String, Integer> fetch, List<Sells> sells, @Nullable String why, boolean reroll) {
    }

    /** {@link Plan} for {@code trade} in the world the player is in; null outside one. */
    public static @Nullable Plan plan(JobSpec.Trade trade) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return null;
        }
        BlockPos at = mc.player.blockPosition();
        var dim = mc.level.dimension();
        long now = System.currentTimeMillis();
        Map<String, Integer> bag = Bag.counts(mc.player.getInventory());
        ToIntFunction<String> stock = id -> TradeJob.stocked(mc.level, mc.player, id, Set.of());
        String counted = trade.buy() ? TradePick.EMERALD : trade.item();
        int have = bag.getOrDefault(counted, 0);
        int count = trade.count() > 0 ? trade.count() : have > 0 ? have : stock.applyAsInt(counted);
        List<TradePick.Choice> known = TradePick.order(trade, TradeMemory.all(), dim, at, TradeJob.RANGE, count, 0, now);
        Plan short_ = null;
        for (TradePick.Choice c : known) {
            if (c.verdict() != TradePick.Verdict.OK) {
                break; // the usable ones come first
            }
            Map<String, Integer> cost = TradePick.payment(c.offer(), c.steps());
            Map<String, Integer> with = new HashMap<>(bag);
            Map<String, Integer> has = new LinkedHashMap<>();
            Map<String, Integer> chests = new LinkedHashMap<>();
            cost.keySet().forEach(id -> {
                has.put(id, bag.getOrDefault(id, 0));
                chests.put(id, stock.applyAsInt(id));
                with.merge(id, chests.get(id), Integer::sum);
            });
            SellFirst.Plan pay = trade.sellFirst()
                    ? SellFirst.plan(c.offer(), c.steps(), with, TradeJob.spare(mc.player, keep(), c.offer()), TradeMemory.all(), dim, at, TradeJob.RANGE, now)
                    : new SellFirst.Plan(TradePick.payable(c.offer(), c.steps(), with), List.of());
            Map<String, Integer> fetch = new LinkedHashMap<>();
            TradePick.payment(c.offer(), pay.steps()).forEach((id, n) -> {
                int more = Math.min(n - has.get(id), chests.get(id));
                if (more > 0) {
                    fetch.put(id, more);
                }
            });
            List<Sells> sells = pay.sales().stream().map(s -> new Sells(s.item(), s.count(), s.emeralds(), s.to().villager().professionName(),
                    s.to().villager().pos())).toList();
            int per = TradePick.perStep(trade, c.offer());
            Map.Entry<String, Integer> missing = TradePick.missing(c.offer(), Math.max(1, pay.steps()), with);
            Plan plan = new Plan(known(c, at), pay.steps() * per, c.steps() * per, cost, trade.buy() ? 0 : pay.steps() * TradePick.emeralds(trade, c.offer()), has, chests,
                    fetch, sells, pay.steps() > 0 || missing == null ? null : JelloText.t("ai.trade.missing", "{0} missing", TradeWords.amounts(Map.ofEntries(missing))), false);
            if (pay.steps() > 0) {
                return plan;
            }
            short_ = short_ == null ? plan : short_;
        }
        if (short_ != null) {
            return short_;
        }
        return new Plan(null, 0, count, Map.of(), 0, Map.of(counted, have), Map.of(counted, stock.applyAsInt(counted)), Map.of(), List.of(), known.isEmpty() ? null : TradeJob.refusal(trade, known.getFirst()), trade.reroll());
    }

    private static Map<String, Integer> keep() {
        var store = com.mentalfrostbyte.jello.ai.storage.StorageStore.current();
        return store == null ? Map.of() : store.keep();
    }

    private static Known known(TradePick.Choice c, BlockPos at) {
        TradeMemory.Seen v = c.villager();
        return new Known(v.id(), v.professionName(), v.pos(), Math.sqrt(v.pos().distSqr(at)), c.offer(), c.verdict() == TradePick.Verdict.OK);
    }

    /** The farthest a known villager may be, in blocks. */
    public static int range() {
        return TradeJob.RANGE;
    }

    /** What a sold-out offer is worth after so long: villagers restock twice a day. */
    public static boolean mayBeRestocked(TradeMemory.Seen villager, long now) {
        return now - villager.seenAt() > TradePick.RESTOCK_MILLIS;
    }

    /** Why a librarian can't be rerolled for a book now, or null. */
    public static @Nullable String noReroll() {
        Minecraft mc = Minecraft.getInstance();
        if (JelloAi.get().legit()) {
            return JelloText.t("ai.trade.notLegit", "Trading runs in Jello, not in Jello Legit");
        }
        return mc.player != null && mc.level != null && Bag.counts(mc.player.getInventory()).getOrDefault("minecraft:lectern", 0)
                + TradeJob.stocked(mc.level, mc.player, "minecraft:lectern", Set.of()) == 0
                ? JelloText.t("ai.trade.needsLectern", "Rerolling needs a spare lectern in your bag") : null;
    }

    /** How often a librarian is rerolled at most. */
    public static int mostRerolls() {
        return TradeJob.REROLLS;
    }

    /** "80 emeralds", "1 emerald and 1 book". */
    public static String amounts(Map<String, Integer> items) {
        return TradeWords.amounts(items);
    }

    /** What one item of the trade is called in a sentence: "Mending book", "ender pearl". */
    public static String thing(JobSpec.Trade trade) {
        return TradeWords.thing(trade.item(), trade.enchantment(), trade.level());
    }

    /** "16 ender pearls", "mending book for 20 reroll" as a trade, or the reason it is none. */
    public static TradeWords.Read read(boolean buy, String typed) {
        return TradeWords.parse(buy, typed);
    }

    /** The trade that runs now, also as a step of a goal; null when none does. */
    public static @Nullable View view() {
        TradeJob job = TradeJob.running();
        return job == null ? null : job.view();
    }

    /** Known villagers in this dimension that sell (or buy) it, the one the job would go to first. */
    public static List<Known> offers(JobSpec.Trade trade) {
        Minecraft mc = Minecraft.getInstance();
        List<Known> out = new ArrayList<>();
        if (mc.player == null || mc.level == null) {
            return out;
        }
        BlockPos at = mc.player.blockPosition();
        int count = trade.count() > 0 ? trade.count() : Math.max(1, Bag.counts(mc.player.getInventory()).getOrDefault(trade.item(), 0));
        for (TradePick.Choice c : TradePick.order(trade, TradeMemory.all(), mc.level.dimension(), at, TradeJob.RANGE, count, 0, System.currentTimeMillis())) {
            out.add(known(c, at));
        }
        return out;
    }
}
