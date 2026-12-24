package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
        FETCHING, OPENING, TRADING, REROLLING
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
            TradeMemory.Seen v = c.villager();
            out.add(new Known(v.id(), v.professionName(), v.pos(), Math.sqrt(v.pos().distSqr(at)), c.offer(), c.verdict() == TradePick.Verdict.OK));
        }
        return out;
    }
}
