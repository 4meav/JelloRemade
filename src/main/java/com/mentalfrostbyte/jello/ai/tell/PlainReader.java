package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.design.DesignWords;
import com.mentalfrostbyte.jello.ai.jobs.AiItems;
import com.mentalfrostbyte.jello.ai.jobs.TradeWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tell Jello without an AI model: reads plain English by rules and makes the same tool calls a model would, so the same
 * parser, checks and cards follow. Nothing leaves the computer. It reads the whole request or none of it: a part it isn't
 * sure of makes one {@code cannot_do} that names the part, never a guess. Client thread only (it looks up names).
 */
public final class PlainReader {
    /** A request, or a part of it, that isn't clear enough; the message says why. */
    private static final class Unclear extends Exception {
        Unclear(String message) {
            super(message, null, false, false);
        }
    }

    /**
     * One job read, before they are joined up.
     *
     * @param item  the goal item's word when it could be a goal ("diamond"), else null
     * @param count how many, 0 for no number
     * @param drops what it leaves in the bag, for "put it in the chest"
     * @param loot  a put of "it": what the job before brought
     */
    private record Act(String tool, JsonObject in, @Nullable String item, int count, List<String> drops, boolean loot) {
        Act(String tool, JsonObject in) {
            this(tool, in, null, 0, List.of(), false);
        }
    }

    private static final String LOG_OFF = "#log_off";
    /** A goal read from "get": becomes the goal tool. */
    private static final String GET = "#get";

    private static final Set<String> VERBS = Set.of("go", "goto", "walk", "run", "head", "travel", "return", "come", "navigate", "find",
            "locate", "look", "follow", "explore", "scout", "wander", "mine", "dig", "chop", "cut", "break", "collect", "gather", "get",
            "obtain", "tunnel", "strip", "branch", "clear", "excavate", "remove", "demolish", "fill", "build", "place", "replace", "swap",
            "surround", "put", "store", "stash", "deposit", "drop", "dump", "unload", "take", "grab", "fetch", "withdraw", "bring",
            "craft", "make", "smelt", "log", "logout", "logoff", "disconnect", "quit", "leave", "kill", "attack", "fight", "farm", "harvest",
            "sleep", "eat", "stop", "pause", "resume", "wait", "trade", "fly", "swim", "tp", "teleport", "breed", "plant", "enchant",
            "equip", "open", "queue", "design", "sort", "organize", "organise", "tidy", "keep", "restock", "use", "repeat", "buy", "purchase", "sell");
    private static final Set<String> FILLERS = Set.of("please", "now", "just", "also", "first", "ok", "okay", "hey", "hi", "jello", "ai",
            "can", "could", "would", "will", "you", "i", "id", "want", "need", "like", "lets", "let", "us", "to", "and", ",", "so", "kindly",
            "quickly", "have", "gonna", "should", "must", "help", "me", "bot", "im", "&", "plus", "love");
    private static final Set<String> TAIL = Set.of("please", "now", "thanks", "thx", "and", ",", "for", "me", "ok", "&", "too", "again");
    /** Words that change what a sentence means; a part with one left over is never guessed at. */
    private static final Set<String> CONDITIONS = Set.of("not", "dont", "never", "unless", "except", "without", "if", "while", "instead",
            "avoid", "until", "till", "every", "but", "or", "nor", "no", "only", "whenever", "because");
    private static final Set<String> CHEST = Set.of("chest", "chests", "barrel", "storage", "container", "stash", "shulker", "shulker box", "box");
    private static final Set<String> EVERYTHING = Set.of("everything", "all", "it all", "them all", "all of it", "stuff", "things", "items",
            "inventory", "bag", "all stuff", "all items", "all things", "the rest", "rest", "all inventory", "everything i have",
            "everything in inventory", "whole inventory");
    private static final Set<String> LOOT = Set.of("it", "them", "that", "those", "these", "loot", "haul", "all loot", "drops");
    private static final Map<String, Integer> UNITS = Map.ofEntries(Map.entry("one", 1), Map.entry("two", 2), Map.entry("three", 3),
            Map.entry("four", 4), Map.entry("five", 5), Map.entry("six", 6), Map.entry("seven", 7), Map.entry("eight", 8),
            Map.entry("nine", 9), Map.entry("ten", 10), Map.entry("eleven", 11), Map.entry("twelve", 12), Map.entry("thirteen", 13),
            Map.entry("fourteen", 14), Map.entry("fifteen", 15), Map.entry("sixteen", 16), Map.entry("seventeen", 17),
            Map.entry("eighteen", 18), Map.entry("nineteen", 19), Map.entry("twenty", 20), Map.entry("thirty", 30), Map.entry("forty", 40),
            Map.entry("fifty", 50), Map.entry("sixty", 60), Map.entry("seventy", 70), Map.entry("eighty", 80), Map.entry("ninety", 90));
    /** What an ore or block leaves in the bag, where it isn't the block itself. */
    private static final Map<String, List<String>> DROPS = Map.ofEntries(Map.entry("iron", List.of("raw_iron")),
            Map.entry("gold", List.of("raw_gold", "gold_nugget")), Map.entry("copper", List.of("raw_copper")),
            Map.entry("diamond", List.of("diamond")), Map.entry("coal", List.of("coal")), Map.entry("redstone", List.of("redstone")),
            Map.entry("lapis", List.of("lapis_lazuli")), Map.entry("emerald", List.of("emerald")), Map.entry("quartz", List.of("quartz")),
            Map.entry("ancient_debris", List.of("ancient_debris")), Map.entry("minecraft:stone", List.of("cobblestone", "stone")),
            Map.entry("minecraft:deepslate", List.of("cobbled_deepslate", "deepslate")),
            Map.entry("minecraft:grass_block", List.of("dirt", "grass_block")), Map.entry("minecraft:clay", List.of("clay_ball")),
            Map.entry("minecraft:gravel", List.of("gravel", "flint")), Map.entry("minecraft:glowstone", List.of("glowstone_dust")));

    private static final String DONE = "(?:when|once) (?:(?:youre|you are|its|it is|thats|that is|theyre|im|everything is|all is) )?(?:done|finished|complete)"
            + "|(?:when|once) you finish|at the end";
    private static final String RUNNING = "(?:this|the current|your current|the running)(?: job| one| task)?";
    private static final Pattern AFTER_START = Pattern.compile("^(?:after (?:" + RUNNING + "|that|youre done)(?: is (?:done|finished))?|(?:when|once) "
            + "(?:youre|you are|" + RUNNING + " is) (?:done|finished)|(?:when|once) you finish|next)\\s*,?\\s+(?=\\S)");
    private static final Pattern AFTER_END = Pattern.compile("\\s+(?:after " + RUNNING + "(?: is (?:done|finished))?|(?:when|once) " + RUNNING
            + " is (?:done|finished))$");
    private static final Pattern QUEUE_START = Pattern.compile("^(?:queue(?: up)?|add to (?:the )?queue)\\s*,?\\s+(?=\\S)");
    private static final Pattern STOP_BY = Pattern.compile("(?:,\\s*)?(?:\\band\\s+)?\\b(?:(?:stop|finish|quit|be done) (?:by|at|before)|by|until|till) "
            + "(\\d{1,2})(?::(\\d\\d))?\\s*(am|pm)?(?=\\s|$)");
    private static final Pattern SWAPS = Pattern.compile("^use [^;]*\\b(?:instead|in place|rather|own|original|normal)\\b");
    private static final Pattern DIMS = Pattern.compile("(?<![\\w-])(\\d+) x (\\d+)(?: x (\\d+))?(?![\\w])");
    private static final Pattern SIDE = Pattern.compile("(?<![\\w-])(\\d+) (?:blocks? )?(wide|long|high|tall|deep|down|up)(?![\\w])");
    private static final Pattern CORNERS = Pattern.compile("(?:from |between )?(-?\\d+)[ ,]+(-?\\d+)[ ,]+(-?\\d+) (?:to|and|through) (-?\\d+)[ ,]+(-?\\d+)[ ,]+(-?\\d+)(?![\\w])");

