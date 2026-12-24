package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a player types to buy or sell ("mending book for 20 reroll", "16 ender pearls", "all sticks") as a
 * {@link JobSpec.Trade}, for chat, Tell Jello and the goal agent; and the words for one (CR-B5-AI-TRADE).
 */
public final class TradeWords {
    /** As many as every other count in Jello AI: a whole double chest and more. */
    static final int MOST = 2304;
    /** What {@code .ai buy} and {@code .ai sell} suggest first. */
    static final List<String> BUY = List.of("mending book", "16 ender_pearl", "64 glass", "64 bookshelf");
    static final List<String> SELL = List.of("all stick", "all rotten_flesh", "all paper", "64 iron_ingot");

    /** Every enchantment and its highest level. */
    private static final Map<String, Integer> ENCHANTMENTS = Map.ofEntries(Map.entry("aqua_affinity", 1), Map.entry("bane_of_arthropods", 5),
            Map.entry("binding_curse", 1), Map.entry("blast_protection", 4), Map.entry("breach", 4), Map.entry("channeling", 1),
            Map.entry("density", 5), Map.entry("depth_strider", 3), Map.entry("efficiency", 5), Map.entry("feather_falling", 4),
            Map.entry("fire_aspect", 2), Map.entry("fire_protection", 4), Map.entry("flame", 1), Map.entry("fortune", 3),
            Map.entry("frost_walker", 2), Map.entry("impaling", 5), Map.entry("infinity", 1), Map.entry("knockback", 2),
            Map.entry("looting", 3), Map.entry("loyalty", 3), Map.entry("luck_of_the_sea", 3), Map.entry("lunge", 3),
            Map.entry("lure", 3), Map.entry("mending", 1), Map.entry("multishot", 1), Map.entry("piercing", 4), Map.entry("power", 5),
            Map.entry("projectile_protection", 4), Map.entry("protection", 4), Map.entry("punch", 2), Map.entry("quick_charge", 3),
            Map.entry("respiration", 3), Map.entry("riptide", 3), Map.entry("sharpness", 5), Map.entry("silk_touch", 1),
            Map.entry("smite", 5), Map.entry("soul_speed", 3), Map.entry("sweeping_edge", 3), Map.entry("swift_sneak", 3),
            Map.entry("thorns", 3), Map.entry("unbreaking", 3), Map.entry("vanishing_curse", 1), Map.entry("wind_burst", 3));
    private static final List<String> ROMAN = List.of("i", "ii", "iii", "iv", "v");
    /** Item names people use that aren't the id. */
    private static final Map<String, String> NAMES = Map.of("xp_bottle", "experience_bottle", "exp_bottle", "experience_bottle",
            "bottle_o_enchanting", "experience_bottle", "pearl", "ender_pearl");

    private static final Pattern PRICE = Pattern.compile("(?:^| )(?:for |at )?(?:(?:max|maximum|under|below|up to|at most|no more than|less than|for)(?: price)?) "
            + "(\\d{1,6})(?: ?(?:emeralds?|ems?|e))?( each| apiece| per (?:one|item|piece|book))?(?= |$)");
    private static final Pattern REROLL = Pattern.compile("(?:^| )(?:and |with |or )?(?:reroll(?:ing|s)?|re-roll)(?: (?:it|if needed|for it|a librarian|the librarian|librarians?|allowed))?(?= |$)");

    private static final Pattern SELL_FIRST = Pattern.compile("(?:^| )(?:and |with |or )?(?:sell(?:ing)?(?: things| stuff| some things)? first|get(?:ting)?(?: the)? emeralds first)(?= |$)");

