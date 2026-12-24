package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.storage.Storage;
import com.mentalfrostbyte.jello.ai.storage.StorageGroups;
import com.mentalfrostbyte.jello.ai.storage.StoragePreview;
import com.mentalfrostbyte.jello.ai.storage.StorageView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Answers the storage lines of {@code .ai} that start no job ({@link StorageGrammar}). */
final class StorageChat {
    /** Lines of a list before "and more". */
    private static final int LINES = 10;

    private StorageChat() {
    }

    static void act(AiGrammar.Action action, Consumer<String> say) {
        String arg = action.arg();
        switch (action.verb()) {
            case "sort" -> preview(say);
            case "restock" -> {
                if (arg != null && arg.startsWith("during ")) {
                    boolean during = arg.endsWith(" on");
                    String not = Storage.set(com.mentalfrostbyte.jello.ai.storage.StorageSwitch.RESTOCK_DURING, during);
                    say.accept(not != null ? not : during ? JelloText.t("ai.restock.duringOn", "Long jobs fetch what runs out from your storage room.")
                            : JelloText.t("ai.restock.duringOff", "Long jobs go on with what they have."));
                    return;
                }
                boolean on = "on".equals(arg);
                String no = Storage.setRestockFirst(on);
                say.accept(no != null ? no : on ? JelloText.t("ai.restock.autoOn", "Jobs fetch what is missing before they start.")
                        : JelloText.t("ai.restock.autoOff", "Jobs start with what you have."));
            }
            case "keep" -> keep(arg, say);
            default -> storage(arg, say);
        }
    }

    // ---- sort plan ----

    private static void preview(Consumer<String> say) {
        StoragePreview p = Storage.preview();
        if (p.problem() != null) {
            say.accept(p.problem());
            return;
        }
        if (p.moves().isEmpty()) {
            say.accept(JelloText.t("ai.storage.planNothing", "Nothing to move in the chests you have opened."));
        } else {
            say.accept(JelloText.t("ai.storage.plan", "{0} items to move. Trips: {1}.", AiWords.num(p.items()), p.trips()));
            Map<BlockPos, Map<String, Integer>> to = new LinkedHashMap<>();
            for (StoragePreview.Move m : p.moves()) {
                to.computeIfAbsent(m.to(), k -> new TreeMap<>()).merge(m.item(), m.count(), Integer::sum);
            }
            List<String> lines = new ArrayList<>();
            to.forEach((pos, items) -> lines.add(JelloText.t("ai.storage.planLine", "To {0}: {1}", at(pos), SortJob.items(items))));
            list(lines, say);
        }
        if (p.neverOpened() > 0) {
            say.accept(JelloText.t("ai.storage.never", "{0} never opened: the sort opens every one first, so it may come out differently.", p.neverOpened()));
        }
    }

    // ---- keep ----

    private static void keep(@Nullable String arg, Consumer<String> say) {
        if (arg != null) {
            for (String one : arg.split(",")) {
                int cut = one.indexOf('=');
                String item = one.substring(0, cut);
                int count = Integer.parseInt(one.substring(cut + 1));
                String no = Storage.setKeep(item, count);
                say.accept(no != null ? no : count > 0 ? JelloText.t("ai.keep.set", "Keeps {0} {1} on you.", count, GoalPlan.itemName(item))
                        : JelloText.t("ai.keep.off", "No longer keeps {0} on you.", GoalPlan.itemName(item)));
            }
            return;
        }
        StorageView view = Storage.view();
        if (view.keep().isEmpty()) {
            say.accept(RestockJob.noList());
        }
        for (StorageView.Keep k : view.keep()) {
            say.accept(JelloText.t("ai.keep.line", "{0} {1}: you have {2}, {3} in chests.", k.count(), GoalPlan.itemName(k.item()), k.have(), k.stored()));
        }
    }

    // ---- storage ----

    private static void storage(@Nullable String arg, Consumer<String> say) {
        if (arg == null) {
            view(say);
            return;
        }
        String[] w = arg.split(" ");
        String no = switch (w[0]) {
            case "around" -> Storage.setRoom(Integer.parseInt(w[1]));
            case "box" -> Storage.setRoom(pos(w, 1), pos(w, 4));
            case "name" -> Storage.rename(arg.substring("name ".length()));
            case "skip", "use" -> Storage.leaveOut(pos(w, 1), w[0].equals("skip"));
            case "rule" -> rule(w);
            default -> {
                Storage.forgetRoom();
                yield null;
            }
        };
        if (no != null) {
            say.accept(no);
            return;
        }
        switch (w[0]) {
            case "around", "box" -> {
                StorageView v = Storage.view();
                say.accept(JelloText.t("ai.storage.set", "{0} is set: {1} chests, barrels and shulker boxes, {2} never opened.", Storage.label(),
                        v.containers().stream().filter(c -> !c.leftOut()).count(), v.neverOpened()));
            }
            case "skip" -> say.accept(JelloText.t("ai.storage.skip", "Left out: Jello won't open or fill that one."));
            case "use" -> say.accept(JelloText.t("ai.storage.use", "In use again."));
            case "rule" -> say.accept(w.length > 2 ? JelloText.t("ai.storage.rule", "Rule set. In the one at {1}: {0}.", names(w[1]), at(pos(w, 2)))
                    : JelloText.t("ai.storage.ruleOff", "No rule for {0} any more.", names(w[1])));
            case "name" -> say.accept(JelloText.t("ai.storage.named", "Your storage room is called {0}.", Storage.label()));
            default -> say.accept(JelloText.t("ai.storage.forgot", "No storage room here any more. Nothing in it was moved."));
        }
    }

    private static @Nullable String rule(String[] w) {
        BlockPos to = w.length > 2 ? pos(w, 2) : null;
        for (String what : w[1].split(",")) {
            String no = Storage.setRule(what, to);
            if (no != null) {
                return no;
            }
        }
        return null;
    }

    private static void view(Consumer<String> say) {
        StorageView v = Storage.view();
        if (v.room() == null) {
            say.accept(Storage.noRoom());
            return;
        }
        long used = v.containers().stream().filter(c -> !c.leftOut()).count();
        say.accept(JelloText.t("ai.storage.view", "{0}: {1} containers, {2} of {3} slots free, {4} never opened.", v.room().name(), used, v.freeSlots(),
                v.slots(), v.neverOpened()));
        if (!v.loaded()) {
            say.accept(JelloText.t("ai.storage.partly", "A part of it is too far away to see."));
        }
        List<String> lines = new ArrayList<>();
        v.totals().forEach(t -> lines.add(AiWords.num(t.count()) + " " + GoalPlan.itemName(t.item())));
        list(lines, say);
    }

    private static void list(List<String> lines, Consumer<String> say) {
        lines.subList(0, Math.min(LINES, lines.size())).forEach(say);
        if (lines.size() > LINES) {
            say.accept(JelloText.t("ai.storage.andMore", "and {0} more kinds", lines.size() - LINES));
        }
    }

    /** "Ores", or the items' names. */
    private static String names(String ids) {
        List<String> all = List.of(ids.split(","));
        String group = AiItems.groupName(all);
        return group != null ? group : String.join(", ", all.stream().map(id -> id.contains(":") ? GoalPlan.itemName(id) : StorageGroups.name(id)).toList());
    }

    private static String at(BlockPos p) {
        return p.getX() + ", " + p.getY() + ", " + p.getZ();
    }

    private static BlockPos pos(String[] w, int from) {
        return new BlockPos(Integer.parseInt(w[from]), Integer.parseInt(w[from + 1]), Integer.parseInt(w[from + 2]));
    }
}
