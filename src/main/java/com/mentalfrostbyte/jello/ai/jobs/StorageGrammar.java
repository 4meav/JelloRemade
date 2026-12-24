package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.storage.StorageGroups;
import com.mentalfrostbyte.jello.ai.storage.StorageRoom;
import com.mentalfrostbyte.jello.ai.storage.StorageStore;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The storage part of {@code .ai}: {@code sort [plan]}, {@code storage [set <radius>|sel, look, name, skip, use, rule, forget]},
 * {@code keep [<count> <item>]}, {@code restock [away|auto on|auto off|during on|during off]}. Jobs come out as jobs; the rest as actions with
 * everything looked up, for {@link StorageChat}.
 */
final class StorageGrammar {
    static final int LARGEST_RADIUS = (StorageRoom.MAX_ACROSS - 1) / 2;

    private StorageGrammar() {
    }

    static AiGrammar.Piece piece(String verb, List<String> args, AiGrammar.World world) {
        List<String> a = args.stream().map(s -> s.toLowerCase(Locale.ROOT)).toList();
        return switch (verb) {
            case "sort" -> a.equals(List.of("plan")) ? new AiGrammar.Action("sort", "plan")
                    : a.stream().allMatch(w -> List.of("my", "the", "storage", "room", "chests").contains(w))
                    ? new AiGrammar.Job(new JobSpec.Sort(world.storage()))
                    : new AiGrammar.Error(JelloText.t("ai.cmd.sort.form", "Say sort, or sort plan to see it first"));
            case "restock" -> restock(a);
            case "keep" -> keep(a);
            default -> storage(args, a, world);
        };
    }

    private static AiGrammar.Piece restock(List<String> a) {
        if (a.isEmpty() || a.equals(List.of("away"))) {
            return new AiGrammar.Job(new JobSpec.Restock(List.of(), !a.isEmpty()));
        }
        if (a.size() == 2 && a.getFirst().equals("auto") && List.of("on", "off").contains(a.get(1))) {
            return new AiGrammar.Action("restock", a.get(1));
        }
        if (a.size() == 2 && a.getFirst().equals("during") && List.of("on", "off").contains(a.get(1))) {
            return new AiGrammar.Action("restock", "during " + a.get(1));
        }
        return new AiGrammar.Error(JelloText.t("ai.cmd.restock.form2", "Say restock, restock away, restock auto on or off, or restock during on or off"));
    }

    private static AiGrammar.Piece keep(List<String> a) {
        if (a.isEmpty()) {
            return new AiGrammar.Action("keep", null);
        }
        List<String> out = new ArrayList<>();
        for (String part : String.join(" ", a).replaceFirst(" (on|with) me$", "").split("\\s*,\\s*|\\s+and\\s+")) {
            String[] w = part.split(" ", 2);
            if (w.length < 2 || !w[0].matches("\\d{1,5}")) {
                return new AiGrammar.Error(JelloText.t("ai.cmd.keep.form", "Say it as: keep 64 torches (0 takes it off the list)"));
            }
            String id = one(w[1]);
            if (id == null) {
                return new AiGrammar.Error(AiItems.ids(w[1]).isEmpty() ? JelloText.t("ai.cmd.chest.noItem", "Not an item: {0}", w[1])
                        : JelloText.t("ai.cmd.keep.which", "Name one kind of {0}, such as {1}", w[1],
                        AiItems.ids(w[1]).getFirst().replace("minecraft:", "")));
            }
            out.add(id + "=" + Math.min(Integer.parseInt(w[0]), StorageStore.MOST));
        }
        return new AiGrammar.Action("keep", String.join(",", out));
    }

    /** The one item {@code words} mean; null when there is none, or many ("logs"). */
    static @Nullable String one(String words) {
        List<String> ids = AiItems.ids(words);
        return ids.isEmpty() || AiItems.groupName(ids) != null ? null : ids.getFirst();
    }