    private final TellWorld world;
    /** Goals don't run in Jello Legit: "get 20 iron" is a mining job there. */
    private final boolean goals;
    /** Place names the request holds, by the number that stands in for them ("@0"), so "go to Old Mine" has no "mine" in it. */
    private final List<String> places = new ArrayList<>();

    public PlainReader(TellWorld world, boolean goals) {
        this.world = world;
        this.goals = goals;
    }

    /** The jobs in what the player typed, as tool calls for {@link TellParser}. */
    public ModelReply read(String typed) {
        List<ModelReply.ToolCall> calls = new ArrayList<>();
        try {
            this.request(this.clean(typed), calls);
        } catch (Unclear e) {
            calls.clear();
            JsonObject in = new JsonObject();
            in.addProperty("message", e.getMessage());
            calls.add(new ModelReply.ToolCall("0", TellPrompt.CANNOT_DO, in));
        }
        return new ModelReply("tool_use", calls, "", ModelReply.Usage.NONE, "");
    }

    // ---- The text ----------------------------------------------------------------------------------------------

    private static String plain(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[’'`“”\"!?()]", "").replaceAll("[−–—]", "-").replace('×', 'x')
                .replaceAll("\\.(?=\\s|$)|[;\\n]", " ; ").replaceAll("(?<=[a-z] )(?<!\\b(?:to|at|x|z) )(\\d{1,3}),(\\d{3})(?=\\s+[a-z])", "$1$2")
                .replace(",", " , ").replaceAll("\\s+", " ").strip();
    }

    private String clean(String typed) {
        String text = plain(typed);
        this.places.clear();
        List<TellWorld.Place> known = new ArrayList<>(this.world.places());
        known.sort(Comparator.comparingInt((TellWorld.Place p) -> p.name().length()).reversed());
        for (TellWorld.Place place : known) {
            String name = plain(place.name());
            if (name.isEmpty()) {
                continue;
            }
            String next = text.replaceAll("(?<=(?:^|\\s)(?:to|at|in|into|from|inside|near) (?:the |my |our )?)" + Pattern.quote(name) + "(?=\\s|$)",
                    "@" + this.places.size());
            if (!next.equals(text)) {
                this.places.add(place.name());
                text = next;
            }
        }
        text = text.replaceAll("\\b([xyz])\\s*[=:]\\s*(?=-?\\d)", "$1 ")
                .replaceAll("(\\d)\\s*(?:x|\\*)\\s*(?=\\d)", "$1 x ").replaceAll("\\b(\\d+)k\\b", "$1000");
        return numbers(text).replaceAll("(\\d) by (?=\\d)", "$1 x ");
    }

    /** "a hundred and twenty" → 120, "two stacks of" → 128, "half a stack" → 32, "a dozen" → 12. */
    public static String numbers(String text) {
        String[] w = text.split(" ");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < w.length; ) {
            int at = i;
            long total = 0;
            long part = 0;
            boolean any = false;
            if (w[i].equals("a") && i + 1 < w.length && (w[i + 1].equals("hundred") || w[i + 1].equals("thousand"))) {
                part = 1;
                i++;
            }
            while (i < w.length) {
                Integer unit = UNITS.get(w[i]);
                if (unit == null && w[i].matches("[a-z]+-[a-z]+")) { // "twenty-five"
                    String[] pair = w[i].split("-");
                    unit = UNITS.containsKey(pair[0]) && UNITS.containsKey(pair[1]) ? UNITS.get(pair[0]) + UNITS.get(pair[1]) : null;
                }
                if (unit != null && (part % 100 == 0 || part % 10 == 0 && part % 100 >= 20 && unit < 10)) {
                    part += unit;
                } else if (w[i].equals("hundred") && part < 10) {
                    part = Math.max(1, part) * 100;
                } else if (w[i].equals("thousand") && part > 0) {
                    total += part * 1000;
                    part = 0;
                } else if (w[i].equals("and") && part >= 100 && part % 100 == 0 && i + 1 < w.length && UNITS.containsKey(w[i + 1])) {
                    i++;
                    continue;
                } else {
                    break;
                }
                any = true;
                i++;
            }
            String word;
            if (any) {
                word = Long.toString(total + part);
            } else {
                i = at + 1;
                word = w[at];
            }
            out.add(word);
        }
        return String.join(" ", out).replaceAll("\\bhalf (?:a |of a )?stack(?: of)?\\b", "32").replaceAll("\\ba dozen\\b", "1 dozen")
                .replaceAll("\\ba (?:full )?stack(?: of)?\\b", "64").replaceAll("(?<=\\d )of (?=[a-z])", "")
                .transform(PlainReader::stacks);
    }

    private static String stacks(String text) {
        return Pattern.compile("\\b(\\d{1,3}) (?:full )?(stack|dozen)s?(?: of)?\\b").matcher(text)
                .replaceAll(m -> Integer.toString(Integer.parseInt(m.group(1)) * (m.group(2).equals("stack") ? 64 : 12)));
    }

    // ---- The request -------------------------------------------------------------------------------------------

    private void request(String text, List<ModelReply.ToolCall> calls) throws Unclear {
        boolean after = false;
        for (Pattern p : List.of(AFTER_START, AFTER_END, QUEUE_START)) {
            Matcher m = p.matcher(text);
            if (m.find()) {
                text = (text.substring(0, m.start()) + text.substring(m.end())).strip();
                after = true;
            }
        }
        String stopBy = null;
        Matcher time = STOP_BY.matcher(text);
        while (stopBy == null && time.find()) {
            if (time.group(2) != null || time.group(3) != null) {
                stopBy = clock(time);
                text = (text.substring(0, time.start()) + " " + text.substring(time.end())).strip();
            }
        }
        text = text.replaceAll("\\b(?:" + DONE + ")\\b", ";")
                .replaceAll("\\b(?:and then|then|after that|afterwards|after which|finally|lastly|next(?! to))\\b", ";")
                .replaceAll("\\buntil (?:im|you are|youre|the|my|your)? ?(?:(?:inventory|bag|backpack)(?: is)? )?full\\b", "")
                .replaceAll("\\bas (?:much|many) as (?:you can|possible)\\b", "").replaceAll("\\s+", " ").strip();

        List<Act> acts = new ArrayList<>();
        for (List<String> clause : clauses(text, this.world.design() != null)) {
            this.clause(clause, acts);
        }
        if (acts.isEmpty()) {
            throw unclear(text);
        }
        if (after) {
            JsonObject in = new JsonObject();
            in.addProperty("start", "after_current_job");
            calls.add(new ModelReply.ToolCall("q", TellPrompt.QUEUE_OPTIONS, in));
        }
        for (Act act : join(acts, stopBy)) {
            calls.add(new ModelReply.ToolCall(Integer.toString(calls.size()), act.tool(), act.in()));
        }
    }

    private static String clock(Matcher time) throws Unclear {
        int hour = Integer.parseInt(time.group(1));
        int minute = time.group(2) == null ? 0 : Integer.parseInt(time.group(2));
        if (time.group(3) != null) {
            if (hour < 1 || hour > 12) {
                throw unclear(time.group().strip());
            }
            hour = hour % 12 + (time.group(3).equals("pm") ? 12 : 0);
        }
        if (hour > 23 || minute > 59) {
            throw unclear(time.group().strip());
        }
        return String.format(Locale.ROOT, "%02d:%02d", hour, minute);
    }

