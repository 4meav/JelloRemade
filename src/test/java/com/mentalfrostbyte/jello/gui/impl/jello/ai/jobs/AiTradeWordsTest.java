package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.jobs.TradeDesk;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** "What Jello AI will do" says every step of the plan, and nothing that isn't in it. */
class AiTradeWordsTest {
    private static final BlockPos LIBRARIAN = new BlockPos(10, 64, 10);
    private static final BlockPos FLETCHER = new BlockPos(20, 64, 10);
    private static final AiTradeWords.Names NAMES = new AiTradeWords.Names() {
        @Override
        public String count(String item, int n) {
            return n + " " + item.substring(10) + (n == 1 ? "" : "s");
        }

        @Override
        public String thing(JobSpec.Trade trade, int n) {
            return this.count(trade.item(), n);
        }

        @Override
        public String where(BlockPos pos) {
            return "at " + pos.getX();
        }
    };

    private static JobSpec.Trade buy(int n, boolean sellFirst) {
        return new JobSpec.Trade(true, "minecraft:clock", null, 0, n, 0, false, false, "").withSellFirst(sellFirst);
    }

    private static TradeDesk.Known librarian() {
        return new TradeDesk.Known(UUID.randomUUID(), "Librarian", LIBRARIAN, 10, null, true);
    }

    private static TradeDesk.Plan plan(TradeDesk.Known from, int items, int all, Map<String, Integer> fetch, List<TradeDesk.Sells> sells, String why) {
        return new TradeDesk.Plan(from, items, all, Map.of("minecraft:emerald", all * 10), 0, Map.of(), Map.of(), fetch, sells, why, false);
    }

    @Test
    void everyStepInOrder() {
        assertEquals("Take 8 emeralds from your chests, sell 384 sticks to the fletcher at 20 for 12 emeralds, and buy 2 clocks from the librarian at 10 for 20 emeralds.",
                AiTradeWords.what(buy(2, true), plan(librarian(), 2, 2, Map.of("minecraft:emerald", 8),
                        List.of(new TradeDesk.Sells("minecraft:stick", 384, 12, "Fletcher", FLETCHER)), null), NAMES));
    }

    @Test
    void onlyWhatItDoes() {
        assertEquals("Buy 2 clocks from the librarian at 10 for 20 emeralds.",
                AiTradeWords.what(buy(2, false), plan(librarian(), 2, 2, Map.of(), List.of(), null), NAMES));
    }

    @Test
    void aPartIsPaidForAsAPart() {
        assertEquals("Buy 1 clock from the librarian at 10 for 10 emeralds. That is all it can pay for: 1 of 3.",
                AiTradeWords.what(buy(3, false), plan(librarian(), 1, 3, Map.of(), List.of(), "Short of emeralds"), NAMES));
    }

    @Test
    void cantPay() {
        assertEquals("Short of emeralds. “Get emeralds first” can sell things for them.",
                AiTradeWords.what(buy(2, false), plan(librarian(), 0, 2, Map.of(), List.of(), "Short of emeralds"), NAMES));
        assertEquals("Short of emeralds. Selling what you can spare to the villagers you have met isn’t enough either.",
                AiTradeWords.what(buy(2, true), plan(librarian(), 0, 2, Map.of(), List.of(), "Short of emeralds"), NAMES));
    }

    @Test
    void nobodyKnownYet() {
        assertEquals("Look at what the villagers near you offer, then buy 2 clocks from the cheapest one.",
                AiTradeWords.what(buy(2, false), plan(null, 0, 2, Map.of(), List.of(), null), NAMES));
    }
}
