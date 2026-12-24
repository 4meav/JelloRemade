package com.mentalfrostbyte.jello.ai.storage;

import com.mentalfrostbyte.jello.ai.storage.StoragePreview.Reason;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** A plan told container by container: what each is for, why, and what comes and goes. Plain numbers, no game. */
final class SortRows {
    /** More words than this with none of them on the container: it is the one for everything else. */
    private static final int OWN_WORDS = 2;

    /** @param box its number in the plan; the rest as in {@link StoragePreview.Row} */
    record Row(int box, List<String> words, Reason reason, @Nullable String of, List<String> items, int in, int out) {
    }

    private SortRows() {
    }

    /** @param framed by box: the labels an item frame gives it */
    static List<Row> of(StoragePlanner planner, List<StoragePlanner.Box> boxes, List<Set<String>> framed, Map<String, Integer> rules, StoragePlanner.Plan plan) {
        Set<String> known = new HashSet<>();
        for (int b = 0; b < boxes.size(); b++) {
            boxes.get(b).holds().keySet().forEach(k -> known.add(KindBook.idOf(k)));
            plan.target().get(b).keySet().forEach(k -> known.add(KindBook.idOf(k)));
        }
        Set<String> groups = new HashSet<>();
        known.forEach(id -> groups.add(StorageGroups.of(id)));

        List<Row> out = new ArrayList<>();
        for (int b = 0; b < boxes.size(); b++) {
            int box = b;
            StoragePlanner.Box now = boxes.get(b);
            Map<String, Integer> target = plan.target().get(b);
            List<String> words = new ArrayList<>(new TreeMap<>(plan.homes()).entrySet().stream().filter(e -> e.getValue().contains(box))
                    .map(Map.Entry::getKey).filter(w -> now.labels().contains(w) || rules.getOrDefault(w, -1) == box || known.contains(w)
                            || groups.contains(w)).toList());
            words.sort(Comparator.comparing((String w) -> !now.labels().contains(w) && rules.getOrDefault(w, -1) != box) // what the player said first
                    .thenComparingInt(w -> -planner.held(boxes, w)[box]));
            int in = 0;
            int gone = 0;
            Map<String, Integer> items = new TreeMap<>();
            for (Map.Entry<String, Integer> e : target.entrySet()) {
                in += Math.max(0, e.getValue() - now.holds().getOrDefault(e.getKey(), 0));
                items.merge(KindBook.idOf(e.getKey()), e.getValue(), Integer::sum);
            }
            for (Map.Entry<String, Integer> e : now.holds().entrySet()) {
                gone += Math.max(0, e.getValue() - target.getOrDefault(e.getKey(), 0));
            }
            items.values().removeIf(n -> n <= 0);
            if (words.isEmpty() && in == 0 && gone == 0) {
                continue;
            }
            List<String> most = items.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
                    .thenComparing(Map.Entry.comparingByKey())).map(Map.Entry::getKey).toList();
            Reason reason;
            String about = null;
            Set<String> frames = framed.get(b);
            List<String> ruled = words.stream().filter(w -> !now.labels().contains(w) && rules.getOrDefault(w, -1) == box).toList();
            if (!frames.isEmpty()) {
                reason = Reason.FRAME;
                about = frames.iterator().next();
            } else if (!now.labels().isEmpty()) {
                reason = Reason.SIGN;
                about = now.labels().iterator().next();
            } else if (!ruled.isEmpty()) {
                reason = Reason.RULE;
                about = ruled.getFirst();
            } else if (words.size() > OWN_WORDS || words.isEmpty()) {
                reason = Reason.SHARED;
            } else if (now.holds().isEmpty()) {
                reason = Reason.EMPTY;
            } else {
                about = words.getFirst();
                int had = planner.held(boxes, about)[b];
                reason = had == 0 ? Reason.ROOM : had * 2 >= planner.slots(now.holds()) ? Reason.MOSTLY : Reason.SOME;
            }
            out.add(new Row(b, List.copyOf(words), reason, about, most, in, gone));
        }
        out.sort(Comparator.comparing((Row r) -> r.reason() == Reason.SHARED).thenComparingInt(r -> -(r.in() + r.out())).thenComparingInt(Row::box));
        return out;
    }
}
