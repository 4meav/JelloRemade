package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Item words a player types ("cobble", "iron", "logs", "torches") as item ids, for chat's put and take and Tell Jello. */
public final class AiItems {
    private static final Map<String, List<String>> SHORT = Map.ofEntries(
            Map.entry("cobble", List.of("cobblestone")),
            Map.entry("iron", List.of("iron_ingot", "raw_iron")),
            Map.entry("gold", List.of("gold_ingot", "raw_gold")),
            Map.entry("copper", List.of("copper_ingot", "raw_copper")),
            Map.entry("netherite", List.of("netherite_ingot")),
            Map.entry("lapis", List.of("lapis_lazuli")),
            Map.entry("debris", List.of("ancient_debris")),
            Map.entry("redstone_dust", List.of("redstone")),
            Map.entry("steak", List.of("cooked_beef")),
            Map.entry("seed", List.of("wheat_seeds")));

    private AiItems() {
    }

    /** The ids {@code words} mean, first choice first; empty when no item is called that. */
    public static List<String> ids(String words) {
        String w = words.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (w.startsWith("minecraft:")) {
            w = w.substring("minecraft:".length());
        }
        if (w.isEmpty()) {
            return List.of();
        }
        if (w.matches("blocks?_of_.+")) { // "blocks of iron"
            w = w.substring(w.indexOf("_of_") + 4) + "_block";
        }
        Set<String> out = new LinkedHashSet<>();
        for (String form : forms(w)) {
            for (String id : SHORT.getOrDefault(form, List.of(form))) {
                if (exists(id)) {
                    out.add(id.contains(":") ? id : "minecraft:" + id);
                }
            }
            if (!out.isEmpty()) {
                if (form.endsWith("_ore") && exists("deepslate_" + form)) {
                    out.add("minecraft:deepslate_" + form);
                }
                return List.copyOf(out);
            }
            String group = groupOf(form);
            if (group != null) {
                return group(group);
            }
        }
        return List.of();
    }

    /** A typed word and what it may be the plural of: "torches" → torches, torche, torch. */
    public static List<String> forms(String word) {
        List<String> out = new ArrayList<>(List.of(word));
        if (word.endsWith("ies")) {
            out.add(word.substring(0, word.length() - 3) + "y");
        }
        if (word.endsWith("ves")) {
            out.add(word.substring(0, word.length() - 3) + "f");
        }
        if (word.endsWith("s") && !word.endsWith("ss")) {
            out.add(word.substring(0, word.length() - 1));
        }
        if (word.endsWith("es")) {
            out.add(word.substring(0, word.length() - 2));
        }
        return out;
    }

    /** "logs" when {@code ids} is all of one kind, else null: a card says that instead of nine names. */
    public static @Nullable String groupName(List<String> ids) {
        if (ids.size() < 3) {
            return null;
        }
        for (String g : List.of("logs", "planks", "ores", "pickaxes", "axes", "shovels", "swords", "wool", "saplings", "food")) {
            if (group(g).equals(ids)) {
                return switch (g) {
                    case "logs" -> JelloText.t("ai.items.logs", "logs");
                    case "planks" -> JelloText.t("ai.items.planks", "planks");
                    case "ores" -> JelloText.t("ai.items.ores", "ores");
                    case "pickaxes" -> JelloText.t("ai.items.pickaxes", "pickaxes");
                    case "axes" -> JelloText.t("ai.items.axes", "axes");
                    case "shovels" -> JelloText.t("ai.items.shovels", "shovels");
                    case "swords" -> JelloText.t("ai.items.swords", "swords");
                    case "wool" -> JelloText.t("ai.items.wool", "wool");
                    case "saplings" -> JelloText.t("ai.items.saplings", "saplings");
                    default -> JelloText.t("ai.items.food", "food");
                };
            }
        }
        return null;
    }

    private static @Nullable String groupOf(String form) {
        return switch (form) {
            case "log", "wood" -> "logs";
            case "plank", "planks", "wooden_plank" -> "planks";
            case "ore" -> "ores";
            case "pickaxe", "pick" -> "pickaxes";
            case "axe" -> "axes";
            case "shovel" -> "shovels";
            case "sword" -> "swords";
            case "wool" -> "wool";
            case "sapling" -> "saplings";
            case "food" -> "food";
            default -> null;
        };
    }

    /** The items don't change while the game runs; food waits for a world, which brings the items' components. */
    private static final Map<String, List<String>> GROUPS = new ConcurrentHashMap<>();

    static List<String> group(String name) {
        List<String> known = GROUPS.get(name);
        if (known == null) {
            known = List.copyOf(find(name));
            if (!known.isEmpty()) {
                GROUPS.put(name, known);
            }
        }
        return known;
    }

    private static List<String> find(String name) {
        return switch (name) {
            case "logs" -> all(p -> !p.startsWith("stripped_") && (p.endsWith("_log") || p.endsWith("_stem")));
            case "planks" -> all(p -> p.endsWith("_planks"));
            case "ores" -> all(p -> p.endsWith("_ore") || Set.of("raw_iron", "raw_gold", "raw_copper", "coal", "diamond", "emerald",
                    "redstone", "lapis_lazuli", "quartz", "ancient_debris").contains(p));
            case "pickaxes" -> all(p -> p.endsWith("_pickaxe"));
            case "axes" -> all(p -> p.endsWith("_axe"));
            case "shovels" -> all(p -> p.endsWith("_shovel"));
            case "swords" -> all(p -> p.endsWith("_sword"));
            case "wool" -> all(p -> p.endsWith("_wool"));
            case "saplings" -> all(p -> p.endsWith("_sapling"));
            default -> {
                List<String> out = new ArrayList<>();
                for (Item item : BuiltInRegistries.ITEM) {
                    if (BuiltInRegistries.ITEM.wrapAsHolder(item).areComponentsBound() && ToolPicker.eatable(new ItemStack(item))) {
                        out.add(BuiltInRegistries.ITEM.getKey(item).toString());
                    }
                }
                yield out;
            }
        };
    }

    private static List<String> all(Predicate<String> path) {
        List<String> out = new ArrayList<>();
        for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
            if (id.getNamespace().equals("minecraft") && path.test(id.getPath())) {
                out.add(id.toString());
            }
        }
        out.sort(null);
        return out;
    }

    private static boolean exists(String id) {
        Identifier key = Identifier.tryParse(id.contains(":") ? id : "minecraft:" + id);
        return key != null && !key.getPath().equals("air") && BuiltInRegistries.ITEM.containsKey(key);
    }
}