    /**
     * Parts between ";", and between "and" or "," when a new verb follows. "and use" starts a new part only for a swap in
     * the schematic: with a {@code design} up, "make it taller and use spruce" is one wish.
     */
    private static List<List<String>> clauses(String text, boolean design) {
        List<List<String>> out = new ArrayList<>();
        List<String> w = List.of(text.split(" "));
        List<String> current = new ArrayList<>();
        for (int i = 0; i < w.size(); i++) {
            String word = w.get(i);
            boolean cut = word.equals(";");
            if (word.equals("and") || word.equals(",") || word.equals("&")) {
                int next = i + 1;
                while (next < w.size() && FILLERS.contains(w.get(next))) {
                    next++;
                }
                cut = next < w.size() && VERBS.contains(w.get(next))
                        && (!w.get(next).equals("log") || next + 1 < w.size() && w.get(next + 1).matches("off|out"))
                        && (!w.get(next).equals("keep") || next + 1 < w.size() && w.get(next + 1).matches("\\d+")) // "and keep other ores"
                        && (!w.get(next).equals("use") || !design && SWAPS.matcher(String.join(" ", w.subList(next, w.size()))).find());
            }
            if (cut) {
                out.add(current);
                current = new ArrayList<>();
            } else {
                current.add(word);
            }
        }
        out.add(current);
        for (List<String> clause : out) {
            while (!clause.isEmpty() && TAIL.contains(clause.getLast())) {
                clause.removeLast();
            }
        }
        out.removeIf(List::isEmpty);
        return out;
    }

    /** Joins the jobs up: "put it" gets the items of the job before, and a goal takes its chest and its ending in. */
    private static List<Act> join(List<Act> acts, @Nullable String stopBy) throws Unclear {
        int off = -1;
        for (int i = 0; i < acts.size(); i++) {
            if (acts.get(i).tool().equals(LOG_OFF)) {
                off = i;
            }
        }
        if (off >= 0 && off != acts.size() - 1) {
            throw new Unclear(JelloText.t("ai.plain.logOffLast", "Logging off has to come last."));
        }
        // Goals: every "get N", and with a log off or a time, counted mining of what a goal can plan.
        boolean ends = off >= 0 || stopBy != null;
        boolean goal = false;
        boolean plainMine = false;
        for (int i = 0; i < acts.size(); i++) {
            Act a = acts.get(i);
            if (ends && a.tool().equals(TellPrompt.MINE) && a.item() != null && a.count() > 0) {
                acts.set(i, a = new Act(GET, a.in(), a.item(), a.count(), a.drops(), false));
            }
            goal |= a.tool().equals(GET);
            plainMine |= a.tool().equals(TellPrompt.MINE);
        }
        if ((!goal || plainMine) && off >= 0) {
            throw new Unclear(JelloText.t("ai.plain.logOffGoal",
                    "Without an AI model Jello logs off only after getting wood, stone, coal or an ore’s item, like “get 64 iron then log off”."));
        }
        if ((!goal || plainMine) && stopBy != null) {
            throw new Unclear(JelloText.t("ai.plain.timeGoal", "A time to stop by works only for getting something, like “get 64 iron, stop by 7:30”."));
        }

        List<Act> out = new ArrayList<>();
        List<String> loot = List.of();
        boolean taken = false; // the loot came out of a chest
        for (int i = 0; i < acts.size(); i++) {
            Act a = acts.get(i);
            if (a.tool().equals(GET)) {
                JsonObject in = new JsonObject();
                in.addProperty("item", a.item());
                in.addProperty("count", a.count());
                if (i + 1 < acts.size() && isPut(acts.get(i + 1), a)) {
                    JsonObject put = acts.get(++i).in();
                    in.addProperty("chest", put.has("place") ? put.get("place").getAsString() : "chest");
                } else {
                    int put = i + 1;
                    while (put < acts.size() && acts.get(put).tool().equals(GET)) {
                        put++;
                    }
                    if (put > i + 1 && put < acts.size() && acts.get(put).loot()) { // "get 40 diamonds and 64 iron, put them in Village"
                        JsonObject to = acts.get(put).in();
                        in.addProperty("chest", to.has("place") ? to.get("place").getAsString() : "chest");
                    }
                }
                if (off >= 0 && i + 1 == off) {
                    in.addProperty("when_done", "log_off");
                    i++;
                } else if (i + 1 == acts.size() - 1 && acts.get(i + 1).tool().equals(TellPrompt.GO_TO)
                        && acts.get(i + 1).in().has("place") && acts.get(i + 1).in().get("place").getAsString().equalsIgnoreCase("home")) {
                    in.addProperty("when_done", "go_home");
                    i++;
                }
                if (stopBy != null) {
                    in.addProperty("stop_by", stopBy);
                }
                out.add(new Act(TellPrompt.GOAL, in));
                loot = a.drops();
                continue;
            }
            if (a.tool().equals(LOG_OFF)) {
                throw new Unclear(JelloText.t("ai.plain.logOffAfter", "Jello can log off right after getting something and putting it away, not after other jobs."));
            }
            if (a.loot() && !loot.isEmpty()) {
                a.in().add("items", array(loot));
            }
            boolean chest = a.tool().equals(TellPrompt.STASH);
            if (chest && "put".equals(a.in().get("action").getAsString())) {
                loot = List.of();
            } else if (!a.drops().isEmpty()) { // "20 iron and 10 coal, put it away": both, but not what a chest gave before
                Set<String> both = new LinkedHashSet<>(chest == taken ? loot : List.of());
                both.addAll(a.drops());
                loot = List.copyOf(both);
                taken = chest;
            }
            out.add(a);
        }
        return out;
    }

    /** A put of what {@code goal} got: "it", or the same things by name. */
    private static boolean isPut(Act put, Act goal) {
        return put.tool().equals(TellPrompt.STASH) && "put".equals(put.in().get("action").getAsString()) && !put.in().has("count")
                && (put.loot() || !put.in().has("items") || !Collections.disjoint(goal.drops(), put.drops()));
    }

    // ---- One part ----------------------------------------------------------------------------------------------