    /** The sellers' and buyers' professions: profession | what it sells | what it buys. "*_x" is every item ending in "_x". */
    private static final String[] PROFESSIONS = {
            "armorer|bell chainmail_boots chainmail_chestplate chainmail_helmet chainmail_leggings diamond_boots diamond_chestplate diamond_helmet "
                    + "diamond_leggings iron_boots iron_chestplate iron_helmet iron_leggings shield|coal diamond iron_ingot lava_bucket",
            "butcher|cooked_chicken cooked_porkchop rabbit_stew|beef chicken coal dried_kelp_block mutton porkchop rabbit sweet_berries",
            "cartographer|globe_banner_pattern item_frame map *_banner *_map|compass glass_pane paper",
            "cleric|ender_pearl experience_bottle glowstone lapis_lazuli redstone|glass_bottle gold_ingot nether_wart rabbit_foot rotten_flesh turtle_scute",
            "farmer|apple bread cake cookie glistering_melon_slice golden_carrot pumpkin_pie suspicious_stew|beetroot carrot melon potato pumpkin wheat",
            "fisherman|campfire cod_bucket cooked_cod cooked_salmon fishing_rod|*_boat coal cod pufferfish salmon string tropical_fish",
            "fletcher|arrow bow crossbow flint tipped_arrow|feather flint stick string tripwire_hook",
            "leatherworker|leather_boots leather_chestplate leather_helmet leather_horse_armor leather_leggings saddle|flint leather rabbit_hide turtle_scute",
            "librarian|bookshelf clock compass enchanted_book glass lantern red_candle yellow_candle|book ink_sac paper writable_book",
            "mason|brick chiseled_stone_bricks dripstone_block polished_andesite polished_diorite polished_granite quartz_block quartz_pillar "
                    + "*_terracotta|andesite clay_ball diorite granite quartz stone",
            "shepherd|painting shears *_banner *_bed *_carpet *_wool|*_wool *_dye",
            "toolsmith|bell diamond_axe diamond_hoe diamond_pickaxe diamond_shovel iron_axe iron_pickaxe iron_shovel stone_axe stone_hoe stone_pickaxe "
                    + "stone_shovel|coal diamond flint iron_ingot",
            "weaponsmith|bell diamond_axe diamond_sword iron_axe iron_sword|coal diamond flint iron_ingot"};

    private TradeWords() {
    }

    /** A trade read from words, or why there is none. */
    public record Read(JobSpec.@Nullable Trade trade, @Nullable String error) {
        private static Read no(String error) {
            return new Read(null, error);
        }

        /** The same buy, selling things first when emeralds are short. */
        public Read sellFirst(boolean on) {
            return on && this.trade != null ? new Read(this.trade.withSellFirst(true), null) : this;
        }
    }

    /** An item, and the enchantment asked for on it. */
    private record Thing(String item, @Nullable String enchantment, int level) {
    }

    /**
     * Reads what comes after "buy" or "sell": {@code [count|all] item [level] [count] [for|max|under price [each]] [reroll]
     * [sell first]}. "mending book" and "efficiency 5 book" are enchanted books. Without a count: one when buying, all when selling.
     */
    public static Read parse(boolean buy, String typed) {
        String text = typed.toLowerCase(Locale.ROOT).replaceAll("[.,!?“”\"’']", "").replaceAll("\\s+", " ").strip();
        boolean reroll = false;
        Matcher m = REROLL.matcher(text);
        if (m.find()) {
            reroll = true;
            text = cut(text, m);
        }
        boolean sellFirst = false;
        m = SELL_FIRST.matcher(text);
        if (buy && m.find()) {
            sellFirst = true;
            text = cut(text, m);
        }
        int price = 0;
        boolean each = false;
        m = PRICE.matcher(text);
        if (m.find()) {
            price = Integer.parseInt(m.group(1));
            each = m.group(2) != null;
            text = cut(text, m);
            if (price < 1) {
                return Read.no(JelloText.t("ai.trade.priceOne", "The highest price has to be 1 emerald or more"));
            }
        }
        List<String> words = new ArrayList<>(Arrays.asList(text.replaceFirst(" (?:from|to) (?:a |the |any |some )?(?:villagers?|librarians?|traders?)$", "").split(" ")));
        words.removeIf(String::isEmpty);
        long count = -1;
        while (!words.isEmpty()) {
            String w = words.getFirst();
            if (w.matches("\\d{1,9}") && count < 0) {
                count = Long.parseLong(w);
            } else if (!buy && w.matches("all|every|everything") && count < 0) {
                count = 0;
            } else if (!w.matches("an?|some|my|the|of|x|any")) {
                break;
            }
            words.removeFirst();
        }
        if (words.isEmpty()) {
            return Read.no(buy ? JelloText.t("ai.trade.buyWhat", "Buy what? For example: buy mending book, or buy 16 ender_pearl")
                    : JelloText.t("ai.trade.sellWhat", "Sell what? For example: sell all stick, or sell 64 paper"));
        }
        Thing thing = thing(words);
        if (thing == null && count < 0 && words.size() > 1 && words.getLast().matches("\\d{1,9}")) { // "ender_pearl 16"
            count = Long.parseLong(words.removeLast());
            thing = thing(words);
        }
        String said = String.join(" ", words);
        if (thing == null) {
            List<String> ids = AiItems.ids(name(words));
            return Read.no(ids.size() > 1 ? JelloText.t("ai.trade.which", "Say which one of the {0}", said)
                    : JelloText.t("ai.tell.refuse.noItem", "Jello doesn't know an item called “{0}”", said));
        }
        if (count > MOST || count == 0 && buy) {
            return Read.no(JelloText.t("ai.tell.refuse.goalCount", "Ask for 1 to {0}", String.format(Locale.ROOT, "%,d", MOST)));
        }
        return check(buy, thing.item(), thing.enchantment(), thing.level(), count < 0 ? 0 : (int) count, price, each, reroll).sellFirst(sellFirst);
    }

