package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.storage.StorageGroups;
import com.mentalfrostbyte.jello.ai.storage.StoragePreview;
import com.mentalfrostbyte.jello.ai.storage.StorageView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/** What the Storage screen (boards R7 to R9) calls things, and what it makes of a container's contents. */
final class AiStorageWords {
    /** This full a container shows "Nearly full". */
    static final float NEARLY = 0.9F;

    private AiStorageWords() {
    }

    /**
     * What a container is, by its labels and rules, else by what fills most of it.
     *
     * @param words the ids and groups it is for; empty for a mix of things, an empty one, and one never opened
     * @param messy most of what is in it, of three kinds or more, belongs somewhere else
     */
    record Look(List<String> words, boolean messy) {
        /** @param max an item's full stack */
        static Look of(Collection<String> labels, Collection<String> rules, Map<String, Integer> items, ToIntFunction<String> max) {
            Map<String, Integer> slots = new TreeMap<>();
            Map<String, Integer> byGroup = new TreeMap<>();
            items.forEach((id, n) -> {
                int s = (n + Math.max(1, max.applyAsInt(id)) - 1) / Math.max(1, max.applyAsInt(id));
                slots.put(id, s);
                byGroup.merge(StorageGroups.of(id), s, Integer::sum);
            });
            int used = slots.values().stream().mapToInt(Integer::intValue).sum();
            Collection<String> said = !labels.isEmpty() ? labels : rules;
            if (!said.isEmpty()) {
                Set<String> all = new HashSet<>(labels);
                all.addAll(rules);
                int fits = slots.entrySet().stream().filter(e -> all.contains(e.getKey()) || all.contains(StorageGroups.of(e.getKey())))
                        .mapToInt(Map.Entry::getValue).sum();
                List<String> words = new ArrayList<>(said);
                words.sort(Comparator.comparing((String w) -> w.contains(":"))); // a group says more than an item
                return new Look(List.copyOf(words), items.size() >= 3 && fits * 2 < used);
            }
            String most = byGroup.entrySet().stream().max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())))
                    .map(Map.Entry::getKey).orElse(null);
            if (most != null && byGroup.get(most) * 2 >= used) {
                return new Look(List.of(most), false);
            }
            return new Look(List.of(), items.size() >= 3);
        }
    }

    /** "Ores", "Iron Ingot". */
    static String word(String word) {
        return word.contains(":") ? AiKit.itemName(word) : StorageGroups.name(word);
    }

    /** "Ores", "Ores and Food", "Ores, Food and more". */
    static String words(List<String> words) {
        return switch (words.size()) {
            case 0 -> t("ai.store.mixed", "Mixed");
            case 1 -> word(words.getFirst());
            case 2 -> t("ai.store.two", "{0} and {1}", word(words.get(0)), word(words.get(1)));
            default -> t("ai.store.many", "{0}, {1} and more", word(words.get(0)), word(words.get(1)));
        };
    }

    /** "Iron Ingot, coal, copper ingot": the most first. */
    static String some(Map<String, Integer> items, UnaryOperator<String> name) {
        List<String> ids = items.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
                .thenComparing(Map.Entry.comparingByKey())).limit(3).map(e -> name.apply(e.getKey())).toList();
        StringBuilder out = new StringBuilder();
        for (String id : ids) {
            out.append(out.isEmpty() ? id : ", " + AiWords.lowerName(id));
        }
        return out.toString();
    }

    /** "812", "4.2k", "38k", "1.2M". */
    static String brief(long n) {
        return n < 1000 ? Long.toString(n) : n < 10_000 ? cut(n / 100) + "k" : n < 1_000_000 ? n / 1000 + "k" : cut(n / 100_000) + "M";
    }

    /** {@code tenths} as "4.2", a whole number as "4". */
    private static String cut(long tenths) {
        return tenths % 10 == 0 ? Long.toString(tenths / 10) : JelloNumbers.decimal(tenths / 10.0, 1);
    }

    /** What a row of the sort is called. */
    static String title(StoragePreview.Row row) {
        return row.reason() == StoragePreview.Reason.SHARED ? t("ai.store.else", "Everything else") : words(row.words());
    }

    /** Why it gets that. */
    static String why(StoragePreview.Row row) {
        String of = row.of() == null ? "" : word(row.of());
        return switch (row.reason()) {
            case FRAME -> t("ai.store.why.frame", "Has {0} in an item frame", AiWords.lowerName(of));
            case SIGN -> t("ai.store.why.sign", "Its sign says {0}", of);
            case RULE -> t("ai.store.why.rule", "Your rule");
            case MOSTLY -> t("ai.store.why.mostly", "Mostly {0} already", AiWords.lower(of));
            case EMPTY -> t("ai.store.why.empty", "Was empty");
            case SOME -> t("ai.store.why.some", "Has some of it already");
            case ROOM -> t("ai.store.why.room", "Has room");
            case SHARED -> t("ai.store.why.shared", "What has no chest of its own");
        };
    }

    /** The headline over the switches of Keep on me. */
    static String nowTitle(List<StorageView.Keep> keep) {
        long shorts = keep.stream().filter(k -> k.have() < k.count()).count();
        return keep.isEmpty() ? t("ai.store.now.none", "Nothing on the list yet") : shorts == 0 ? t("ai.store.now.all", "You have all of it")
                : shorts == 1 ? t("ai.store.now.one", "1 thing is short") : t("ai.store.now.many", "{0} things are short", shorts);
    }

    /**
     * Where the missing things are: "3 are in Main storage, 18 m away. Ender Pearl: only 14 there."
     *
     * @param room the storage room's name, null without one
     * @param far  blocks to it
     */
    static String nowBody(List<StorageView.Keep> keep, @Nullable String room, double far, UnaryOperator<String> name) {
        if (keep.isEmpty()) {
            return t("ai.store.now.add", "Add what you always want on you. Jello AI fetches what is missing.");
        }
        int inRoom = 0;
        int elsewhere = 0;
        List<String> rest = new ArrayList<>();
        for (StorageView.Keep k : keep) {
            int missing = k.count() - k.have();
            if (missing <= 0) {
                continue;
            }
            if (room != null && k.inRoom() >= missing) {
                inRoom++;
            } else if (k.stored() >= missing) {
                elsewhere++;
            } else if (k.stored() > 0) {
                rest.add(t("ai.store.now.only", "{0}: only {1} there.", name.apply(k.item()), AiWords.num(k.stored())));
            } else {
                rest.add(t("ai.store.now.nowhere", "{0}: in no chest Jello knows.", name.apply(k.item())));
            }
        }
        List<String> out = new ArrayList<>();
        if (inRoom > 0 && room != null) {
            out.add(far < 1.0 ? inRoom == 1 ? t("ai.store.now.here_one", "1 is in {0}, right here.", room)
                    : t("ai.store.now.here", "{0} are in {1}, right here.", inRoom, room)
                    : inRoom == 1 ? t("ai.store.now.room_one", "1 is in {0}, {1} away.", room, AiWords.distance(far))
                    : t("ai.store.now.room", "{0} are in {1}, {2} away.", inRoom, room, AiWords.distance(far)));
        }
        if (elsewhere > 0) {
            out.add(elsewhere == 1 ? t("ai.store.now.other_one", "1 is in another chest near by.") : t("ai.store.now.other", "{0} are in other chests near by.", elsewhere));
        }
        out.addAll(rest);
        return out.isEmpty() ? t("ai.store.now.fine", "Nothing to fetch.") : String.join(" ", out);
    }
}