    private void clause(List<String> words, List<Act> acts) throws Unclear {
        String said = this.shown(String.join(" ", words));
        List<String> w = new ArrayList<>(words);
        boolean wanted = false;
        while (!w.isEmpty() && FILLERS.contains(w.getFirst())) {
            wanted |= w.getFirst().equals("want") || w.getFirst().equals("need") || w.getFirst().equals("like");
            w.removeFirst();
        }
        if (w.isEmpty()) {
            return;
        }
        boolean about = !acts.isEmpty() && acts.getLast().tool().equals(TellPrompt.SCHEMATIC);
        try {
            JsonObject schematic = PlainSchematic.read(String.join(" ", w), this::direction, about);
            if (schematic != null && schematic.get("action").getAsString().equals("swap")
                    && DesignWords.action(w.getFirst(), String.join(" ", w.subList(1, w.size())), this.world.design()) == JobSpec.Design.Action.CHANGE) {
                schematic = null; // "change the roof to a flat one": with a design up, the designer's
            }
            if (schematic != null) {
                boolean builds = about && acts.getLast().in().get("action").getAsString().equals("gather_and_build")
                        && schematic.get("action").getAsString().equals("build"); // "get what it needs, then build it" is one job
                if (!builds) {
                    acts.add(new Act(TellPrompt.SCHEMATIC, schematic));
                }
                return;
            }
        } catch (NumberFormatException e) {
            throw unclear(said);
        } catch (IllegalArgumentException e) {
            throw new Unclear(e.getMessage());
        }
        if (wanted && !VERBS.contains(w.getFirst())) { // "I need 64 iron"
            w.addFirst("get");
        }
        String verb = w.removeFirst();
        String rest = String.join(" ", w);
        String asked = wanted && verb.equals("get") ? "make" : verb; // "I want a small cabin"
        JobSpec.Design.Action design = DesignWords.action(asked, rest, this.world.design());
        if (design != null) {
            JsonObject in = new JsonObject();
            in.addProperty("action", design.name().toLowerCase(Locale.ROOT));
            in.addProperty("description", this.shown(DesignWords.text(asked, rest)));
            acts.add(new Act(TellPrompt.DESIGN, in));
            return;
        }
        try {
            switch (verb) {
                case "go", "goto", "walk", "run", "head", "travel", "return", "come", "navigate", "take", "bring" -> {
                    if (verb.equals("take") || verb.equals("bring")) {
                        Matcher to = Pattern.compile("(?!(?:me|us) )(.+?) (?:back )?(?:(?:to|into) (.+)|home)").matcher(rest);
                        if (to.matches() && !rest.matches(".*\\b(?:from|out of)\\b.*")) { // "bring it to Storage"
                            this.chest(false, to.group(1) + " in " + (to.group(2) == null ? "home" : to.group(2)), acts);
                            return;
                        }
                        if (!rest.matches("(?:me|us) (?:back )?(?:to|home)\\b.*")) {
                            this.chest(true, rest.replaceFirst("^(?:me|back) ", ""), acts);
                            return;
                        }
                        rest = rest.replaceFirst("^(?:me|us) ", "");
                    }
                    this.go(verb, rest, acts);
                }
                case "find", "locate", "look" -> acts.add(this.toBlock(rest.replaceFirst("^for ", "").replaceFirst("^me ", "")));
                case "follow" -> acts.add(this.follow(rest));
                case "explore", "scout", "wander" -> acts.add(this.explore(rest));
                case "mine", "chop", "cut", "break", "harvest" -> this.mine(rest, acts);
                case "strip", "branch" -> this.mine(verb + " " + rest, acts);
                case "tunnel" -> acts.add(this.tunnel(rest));
                case "dig" -> this.dig(rest, acts);
                case "clear", "excavate", "remove", "demolish" -> acts.add(this.area(rest));
                case "get", "gather", "collect", "obtain", "make", "craft", "smelt" -> {
                    if (verb.equals("make") && rest.matches(".*\\btunnel\\b.*")) {
                        acts.add(this.tunnel(rest));
                    } else if (verb.equals("make") && rest.matches(".*\\b(?:walls?|floor|platform|house|hut|room|shell|pillar|tower)\\b.*")) {
                        acts.add(this.fill("build", rest));
                    } else {
                        this.get(verb, rest, acts);
                    }
                }
                case "grab", "fetch", "withdraw" -> {
                    if (rest.matches(".*\\b(?:from|out of)\\b.*") || verb.equals("withdraw")) {
                        this.chest(true, rest, acts);
                    } else {
                        this.get(verb, rest, acts);
                    }
                }
                case "fill", "build", "surround", "replace", "swap" -> acts.add(this.fill(verb, rest));
                case "place" -> acts.add(this.fill(verb, rest));
                case "put" -> {
                    if (rest.matches(".*\\bwalls?\\b.*")) {
                        acts.add(this.fill("build", rest));
                    } else {
                        this.chest(false, rest, acts);
                    }
                }
                case "store", "stash", "deposit", "dump", "unload", "drop" -> this.chest(false, rest.replaceFirst("^off ", ""), acts);
                case "sort", "organize", "organise", "tidy" -> {
                    if (!rest.matches("(?:up |out )?(?:(?:my|the|our|all|of) )*(?:storage(?: room| area| chests)?|chests|chest room|store ?room|stash)(?: up| out)?")) {
                        throw unclear(said);
                    }
                    acts.add(new Act(TellPrompt.SORT_STORAGE, new JsonObject()));
                }
                case "restock" -> {
                    if (!rest.matches("(?:(?:on|my|the) ?)*(?:supplies|inventory|bag|stuff|things)?")) {
                        throw unclear(said);
                    }
                    acts.add(new Act(TellPrompt.RESTOCK, new JsonObject()));
                }
                case "keep" -> acts.add(keep(rest, said));
                case "log", "logout", "logoff", "disconnect", "quit", "leave" -> {
                    if (!rest.matches("(?:off|out)?(?: ?(?:of |from )?(?:the |this )?(?:game|server|world))?")) {
                        throw unclear(said);
                    }
                    acts.add(new Act(LOG_OFF, new JsonObject()));
                }
                case "buy", "purchase" -> this.trade(true, rest, acts);
                case "sell" -> this.trade(false, rest, acts);
                case "farm" -> throw new Unclear(JelloText.t("ai.plain.farm", "To farm, type “.ai farm” in chat or use Farm in Jello AI."));
                case "stop", "pause", "resume" -> throw new Unclear(JelloText.t("ai.plain.control", "To {0} the job, type “.ai {0}” in chat or use its button.", verb));
                case "kill", "attack", "fight", "sleep", "eat", "wait", "trade", "fly", "swim", "tp", "teleport", "breed", "plant", "enchant",
                     "equip", "open" -> throw new Unclear(JelloText.t("ai.plain.noJob", "Jello has no “{0}” job without an AI model.", verb));
                default -> throw unclear(said);
            }
        } catch (NumberFormatException e) {
            throw unclear(said);
        }
    }

    /** "keep 64 torches and 32 steak on me" */
    private static Act keep(String rest, String said) throws Unclear {
        JsonArray items = new JsonArray();
        for (String part : rest.replaceFirst(" (?:on|with)(?: me)?(?: at all times)?$| in my (?:inventory|bag)$", "").split(" (?:and|,|&)(?: and)? ")) {
            Matcher m = Pattern.compile("(?:at least )?(\\d{1,5}) (.+)").matcher(part);
            if (!m.matches() || AiItems.ids(m.group(2)).isEmpty()) {
                throw unclear(said);
            }
            JsonObject one = new JsonObject();
            one.addProperty("item", m.group(2));
            one.addProperty("count", Integer.parseInt(m.group(1)));
            items.add(one);
        }
        JsonObject in = new JsonObject();
        in.add("items", items);
        return new Act(TellPrompt.RESTOCK, in);
    }

    /** What the player typed, with the place names put back. */
    private String shown(String text) {
        String out = text.replace(" ,", ",");
        for (int i = this.places.size() - 1; i >= 0; i--) {
            out = out.replace("@" + i, this.places.get(i));
        }
        return out;
    }

    private static Unclear unclear(String part) {
        return new Unclear(JelloText.t("ai.plain.unclear", "“{0}” isn't clear.", TellText.oneLine(part, 60)));
    }

    /** Refuses a part that still holds a word which changes its meaning ("but not", "unless"). */
    private void plainOnly(String rest) throws Unclear {
        for (String word : rest.split(" ")) {
            if (CONDITIONS.contains(word)) {
                throw unclear(this.shown(rest));
            }
        }
    }

    // ---- Going -------------------------------------------------------------------------------------------------