    /** What is named, without the highest price and rerolling, which {@code extras} holds. */
    public record Split(String things, String extras) {
    }

    /** Takes "for 20 emeralds" and "reroll" out of a sentence, so the rest can be read as items. */
    public static Split split(String text) {
        String extras = "";
        for (Pattern p : List.of(REROLL, SELL_FIRST, PRICE)) {
            Matcher m = p.matcher(text);
            if (m.find()) {
                extras += " " + m.group().strip();
                text = cut(text, m).replaceFirst("(?: (?:,|and|or|if needed))+$", "");
            }
        }
        return new Split(text, extras.strip());
    }

    /**
     * The same from parts, as a model names them: {@code item} an id or a name, {@code enchantment} alone means a book.
     * {@code count} 0: one when buying, all when selling.
     */
    public static Read of(boolean buy, @Nullable String item, @Nullable String enchantment, int level, int count, int price, boolean each, boolean reroll) {
        boolean magic = enchantment != null && !enchantment.isBlank();
        String said = (magic ? enchantment.strip() + (level > 0 ? " " + level : "") + " " : "") + (item == null || item.isBlank() ? magic ? "book" : "" : item.strip());
        if (said.isBlank()) {
            return parse(buy, "");
        }
        Thing thing = thing(List.of(said.toLowerCase(Locale.ROOT).split("\\s+")));
        if (thing == null) {
            return Read.no(JelloText.t("ai.tell.refuse.noItem", "Jello doesn't know an item called “{0}”", said));
        }
        if (count < 0 || count > MOST) {
            return Read.no(JelloText.t("ai.tell.refuse.goalCount", "Ask for 1 to {0}", String.format(Locale.ROOT, "%,d", MOST)));
        }
        if (price < 0) {
            return Read.no(JelloText.t("ai.trade.priceOne", "The highest price has to be 1 emerald or more"));
        }
        return check(buy, thing.item(), thing.enchantment(), thing.level(), count, price, each && price > 0, reroll);
    }

    private static String cut(String text, Matcher m) {
        return (text.substring(0, m.start()) + " " + text.substring(m.end())).replaceAll("\\s+", " ").strip();
    }

    /** The trade for these parts, or why they make none. {@code item} and {@code enchantment} are ids. */
    public static Read check(boolean buy, String item, @Nullable String enchantment, int level, int count, int price, boolean each, boolean reroll) {
        if (item.equals(TradePick.EMERALD)) {
            return Read.no(buy ? JelloText.t("ai.trade.noBuyEmeralds", "Say what to sell for emeralds, like “sell 64 stick”")
                    : JelloText.t("ai.trade.noSellEmeralds", "Say what to buy with the emeralds, like “buy 16 ender_pearl”"));
        }
        if (!buy && (price > 0 || reroll || enchantment != null)) {
            return Read.no(JelloText.t("ai.trade.sellPlain", "Enchantments, a highest price and rerolling only go with buying"));
        }
        if (enchantment != null) {
            int most = ENCHANTMENTS.getOrDefault(path(enchantment), level);
            if (level > most) {
                return Read.no(JelloText.t("ai.trade.level", "{0} only goes up to {1}", enchantmentName(enchantment), most));
            }
        }
        if (reroll && (enchantment == null || !item.equals(TradePick.BOOK))) {
            return Read.no(JelloText.t("ai.trade.rerollBook", "Rerolling is for enchanted books: name the enchantment"));
        }
        int n = buy ? Math.max(1, count) : count;
        return new Read(new JobSpec.Trade(buy, item, enchantment, level, n, price, each, reroll, label(item, enchantment, level, n)), null);
    }

    private static String name(List<String> words) {
        return String.join("_", words).replace("minecraft:", "");
    }

