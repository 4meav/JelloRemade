package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.jobs.TradeDesk;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** "What Jello AI will do" on the Trade screen, from the plan the trade job would make now. */
final class AiTradeWords {
    static final String EMERALD = "minecraft:emerald";

    private AiTradeWords() {
    }

    /** How things and places are called. */
    interface Names {
        /** "384 sticks", "1 emerald". */
        String count(String item, int n);

        /** What is traded: "2 Mending books". */
        String thing(JobSpec.Trade trade, int n);

        /** "in Village", "at 412 64 −180". */
        String where(BlockPos pos);
    }

    static String what(JobSpec.Trade trade, TradeDesk.Plan plan, Names names) {
        TradeDesk.Known from = plan.from();
        if (from == null) {
            String look = trade.buy() ? JelloText.t("ai.trade.do.look", "Look at what the villagers near you offer, then buy {0} from the cheapest one.",
                    names.thing(trade, plan.all()))
                    : JelloText.t("ai.trade.do.lookSell", "Look at what the villagers near you want, then sell {0} to the one that pays the most.", names.thing(trade, plan.all()));
            return plan.why() == null ? look : plan.why() + ". " + (trade.villager() != null ? ""
                    : JelloText.t("ai.trade.do.lookFirst", "It still looks at the villagers near you that it doesn’t know, and stops if none is better."));
        }
        if (plan.items() == 0) {
            return plan.why() == null ? "" : plan.why() + ". " + (!trade.buy() ? "" : trade.sellFirst()
                    ? JelloText.t("ai.trade.do.sellNotEnough", "Selling what you can spare to the villagers you have met isn’t enough either.")
                    : JelloText.t("ai.trade.do.trySelling", "“Get emeralds first” can sell things for them."));
        }
        List<String> parts = new ArrayList<>();
        if (!plan.fetch().isEmpty()) {
            parts.add(JelloText.t("ai.trade.do.take", "take {0} from your chests", counts(plan.fetch(), names)));
        }
        for (TradeDesk.Sells s : plan.sells()) {
            parts.add(JelloText.t("ai.trade.do.sellFirst", "sell {0} to the {1} {2} for {3}", names.count(s.item(), s.count()), AiWords.lowerName(s.profession()),
                    names.where(s.pos()), names.count(EMERALD, s.emeralds())));
        }
        if (trade.buy()) {
            Map<String, Integer> cost = new LinkedHashMap<>();
            plan.cost().forEach((id, n) -> cost.put(id, (int) ((long) n * plan.items() / plan.all())));
            parts.add(JelloText.t("ai.trade.do.buy", "buy {0} from the {1} {2} for {3}", names.thing(trade, plan.items()), AiWords.lowerName(from.profession()),
                    names.where(from.pos()), counts(cost, names)));
        } else {
            parts.add(JelloText.t("ai.trade.do.sell", "sell {0} to the {1} {2} for {3}", names.thing(trade, plan.items()), AiWords.lowerName(from.profession()),
                    names.where(from.pos()), names.count(EMERALD, plan.gets())));
        }
        String all = parts.size() == 1 ? parts.getFirst()
                : JelloText.t("ai.trade.do.and", "{0}, and {1}", String.join(", ", parts.subList(0, parts.size() - 1)), parts.getLast());
        String line = all.substring(0, 1).toUpperCase(Locale.ROOT) + all.substring(1) + ".";
        return plan.items() < plan.all() ? line + " " + JelloText.t("ai.trade.do.partly", "That is all it can pay for: {0} of {1}.", AiWords.num(plan.items()),
                AiWords.num(plan.all())) : line;
    }

    /** "36 emeralds, 2 books". */
    static String counts(Map<String, Integer> items, Names names) {
        List<String> out = new ArrayList<>();
        items.forEach((id, n) -> out.add(names.count(id, n)));
        return String.join(", ", out);
    }
}