    private void go(String verb, String said, List<Act> acts) throws Unclear {
        String rest = said.replaceFirst("^(?:back|over|on|straight|directly) (?=\\S)", "").replaceFirst("^(?:and )", "");
        String first = rest.isEmpty() ? "" : rest.split(" ")[0];
        if (first.equals("mining")) { // "go mining for diamonds"
            this.mine(rest.substring("mining".length()).strip().replaceFirst("^for ", ""), acts);
            return;
        }
        if (first.equals("up") || first.equals("down")) { // "go down to y 11", "go up 20 blocks"
            this.dig(rest, acts);
            return;
        }
        if (first.equals("exploring") || VERBS.contains(first) && !verb.equals("return")) { // "go mine 20 iron", "go get wood"
            List<String> again = new ArrayList<>(List.of(rest.split(" ")));
            again.set(0, first.equals("exploring") ? "explore" : first);
            this.clause(again, acts);
            return;
        }
        JsonObject in = new JsonObject();
        String target = rest.replaceFirst("^(?:to|towards)(?: |$)", "").strip();
        Matcher walk = Pattern.compile(",? ?(?:and )?(?:without (?:digging|breaking(?: anything| blocks)?|mining)|dont (?:dig|break anything|break blocks)|walking only|on foot)").matcher(target);
        if (walk.find()) {
            in.addProperty("walk_only", true);
            target = (target.substring(0, walk.start()) + target.substring(walk.end())).strip();
        }
        if (target.matches("exactly .+|.+ exactly")) {
            in.addProperty("how_close", "exact");
            target = target.replaceAll("^exactly | exactly$", "");
        }
        this.plainOnly(target);

        BlockPos feet = this.world.feet();
        Matcher labelled = Pattern.compile("x (-?\\d+)(?: ?, ?| )(?:y (-?\\d+)(?: ?, ?| ))?(?:and )?z (-?\\d+)").matcher(target);
        Matcher bare = Pattern.compile("(?:coords?|coordinates|position)? ?(-?\\d+)(?: ?, ?| )(-?\\d+)(?:(?: ?, ?| )(-?\\d+))?").matcher(target);
        Matcher level = Pattern.compile("(?:down |up )?(?:to )?(?:y|y level|level|layer) (-?\\d+)").matcher(target);
        if (labelled.matches() || bare.matches()) {
            boolean label = labelled.matches();
            String y = label ? labelled.group(2) : bare.matches() && bare.group(3) != null ? bare.group(2) : null;
            in.addProperty("x", Long.parseLong(label ? labelled.group(1) : bare.group(1)));
            in.addProperty("z", Long.parseLong(label ? labelled.group(3) : bare.group(3) != null ? bare.group(3) : bare.group(2)));
            if (y != null) {
                in.addProperty("y", Long.parseLong(y));
            }
            acts.add(new Act(TellPrompt.GO_TO, in));
            return;
        }
        if (level.matches()) {
            in.addProperty("x", feet.getX());
            in.addProperty("y", Long.parseLong(level.group(1)));
            in.addProperty("z", feet.getZ());
            acts.add(new Act(TellPrompt.GO_TO, in));
            return;
        }
        Matcher way = Pattern.compile("(?:(?:for )?(\\d+) (?:blocks? )?(?:to the )?(\\w+)|(?:the )?(\\w+) (?:for |by )?(\\d+)(?: blocks?)?)").matcher(target);
        if (way.matches()) {
            Direction dir = this.direction(way.group(2) != null ? way.group(2) : way.group(3));
            if (dir != null) {
                BlockPos to = feet.relative(dir, Math.min(TellParser.MAX_COORD, Integer.parseInt(way.group(1) != null ? way.group(1) : way.group(4))));
                in.addProperty("x", to.getX());
                in.addProperty("z", to.getZ());
                acts.add(new Act(TellPrompt.GO_TO, in));
                return;
            }
        }
        if (this.direction(target) != null) {
            throw new Unclear(JelloText.t("ai.plain.howFar", "Say how far, like “go 200 blocks north”."));
        }
        if (target.matches("(?:the |a |an )?(?:nearest|closest) .+|(?:a|an) .+")) {
            acts.add(this.toBlock(target));
            return;
        }
        String place = this.place(target);
        if (place.isEmpty()) {
            throw unclear(verb + (said.isEmpty() ? "" : " " + this.shown(said)));
        }
        if (!target.startsWith("@") && !place.equals("home") && this.block(place) != null) { // "go to diamonds"
            acts.add(this.toBlock(place));
            return;
        }
        in.addProperty("place", place);
        acts.add(new Act(TellPrompt.GO_TO, in));
    }

    /** "@0" → its name; else the words without "the" and "my". */
    private String place(String words) {
        String name = words.strip().replaceFirst("^(?:the|my|our|a|an|that|this) ", "");
        return name.matches("@\\d+") ? this.places.get(Integer.parseInt(name.substring(1))) : name;
    }

    private Act toBlock(String rest) throws Unclear {
        this.plainOnly(rest);
        String what = rest.replaceFirst("^(?:the |a |an |some )?(?:(?:nearest|closest) )?", "").replaceFirst("^some ", "").strip();
        String block = what.isEmpty() ? null : this.block(what);
        if (block == null) {
            throw new Unclear(JelloText.t("ai.tell.refuse.noBlock", "Jello doesn't know a block called “{0}”", this.shown(what.isEmpty() ? "…" : what)));
        }
        JsonObject in = new JsonObject();
        in.addProperty("block", block);
        return new Act(TellPrompt.GO_TO_BLOCK, in);
    }

    private Act follow(String rest) throws Unclear {
        this.plainOnly(rest);
        String who = rest.replaceFirst("^(?:the |a |an |that |player )*(?:(?:nearest|closest) )?", "").strip();
        if (who.isEmpty() || who.contains(" , ") || who.contains(" and ")) {
            throw unclear(("follow " + rest).strip());
        }
        JsonObject in = new JsonObject();
        boolean online = this.world.onlinePlayers().stream().anyMatch(who::equalsIgnoreCase);
        String mob = null;
        for (String form : AiItems.forms(who.replace(' ', '_'))) {
            String id = TellParser.blockOrEntityId(form);
            if (mob == null && id != null && this.world.entityKind(id) != TellWorld.EntityKind.MISSING) {
                mob = id;
            }
        }
        in.addProperty("target", online || mob == null ? who : mob);
        in.addProperty("kind", online || mob == null ? "player" : "mob");
        return new Act(TellPrompt.FOLLOW, in);
    }

    private Act explore(String rest) throws Unclear {
        JsonObject in = new JsonObject();
        String way = "outward";
        for (String word : rest.isEmpty() ? new String[0] : rest.split(" ")) {
            if (word.matches("\\d+")) {
                in.addProperty("blocks", Long.parseLong(word));
            } else if (word.matches("north|south|east|west")) {
                way = word;
            } else if (word.matches("ahead|forwards?|straight")) {
                way = "ahead";
            } else if (!word.matches("the|map|world|area|around|for|blocks?|to|towards|new|chunks|some|me|here|outwards?|out|further|more|a|bit")) {
                throw unclear(this.shown("explore " + rest));
            }
        }
        in.addProperty("direction", way);
        return new Act(TellPrompt.EXPLORE, in);
    }

    private @Nullable Direction direction(String word) {
        return switch (word) {
            case "north" -> Direction.NORTH;
            case "south" -> Direction.SOUTH;
            case "east" -> Direction.EAST;
            case "west" -> Direction.WEST;
            case "forward", "forwards", "ahead", "straight" -> this.world.facing();
            case "back", "backward", "backwards" -> this.world.facing().getOpposite();
            case "left" -> this.world.facing().getCounterClockWise();
            case "right" -> this.world.facing().getClockWise();
            default -> null;
        };
    }

    // ---- Mining ------------------------------------------------------------------------------------------------