    private static AiGrammar.Piece storage(List<String> typed, List<String> a, AiGrammar.World world) {
        if (a.isEmpty()) {
            return new AiGrammar.Action("storage", null);
        }
        AiGrammar.Error form = new AiGrammar.Error(JelloText.t("ai.cmd.storage.form2",
                "Say storage set 12, storage set sel, storage look, storage name, storage skip, storage use, storage rule or storage forget"));
        BlockPos look = world.look();
        AiGrammar.Error lookFirst = new AiGrammar.Error(JelloText.t("ai.storage.lookAt", "Look at a chest, a barrel or a shulker box"));
        switch (a.getFirst()) {
            case "set" -> {
                if (a.size() == 2 && a.get(1).equals("sel")) {
                    JobSpec.Area sel = world.selection();
                    return sel == null ? new AiGrammar.Error(JelloText.t("ai.storage.noSelection", "Choose an area first"))
                            : new AiGrammar.Action("storage", "box " + AiGrammar.coords(sel.corner1()) + " " + AiGrammar.coords(sel.corner2()));
                }
                if (a.size() != 2 || !a.get(1).matches("\\d{1,3}")) {
                    return form;
                }
                int r = Integer.parseInt(a.get(1));
                if (r < 1 || r > LARGEST_RADIUS) {
                    return new AiGrammar.Error(JelloText.t("ai.storage.radius", "1 to {0} blocks around you", LARGEST_RADIUS));
                }
                return new AiGrammar.Action("storage", "around " + r);
            }
            case "name" -> {
                return a.size() < 2 ? form : new AiGrammar.Action("storage", "name " + String.join(" ", typed.subList(1, typed.size())));
            }
            case "look" -> {
                return a.size() == 1 ? new AiGrammar.Job(new JobSpec.Sort(world.storage(), true)) : form;
            }
            case "forget" -> {
                return a.size() == 1 ? new AiGrammar.Action("storage", "forget") : form;
            }
            case "skip", "use" -> {
                return a.size() > 1 ? form : look == null ? lookFirst : new AiGrammar.Action("storage", a.getFirst() + " " + AiGrammar.coords(look));
            }
            case "rule" -> {
                boolean off = a.size() > 2 && a.getLast().equals("off");
                String what = String.join(" ", a.subList(1, off ? a.size() - 1 : a.size()));
                if (what.isEmpty()) {
                    return new AiGrammar.Error(JelloText.t("ai.cmd.storage.ruleForm", "Look at a chest and say storage rule ores, or storage rule cobblestone"));
                }
                String group = StorageGroups.word(what);
                List<String> ids = group != null ? List.of(group) : AiItems.ids(what);
                if (ids.isEmpty()) {
                    return new AiGrammar.Error(JelloText.t("ai.cmd.storage.noGroup", "Not an item or a group: {0}", what));
                }
                return !off && look == null ? lookFirst
                        : new AiGrammar.Action("storage", "rule " + String.join(",", ids) + (off ? "" : " " + AiGrammar.coords(look)));
            }
            default -> {
                return form;
            }
        }
    }

    /** What can follow the words typed so far. */
    static List<String> next(String verb, List<String> done) {
        int n = done.size();
        return switch (verb) {
            case "sort" -> n == 1 ? List.of("plan", "then") : List.of();
            case "restock" -> n == 1 ? List.of("away", "auto", "during", "then")
                    : n == 2 && List.of("auto", "during").contains(done.get(1).toLowerCase(Locale.ROOT)) ? List.of("on", "off") : List.of();
            case "keep" -> n == 1 ? List.of("64", "32", "16", "1") : n == 2 ? List.of("torches", "steak", "bread", "cobblestone") : List.of();
            default -> n == 1 ? List.of("set", "look", "name", "skip", "use", "rule", "forget")
                    : n > 2 ? done.get(1).equalsIgnoreCase("rule") ? List.of("off") : List.of()
                    : switch (done.get(1).toLowerCase(Locale.ROOT)) {
                        case "set" -> List.of("8", "12", "16", "sel");
                        case "rule" -> StorageGroups.ALL;
                        default -> List.of();
                    };
        };
    }
}