    private static @Nullable Thing thing(List<String> words) {
        String all = name(words);
        for (String form : AiItems.forms(all)) {
            if (NAMES.containsKey(form)) {
                return new Thing("minecraft:" + NAMES.get(form), null, 0);
            }
        }
        List<String> ids = AiItems.ids(all);
        if (!ids.isEmpty()) {
            // "iron" is two items, the ingot first; "logs" is a dozen: which one has to be said.
            return ids.size() <= 2 ? new Thing(ids.getFirst(), null, 0) : null;
        }
        List<String> w = new ArrayList<>(Arrays.asList(all.split("_")));
        for (int length = Math.min(4, w.size()); length > 0; length--) {
            for (int from = 0; from + length <= w.size(); from++) {
                String found = enchantment(String.join("_", w.subList(from, from + length)));
                if (found == null) {
                    continue;
                }
                List<String> rest = new ArrayList<>(w);
                rest.subList(from, from + length).clear();
                int level = 0;
                if (from < rest.size() && (rest.get(from).matches("\\d") || ROMAN.contains(rest.get(from)))) {
                    String l = rest.remove(from);
                    level = ROMAN.contains(l) ? ROMAN.indexOf(l) + 1 : Integer.parseInt(l);
                }
                rest.removeIf(x -> x.matches("with|of|enchanted|enchantment|an?|the"));
                String item = String.join("_", rest);
                if (item.isEmpty() || item.matches("books?")) {
                    return new Thing(TradePick.BOOK, "minecraft:" + found, level);
                }
                List<String> on = AiItems.ids(item);
                return on.size() == 1 ? new Thing(on.getFirst(), "minecraft:" + found, level) : null;
            }
        }
        return null;
    }

    /** "curse of binding" → "binding_curse"; null for a word that is no enchantment. */
    private static @Nullable String enchantment(String word) {
        String w = switch (word) {
            case "curse_of_binding" -> "binding_curse";
            case "curse_of_vanishing" -> "vanishing_curse";
            default -> word;
        };
        return ENCHANTMENTS.containsKey(w) ? w : null;
    }

    /** True when the words name an enchantment, for a sentence that could mean other things ("get me a Mending book"). */
    public static boolean enchanted(String words) {
        Read read = parse(true, words);
        return read.trade() != null && (read.trade().enchantment() != null || read.trade().item().equals(TradePick.BOOK));
    }

    /**
     * The villagers that may sell {@code item} ({@code buy}) or buy it, as profession ids; empty when no villager of the
     * plain game does (a server may still have some that do).
     */
    static List<String> professions(boolean buy, String item) {
        List<String> out = new ArrayList<>();
        for (String line : PROFESSIONS) {
            String[] parts = line.split("\\|");
            for (String one : parts[buy ? 1 : 2].split(" ")) {
                if (one.startsWith("*") ? path(item).endsWith(one.substring(1)) : path(item).equals(one)) {
                    out.add("minecraft:" + parts[0]);
                    break;
                }
            }
        }
        return out;
    }

    // ---- words for one ----

    /** "Mending book", "16 × ender pearl", "every stick". */
    static String label(String item, @Nullable String enchantment, int level, int count) {
        String thing = thing(item, enchantment, level);
        return count == 0 ? JelloText.t("ai.trade.every", "every {0}", thing) : count == 1 ? thing
                : JelloText.t("ai.trade.times", "{0} × {1}", AiWords.num(count), thing);
    }

    /** What one of them is called in a sentence: "Efficiency V book", "ender pearl". */
    static String thing(String item, @Nullable String enchantment, int level) {
        if (enchantment == null) {
            return itemName(item);
        }
        String name = enchantmentName(enchantment) + (level > 0 && ENCHANTMENTS.getOrDefault(path(enchantment), 2) > 1
                ? " " + (level <= ROMAN.size() ? ROMAN.get(level - 1).toUpperCase(Locale.ROOT) : Integer.toString(level)) : "");
        return item.equals(TradePick.BOOK) ? JelloText.t("ai.trade.book", "{0} book", name)
                : JelloText.t("ai.trade.with", "{0} with {1}", itemName(item), name);
    }

    static String itemName(String id) {
        try {
            return AiWords.lowerName(AiKit.itemName(id));
        } catch (RuntimeException e) {
            return path(id).replace('_', ' '); // no item components yet (unit tests)
        }
    }

    private static String enchantmentName(String id) {
        StringBuilder plain = new StringBuilder();
        for (String word : path(id).split("_")) {
            plain.append(plain.isEmpty() ? "" : " ").append(word.matches("of|the") ? word : word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1));
        }
        return Component.translatableWithFallback("enchantment.minecraft." + path(id), plain.toString()).getString();
    }

    /** "80 emeralds", "1 emerald and 1 book". */
    static String amounts(Map<String, Integer> items) {
        List<String> out = new ArrayList<>();
        items.forEach((id, n) -> {
            if (n > 0) {
                out.add(!id.equals(TradePick.EMERALD) ? AiWords.num(n) + " " + itemName(id)
                        : n == 1 ? JelloText.t("ai.trade.emerald", "1 emerald") : JelloText.t("ai.trade.emeralds", "{0} emeralds", AiWords.num(n)));
            }
        });
        return out.isEmpty() ? JelloText.t("ai.trade.nothing", "nothing") : out.size() == 1 ? out.getFirst()
                : JelloText.t("ai.trade.and", "{0} and {1}", String.join(", ", out.subList(0, out.size() - 1)), out.getLast());
    }

    private static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }
}