    private void mine(String said, List<Act> acts) throws Unclear {
        String rest = " " + said + " ";
        String pattern = null;
        Matcher p = Pattern.compile(" (?:(?:with|by|in|using|a|an) )*(branch|strip)(?: ?-? ?(?:mine|mining))?(?: for)? ").matcher(rest);
        if (p.find()) {
            pattern = p.group(1);
            rest = rest.substring(0, p.start()) + " " + rest.substring(p.end());
        }
        Long y = null;
        Matcher at = Pattern.compile(" (?:down )?(?:at|on|around) (?:(?:y|y level|level|layer|height) (-?\\d+)|(-\\d+)) ").matcher(rest);
        if (at.find()) {
            y = Long.parseLong(at.group(1) != null ? at.group(1) : at.group(2));
            rest = rest.substring(0, at.start()) + " " + rest.substring(at.end());
        }
        boolean others = false;
        Matcher keep = Pattern.compile(" (?:, |and )?(?:keep|mine|collect|with) (?:the |any |all )?other ores(?: too| you find)? ").matcher(rest);
        if (keep.find()) {
            others = true;
            rest = rest.substring(0, keep.start()) + " " + rest.substring(keep.end());
        }
        Matcher where = Pattern.compile(" (?:at|in|near|from) (?:the |my |our )?(@\\d+) ").matcher(rest);
        if (where.find()) { // "mine 20 iron at Old Mine"
            JsonObject go = new JsonObject();
            go.addProperty("place", this.place(where.group(1)));
            acts.add(new Act(TellPrompt.GO_TO, go));
            rest = rest.substring(0, where.start()) + " " + rest.substring(where.end());
        }
        rest = rest.strip().replaceFirst("^(?:down|out|up|for) ", "");
        this.plainOnly(rest);

        // "20 iron and 10 coal" is two jobs, "20 iron and coal" is one.
        List<JsonArray> blocks = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        List<List<String>> drops = new ArrayList<>();
        List<String> words = new ArrayList<>();
        for (String phrase : phrases(rest)) {
            Matcher m = Pattern.compile("(?:(\\d+) )?(.+)").matcher(phrase);
            if (!m.matches()) {
                throw unclear(this.shown("mine " + said));
            }
            String what = m.group(2);
            if (what.matches("(?:down )?trees?") && m.group(1) != null) {
                throw new Unclear(JelloText.t("ai.plain.trees", "Say how many logs, like “chop 20 logs”."));
            }
            if (blocks.isEmpty() || m.group(1) != null) {
                blocks.add(new JsonArray());
                counts.add(m.group(1) == null ? 0 : Integer.parseInt(m.group(1)));
                drops.add(new ArrayList<>());
                words.add(what);
            } else {
                words.set(words.size() - 1, "");
            }
            for (String id : this.minable(what)) {
                blocks.getLast().add(id);
                List<String> left = DROPS.get(TellParser.oreName(id) != null ? TellParser.oreName(id) : id);
                drops.getLast().addAll(left != null ? left.stream().map(d -> "minecraft:" + d).toList() : List.of(id));
            }
        }
        for (int i = 0; i < blocks.size(); i++) {
            JsonObject in = new JsonObject();
            in.add("blocks", blocks.get(i));
            if (counts.get(i) > 0) {
                in.addProperty("count", counts.get(i));
            }
            if (pattern != null) {
                in.addProperty("pattern", pattern);
            }
            if (y != null) {
                in.addProperty("y", y);
            }
            if (others) {
                in.addProperty("keep_other_ores", true);
            }
            acts.add(new Act(TellPrompt.MINE, in, goalWord(words.get(i)), counts.get(i), List.copyOf(drops.get(i)), false));
        }
    }

    /** "20 iron, coal and some gold" → "20 iron", "coal", "gold". */
    private static List<String> phrases(String text) throws Unclear {
        List<String> out = new ArrayList<>();
        for (String part : text.split(" ?, ?(?:and )?| and | & ")) {
            String phrase = part.strip().replaceFirst("^(?:all |every |some |any |more |the |my |of |nearby |nearest |closest |a few |a bit of |a lot of |lots of )+", "")
                    .replaceFirst("^(?:a|an) ", "1 ").replaceFirst("^(\\d+) (?:more |blocks? of |pieces? of |of |the |some )+", "$1 ").replaceFirst(" (?:nearby|around here|around me|over there|there|here)$", "").strip();
            if (phrase.matches("0+ .*")) {
                throw unclear(phrase);
            }
            if (!phrase.isEmpty()) {
                out.add(phrase);
            }
        }
        return out;
    }

    /** The blocks a word means when mining: "logs" is every kind the game has, "ores" every ore. */
    private Collection<String> minable(String what) throws Unclear {
        String w = what.replaceFirst(" blocks?$", "");
        if (w.matches("(?:down )?(?:trees?|wood|logs?)")) {
            List<String> logs = AiItems.ids("logs").stream().filter(id -> id.endsWith("_log")
                    && this.world.blockKind(id) == TellWorld.BlockKind.OK).toList();
            if (!logs.isEmpty()) {
                return logs;
            }
        }
        if (w.matches("ores?")) {
            return List.of("diamond", "emerald", "gold", "iron", "copper", "redstone", "lapis", "coal");
        }
        if (w.matches("cobble(?:stone)?")) {
            return List.of("minecraft:stone");
        }
        String block = this.block(what);
        if (block == null) {
            throw new Unclear(JelloText.t("ai.tell.refuse.noBlock", "Jello doesn't know a block called “{0}”", this.shown(what)));
        }
        return List.of(block);
    }

    /** A block's short ore name or id for the words, plurals too; null when there is none. */
    private @Nullable String block(String words) {
        String w = words.strip().replace(' ', '_');
        List<String> tries = new ArrayList<>(AiItems.forms(w));
        if (w.endsWith("_wood")) {
            tries.addFirst(w.replaceFirst("_wood$", "_log")); // trees are logs; "oak wood" is bark on every side
        }
        tries.addAll(List.of(w + "s", w + "_log")); // "stone brick", "oak"
        if (w.matches(".+_blocks?")) {
            tries.addAll(AiItems.forms(w.replaceFirst("_blocks?$", "")));
        }
        if (w.matches("(?:wood(?:en)?_)?planks?")) {
            tries.add("oak_planks");
        }
        for (String form : tries) {
            String ore = TellParser.oreName(form.equals("debris") ? "ancient_debris" : form);
            if (ore != null) {
                return ore;
            }
            String id = TellParser.blockOrEntityId(form);
            if (id != null && this.world.blockKind(id) != TellWorld.BlockKind.MISSING) {
                return id;
            }
        }
        return null;
    }

    /** The goal tool's word for an item it can plan for, or null. */
    private static @Nullable String goalWord(String words) {
        String w = words.strip().replace(' ', '_');
        for (String form : AiItems.forms(w)) {
            if (TellParser.goalItem(form) != null) {
                return form;
            }
        }
        return null;
    }

    private void get(String verb, String said, List<Act> acts) throws Unclear {
        String rest = said.replaceFirst("^(?:me|us) ", "");
        if (rest.matches("(?:to|back to|home)\\b.*")) { // "get to Base"
            this.go("go", rest, acts);
            return;
        }
        Matcher from = Pattern.compile(".* (?:from|out of) (?:the |my |a |that |this |nearest |closest )*(@\\d+|chests?|barrel|storage|container|stash)").matcher(rest);
        if (from.matches()) {
            this.chest(true, rest, acts);
            return;
        }
        if (!verb.matches("make|craft|smelt") && TradeWords.enchanted(TradeWords.split(rest).things())) { // "get me a Mending book"
            this.trade(true, rest, acts);
            return;
        }
        this.plainOnly(rest);
        for (String phrase : phrases(rest)) {
            Matcher m = Pattern.compile("(?:(\\d+) )?(.+)").matcher(phrase);
            if (!m.matches()) {
                throw unclear(verb + " " + this.shown(said));
            }
            int count = m.group(1) == null ? 0 : Integer.parseInt(m.group(1));
            String what = m.group(2);
            String item = goalWord(what);
            boolean crafted = verb.matches("make|craft|smelt");
            if (item != null && count > 0 && this.goals) {
                String id = java.util.Objects.requireNonNull(TellParser.goalItem(item));
                acts.add(new Act(GET, new JsonObject(), item, count, AiItems.ids(id), false));
            } else if (!crafted && (what.matches("(?:trees?|wood|logs?)|cobble(?:stone)?|ores?") || this.block(what) != null)) {
                this.mine(phrase, acts);
            } else if (AiItems.ids(what).isEmpty()) {
                throw new Unclear(JelloText.t("ai.tell.refuse.noItem", "Jello doesn't know an item called “{0}”", this.shown(what)));
            } else if (item != null && count == 0) {
                throw new Unclear(JelloText.t("ai.plain.howMany", "Say how many, like “get 64 {0}”.", what));
            } else {
                throw new Unclear(JelloText.t("ai.plain.needsModel", "Getting {0} takes an AI model to plan; pick one in Settings › Tell Jello.", what));
            }
        }
    }

    // ---- Trading -----------------------------------------------------------------------------------------------

    /** "16 ender pearls", "a mending book for 20 emeralds, reroll", "all my sticks and 64 paper". */
    private void trade(boolean buy, String said, List<Act> acts) throws Unclear {
        TradeWords.Split split = TradeWords.split(said.replaceFirst("^(?:me|us) ", ""));
        this.plainOnly(split.things());
        List<String> things = phrases(split.things());
        if (things.isEmpty() || things.size() > 1 && !split.extras().isEmpty()) { // which of them is the price for?
            throw unclear((buy ? "buy " : "sell ") + this.shown(said));
        }
        for (String thing : things) {
            TradeWords.Read read = TradeWords.parse(buy, thing + " " + split.extras());
            JobSpec.Trade trade = read.trade();
            if (trade == null) {
                throw new Unclear(this.shown(String.valueOf(read.error())));
            }
            JsonObject in = new JsonObject();
            in.addProperty("action", buy ? "buy" : "sell");
            in.addProperty("item", trade.item());
            if (trade.enchantment() != null) {
                in.addProperty("enchantment", trade.enchantment());
            }
            if (trade.level() > 0) {
                in.addProperty("level", trade.level());
            }
            if (trade.count() > 0) {
                in.addProperty("count", trade.count());
            }
            if (trade.maxPrice() > 0) {
                in.addProperty("max_price", trade.maxPrice());
                in.addProperty("price_each", trade.each());
            }
            if (trade.reroll()) {
                in.addProperty("reroll", true);
            }
            if (trade.sellFirst()) {
                in.addProperty("sell_first", true);
            }
            acts.add(new Act(TellPrompt.TRADE, in));
        }
    }

    // ---- Digging and building ----------------------------------------------------------------------------------

    private void dig(String said, List<Act> acts) throws Unclear {
        if (said.matches(".*\\btunnel\\b.*")) {
            acts.add(this.tunnel(said));
            return;
        }
        Matcher down = Pattern.compile("(?:straight )?(?:down|up) (?:to (?:y|y level|level|layer) (-?\\d+)|(?:for |by )?(\\d+)(?: blocks?)?)").matcher(said);
        if (down.matches()) {
            BlockPos feet = this.world.feet();
            int by = down.group(2) == null ? 0 : Integer.parseInt(down.group(2));
            JsonObject in = new JsonObject();
            in.addProperty("x", feet.getX());
            in.addProperty("y", down.group(1) != null ? Integer.parseInt(down.group(1)) : feet.getY() + (said.contains("up") ? by : -by));
            in.addProperty("z", feet.getZ());
            acts.add(new Act(TellPrompt.GO_TO, in));
            return;
        }
        if (DIMS.matcher(said).find() || SIDE.matcher(said).find() || CORNERS.matcher(said).find()
                || said.matches("(?:out |up )?(?:a |an |the )?(?:\\w+ )?(?:hole|area|room|pit|box|space)\\b.*")) {
            acts.add(this.area(said));
            return;
        }
        this.mine(said, acts);
    }

    /** Dug as a box from the block ahead: {@code tunnel 3 x 3 50 long north}. */
    private Act tunnel(String said) throws Unclear {
        String rest = said;
        int width = 1;
        int height = 2;
        Matcher dims = DIMS.matcher(rest);
        if (dims.find()) {
            width = Integer.parseInt(dims.group(1));
            height = Integer.parseInt(dims.group(2));
            rest = rest.substring(0, dims.start()) + (dims.group(3) != null ? dims.group(3) + " long " : "") + rest.substring(dims.end());
        }
        int length = 0;
        Direction way = this.world.facing();
        String[] w = rest.strip().split(" ");
        for (int i = 0; i < w.length; i++) {
            Direction dir = this.direction(w[i]);
            if (dir != null) {
                way = dir;
            } else if (w[i].matches("\\d+")) {
                String unit = i + 1 < w.length && w[i + 1].matches("blocks?") && i + 2 < w.length ? w[i + 2] : i + 1 < w.length ? w[i + 1] : "";
                int n = Integer.parseInt(w[i]);
                if (unit.equals("wide")) {
                    width = n;
                } else if (unit.matches("high|tall")) {
                    height = n;
                } else if (length == 0) {
                    length = n;
                } else {
                    throw unclear(this.shown(said));
                }
            } else if (!w[i].matches("a|an|the|me|that|is|it|be|should|going|heading|leading|tunnel|blocks?|long|deep|wide|high|tall|for|to|towards|,|and|of|me|with|size|in|front|big|dig|")) {
                throw unclear(this.shown(said));
            }
        }
        if (length < 1) {
            throw new Unclear(JelloText.t("ai.plain.tunnelLong", "Say how long the tunnel is, like “dig a 3 by 3 tunnel 50 long”."));
        }
        if (width < 1 || height < 1 || width > TellParser.MAX_SIDE || height > TellParser.MAX_SIDE || length > TellParser.MAX_EXPLORE) {
            throw unclear(this.shown(said));
        }
        Direction right = way.getClockWise();
        BlockPos from = this.world.feet().relative(way).relative(right, -((width - 1) / 2));
        JsonObject in = new JsonObject();
        in.add("from", point(from));
        in.add("to", point(from.relative(way, length - 1).relative(right, width - 1).above(height - 1)));
        return new Act(TellPrompt.CLEAR_AREA, in);
    }

    /** Takes two corners or a size out of {@code rest} into {@code in}; returns what is left of the words. */
    private static String size(String rest, JsonObject in, String third) {
        String left = " " + rest + " ";
        Matcher c = CORNERS.matcher(left);
        if (c.find()) {
            in.add("from", point(Integer.parseInt(c.group(1)), Integer.parseInt(c.group(2)), Integer.parseInt(c.group(3))));
            in.add("to", point(Integer.parseInt(c.group(4)), Integer.parseInt(c.group(5)), Integer.parseInt(c.group(6))));
            return (left.substring(0, c.start()) + " " + left.substring(c.end())).replaceAll("\\s+", " ").strip();
        }
        Matcher one = Pattern.compile(" at (-?\\d+)[ ,]+(-?\\d+)[ ,]+(-?\\d+) ").matcher(left);
        if (one.find()) { // "place glass at 10 64 10"
            for (String corner : List.of("from", "to")) {
                in.add(corner, point(Integer.parseInt(one.group(1)), Integer.parseInt(one.group(2)), Integer.parseInt(one.group(3))));
            }
            return (left.substring(0, one.start()) + " " + left.substring(one.end())).replaceAll("\\s+", " ").strip();
        }
        Matcher d = DIMS.matcher(left);
        if (d.find()) {
            in.addProperty("width", Long.parseLong(d.group(1)));
            in.addProperty("length", Long.parseLong(d.group(2)));
            if (d.group(3) != null) {
                in.addProperty(third, Long.parseLong(d.group(3)));
            }
            left = left.substring(0, d.start()) + " " + left.substring(d.end());
        }
        Matcher s = SIDE.matcher(left);
        StringBuilder out = new StringBuilder();
        while (s.find()) {
            String side = switch (s.group(2)) {
                case "wide" -> "width";
                case "long" -> "length";
                default -> third;
            };
            in.addProperty(side, Long.parseLong(s.group(1)));
            s.appendReplacement(out, " ");
        }
        s.appendTail(out);
        return out.toString().replaceAll("\\s+", " ").strip();
    }

    private Act area(String said) throws Unclear {
        JsonObject in = new JsonObject();
        String rest = said;
        Matcher keep = Pattern.compile("(?:, ?|and |but )*(?:keep(?:ing)? (?:the |all |only )*(ores|everything|nothing))(?: only)?").matcher(rest);
        if (keep.find()) {
            in.addProperty("keep", keep.group(1));
            rest = rest.substring(0, keep.start()) + rest.substring(keep.end());
        }
        rest = size(rest, in, "depth");
        for (String word : rest.isEmpty() ? new String[0] : rest.split(" ")) {
            if (!word.matches("out|up|a|an|the|area|box|hole|pit|space|room|here|of|blocks?|this|in|front|ahead|me|big|,|and|with|size|that|is|land")) {
                throw unclear(this.shown(said));
            }
        }
        return new Act(TellPrompt.CLEAR_AREA, in);
    }

    private Act fill(String verb, String said) throws Unclear {
        JsonObject in = new JsonObject();
        this.plainOnly(said);
        String rest = " " + size(said, in, "height") + " ";
        if (verb.equals("replace") || verb.equals("swap")) {
            Matcher m = Pattern.compile(" (?:all |every |the |any )*(.+?) (?:with|by|for|to) (.+?) ").matcher(rest.replaceAll(" (?:in|inside) (?:the |a |an )?(?:area|box|room|space)?(?: in front of me)? *$", " ") + " ");
            if (!m.matches()) {
                throw unclear(this.shown(verb + " " + said));
            }
            JsonArray out = new JsonArray();
            for (String phrase : phrases(m.group(1))) {
                out.add(this.needBlock(phrase));
            }
            in.addProperty("mode", "replace");
            in.add("replace", out);
            in.addProperty("block", this.needBlock(m.group(2).strip()));
            return new Act(TellPrompt.FILL_BOX, in);
        }

        String mode = "fill";
        if (rest.matches(".* (?:hollow|shell|house|hut|room) .*") && !verb.equals("fill")) {
            mode = "shell";
        } else if (rest.contains(" walls ") || verb.equals("surround")) {
            mode = "walls";
        } else if (rest.contains(" wall ")) { // one wall: a box a block thick across the way the player looks
            if (in.has("length") && !in.has("height")) { // "a wall 10 by 4": across, then up
                in.add(in.has("width") ? "height" : "width", in.get("length"));
            } else if (in.has("length") && !in.has("width")) {
                in.add("width", in.get("length"));
            }
            if (!in.has("from")) {
                in.addProperty("length", 1);
            }
        } else if (rest.matches(".* (?:floor|platform) .*")) {
            in.addProperty("height", 1);
        } else if (verb.equals("build") && !rest.matches(".* (?:box|cube|block|area|pillar|tower) .*")) {
            throw new Unclear(JelloText.t("ai.plain.build", "Jello builds walls, floors, boxes and shells from words; open Schematics for anything else."));
        }
        if (rest.matches(".* (?:pillar|tower) .*")) {
            for (String side : List.of("width", "length")) {
                if (!in.has(side)) {
                    in.addProperty(side, 1);
                }
            }
        }
        List<String> block = new ArrayList<>(Arrays.asList(rest.strip().split(" ")));
        block.removeIf(w -> w.matches("a|an|the|with|of|out|from|using|in|made|walls?|shell|hollow|house|hut|room|box|cube|floor|platform|area|hole|pit|space|"
                + "pillar|tower|front|me|here|big|up|this|that|around|it|,|and|some|blocks?|size|empty|solid|ahead"));
        in.addProperty("mode", mode);
        if (block.isEmpty()) {
            throw new Unclear(JelloText.t("ai.plain.whichBlock", "Say which block, like “fill 5 by 5 by 3 with stone”."));
        }
        in.addProperty("block", this.needBlock(String.join(" ", block)));
        return new Act(TellPrompt.FILL_BOX, in);
    }

    private String needBlock(String words) throws Unclear {
        String block = this.block(words.replaceFirst("^(?:the|some|a|an|1) ", ""));
        if (block == null) {
            throw new Unclear(JelloText.t("ai.tell.refuse.noBlock", "Jello doesn't know a block called “{0}”", this.shown(words)));
        }
        if (block.contains(":")) {
            return block;
        }
        String solid = "minecraft:" + block + "_block"; // "gold walls" are gold blocks, not ore
        return !words.matches(".*\\bores?\\b.*") && this.world.blockKind(solid) == TellWorld.BlockKind.OK ? solid
                : "minecraft:" + block + (block.equals("ancient_debris") ? "" : "_ore");
    }

    // ---- Chests ------------------------------------------------------------------------------------------------

    private void chest(boolean take, String said, List<Act> acts) throws Unclear {
        String rest = said.strip();
        String place = null;
        Matcher where = Pattern.compile("(?:^|(.*) )(?:" + (take ? "from|out of" : "away in|into|inside|in|at|to|on") + ") ((?:(?!\\b(?:in|into|from|at|to)\\b).)+)").matcher(rest);
        if (where.matches()) {
            place = where.group(2).strip().replaceFirst("^(?:the |my |our |a |that |this |nearest |closest )+", "");
            rest = where.group(1) == null ? "" : where.group(1).strip();
            if (CHEST.contains(place)) {
                place = null;
            } else if (place.matches("@\\d+(?: chest)?")) {
                place = this.place(place.replace(" chest", ""));
            }
        }
        rest = rest.replaceFirst(" ?(?:in|into|inside) (?:the |a |my )?(?:chest|barrel)$", "").replaceFirst("^away | ?\\baway$", "").strip();
        if (place != null) {
            this.plainOnly(place);
        }
        this.plainOnly(rest);

        String what = rest.replaceAll("\\b(?:my|the|your) ", "").strip();
        List<JsonObject> puts = new ArrayList<>();
        List<List<String>> drops = new ArrayList<>();
        boolean loot = !take && LOOT.contains(what);
        if (what.isEmpty() && take) {
            throw unclear(this.shown("take " + said));
        }
        if (what.isEmpty() || loot || EVERYTHING.contains(what)) {
            puts.add(new JsonObject());
            drops.add(List.of());
        } else {
            JsonObject open = null;
            for (String phrase : phrases(what)) {
                Matcher m = Pattern.compile("(?:(\\d+) )?(.+)").matcher(phrase);
                List<String> ids = m.matches() ? AiItems.ids(m.group(2)) : List.of();
                if (ids.isEmpty()) {
                    throw new Unclear(JelloText.t("ai.tell.refuse.noItem", "Jello doesn't know an item called “{0}”", this.shown(phrase)));
                }
                JsonObject in = m.group(1) == null && open != null ? open : new JsonObject();
                if (in != open) {
                    puts.add(in);
                    drops.add(new ArrayList<>());
                    in.add("items", new JsonArray());
                }
                if (m.group(1) != null) {
                    in.addProperty("count", Integer.parseInt(m.group(1)));
                } else {
                    open = in;
                }
                ids.forEach(in.getAsJsonArray("items")::add);
                drops.get(puts.indexOf(in)).addAll(ids);
            }
        }
        for (int i = 0; i < puts.size(); i++) {
            JsonObject in = puts.get(i);
            in.addProperty("action", take ? "take" : "put");
            if (place != null) {
                in.addProperty("place", place);
            }
            acts.add(new Act(TellPrompt.STASH, in, null, 0, List.copyOf(drops.get(i)), loot));
        }
    }

    // ---- JSON --------------------------------------------------------------------------------------------------

    private static JsonArray array(List<String> values) {
        JsonArray out = new JsonArray();
        values.forEach(out::add);
        return out;
    }

    private static JsonObject point(BlockPos pos) {
        return point(pos.getX(), pos.getY(), pos.getZ());
    }

    private static JsonObject point(int x, int y, int z) {
        JsonObject out = new JsonObject();
        out.addProperty("x", x);
        out.addProperty("y", y);
        out.addProperty("z", z);
        return out;
    }
}
