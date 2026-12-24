package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The {@code .ai} chat grammar (boards 14, 27 and f08): {@code goto, mine, tunnel, area, farm, follow, explore, pause, resume, stop,
 * queue, engine}, and {@code then} to queue what follows. {@link #parse} turns a line into pieces without touching the
 * game; {@link #complete} gives whole-line suggestions. The world comes in through {@link World}, so this is testable.
 */
public final class AiGrammar {
    public static final List<String> VERBS = List.of("goto", "mine", "tunnel", "area", "fill", "walls", "shell", "replace", "farm", "follow", "explore",
            "put", "store", "take", "buy", "sell", "sort", "storage", "keep", "restock", "design", "pause", "resume", "stop", "queue", "engine", "report");
    /** Farm words after the box: crops, then how ({@link #farm}). */
    static final List<String> FARM_WORDS = List.of("wheat", "carrots", "potatoes", "beetroot", "wart", "cane", "melons",
            "pumpkins", "cocoa", "berries", "keep", "bonemeal", "nochest");
    /** Words that change nothing: "farm all crops here", "farm wheat and carrots", "keep farming". */
    private static final List<String> FILLERS = List.of("here", "around", "me", "all", "crops", "and", "farming", "my", "the");
    /** "Around me" when no size is given. */
    public static final int FARM_RADIUS = 20;
    static final List<String> PATTERNS = List.of("branch", "strip", "nearest", "tunnel");
    static final List<String> DIRECTIONS = List.of("north", "south", "east", "west");

    /** What the grammar reads from the game. */
    public interface World {
        List<Place> places();

        BlockPos feet();

        ResourceKey<Level> dimension();

        /** Other players' names in this world. */
        List<String> players();

        /** Entity type paths of mobs nearby ("zombie"). */
        List<String> mobs();

        boolean isBlock(String id);

        boolean isEntity(String id);

        /** The block under the crosshair; null when none. */
        @Nullable BlockPos look();

        /** The Area box being previewed (Atlas or the Area screen); null when none. */
        JobSpec.@Nullable Area selection();

        AiSettings settings();

        /** The chest "put" and "take" mean when no place is named ({@link KnownChests#pick}); null when there is none. */
        JobSpec.@Nullable Place chest(boolean take, List<String> items);

        /** What the storage room is called. */
        default String storage() {
            return JelloText.t("ai.storage.name", "Storage");
        }
    }

    /** A saved place. {@code home} for the place marked as home. */
    public record Place(String name, BlockPos pos, ResourceKey<Level> dimension, boolean yKnown, boolean home) {
    }

    /** One piece of a line. */
    public sealed interface Piece {
    }

    /** A job to start (the first) or queue (the rest). */
    public record Job(JobSpec spec) implements Piece {
    }

    /** A place in another dimension: the pathing service routes it through portals. */
    public record Travel(Place place) implements Piece {
    }

    /** pause, resume, stop, queue list|next|clear, engine [auto|jello|baritone]. */
    public record Action(String verb, @Nullable String arg) implements Piece {
    }

    /** The line was not understood: why. */
    public record Error(String why) implements Piece {
    }

    /** Best Y for the common ores (Integer.MIN_VALUE: where the player stands). */
    record Ore(String word, List<String> blocks, int bestY, boolean countable) {
    }

    static final Map<String, Ore> ORES = new LinkedHashMap<>();

    static {
        ore("diamond", -58, true, "diamond_ore", "deepslate_diamond_ore");
        ore("iron", 16, false, "iron_ore", "deepslate_iron_ore");
        ore("gold", -16, false, "gold_ore", "deepslate_gold_ore");
        ore("redstone", -58, false, "redstone_ore", "deepslate_redstone_ore");
        ore("lapis", 0, false, "lapis_ore", "deepslate_lapis_ore");
        ore("coal", 96, false, "coal_ore", "deepslate_coal_ore");
        ore("copper", 48, false, "copper_ore", "deepslate_copper_ore");
        ore("emerald", Integer.MIN_VALUE, true, "emerald_ore", "deepslate_emerald_ore");
        ore("debris", 15, false, "ancient_debris");
        ore("quartz", Integer.MIN_VALUE, false, "nether_quartz_ore");
    }

    private static void ore(String word, int bestY, boolean countable, String... ids) {
        List<String> blocks = new ArrayList<>();
        for (String id : ids) {
            blocks.add("minecraft:" + id);
        }
        ORES.put(word, new Ore(word, List.copyOf(blocks), bestY, countable));
    }

    private final World world;

    public AiGrammar(World world) {
        this.world = world;
    }

    // =================================================================================================================
    // Parsing
    // =================================================================================================================

    /** The pieces of a line, split at "then". Empty for a blank line. */
    public List<Piece> parse(String line) {
        List<Piece> pieces = new ArrayList<>();
        for (List<String> part : parts(words(line))) {
            if (!part.isEmpty()) {
                pieces.add(this.piece(part));
            }
        }
        return pieces;
    }

    static List<String> words(String line) {
        List<String> out = new ArrayList<>();
        for (String w : line.trim().split("\\s+")) {
            if (!w.isEmpty()) {
                out.add(w);
            }
        }
        return out;
    }

    static List<List<String>> parts(List<String> words) {
        List<List<String>> out = new ArrayList<>();
        List<String> current = new ArrayList<>();
        for (String w : words) {
            if (w.equalsIgnoreCase("then")) {
                out.add(current);
                current = new ArrayList<>();
            } else {
                current.add(w);
            }
        }
        out.add(current);
        return out;
    }

    private Piece piece(List<String> w) {
        String verb = w.getFirst().toLowerCase(Locale.ROOT);
        List<String> args = w.subList(1, w.size());
        return switch (verb) {
            case "goto", "go" -> this.goTo(args);
            case "mine" -> this.mine(args);
            case "tunnel" -> this.tunnel(args);
            case "area" -> this.area(args);
            case "fill" -> this.fill(JobSpec.Fill.Shape.FILL, args);
            case "walls" -> this.fill(JobSpec.Fill.Shape.WALLS, args);
            case "shell" -> this.fill(JobSpec.Fill.Shape.SHELL, args);
            case "replace" -> this.fill(JobSpec.Fill.Shape.REPLACE, args);
            case "farm" -> this.farm(args);
            case "follow" -> this.follow(args);
            case "explore" -> this.explore(args);
            case "put", "store" -> this.chest(false, args);
            case "take" -> this.chest(true, args);
            case "buy", "sell" -> trade(verb.equals("buy"), args);
            case "design" -> new Error(JelloText.t("ai.cmd.design.alone", "Put “design” on a line of its own."));
            case "sort", "storage", "keep", "restock" -> StorageGrammar.piece(verb, args, this.world);
            case "pause", "resume", "stop" -> args.isEmpty() ? new Action(verb, null) : extra(verb);
            case "queue" -> this.queue(args);
            case "engine" -> this.engine(args);
            case "report" -> new Action(verb, args.isEmpty() ? null : String.join(" ", args));
            default -> new Error(JelloText.t("ai.cmd.unknown2",
                    "Not a Jello AI command: {0}. Try goto, mine, tunnel, area, follow, explore, put, take, pause, resume, stop, queue or engine.",
                    w.getFirst()));
        };
    }

    private static Error extra(String verb) {
        return new Error(JelloText.t("ai.cmd.noArgs", "{0} takes nothing after it", verb));
    }

    private static Piece trade(boolean buy, List<String> args) {
        TradeWords.Read read = TradeWords.parse(buy, String.join(" ", args));
        return read.trade() != null ? new Job(read.trade()) : new Error(String.valueOf(read.error()));
    }

    // ---- goto ----

    private Piece goTo(List<String> args) {
        if (args.isEmpty()) {
            return new Error(JelloText.t("ai.cmd.goto.what", "Go where? A place, “x z”, “x y z” or “here”"));
        }
        ResourceKey<Level> dim = this.world.dimension();
        if (args.size() == 1 && args.getFirst().equalsIgnoreCase("here")) {
            BlockPos look = this.world.look();
            if (look == null) {
                return new Error(JelloText.t("ai.cmd.goto.lookFirst", "Look at a block first"));
            }
            return new Job(new JobSpec.GoTo(look.above(), dim, true, coords(look), JobSpec.Precision.NEAR, 1, false, false));
        }
        if ((args.size() == 2 || args.size() == 3) && args.stream().allMatch(AiGrammar::isCoord)) {
            BlockPos feet = this.world.feet();
            int x = coord(args.get(0), feet.getX());
            if (args.size() == 2) {
                int z = coord(args.get(1), feet.getZ());
                BlockPos pos = new BlockPos(x, feet.getY(), z);
                return new Job(new JobSpec.GoTo(pos, dim, false, x + " " + z, JobSpec.Precision.COLUMN, 0, false, false));
            }
            BlockPos pos = new BlockPos(x, coord(args.get(1), feet.getY()), coord(args.get(2), feet.getZ()));
            return new Job(new JobSpec.GoTo(pos, dim, true, coords(pos), JobSpec.Precision.NEAR, 1, false, false));
        }
        String name = String.join(" ", args);
        Place place = this.place(name);
        if (place == null) {
            return new Error(JelloText.t("ai.cmd.goto.noPlace", "No place called {0}", name));
        }
        if (!place.dimension().equals(dim)) {
            return new Travel(place);
        }
        return new Job(new JobSpec.GoTo(place.pos(), dim, place.yKnown(), place.name(),
                place.yKnown() ? JobSpec.Precision.NEAR : JobSpec.Precision.COLUMN, place.yKnown() ? 2 : 0, false, false));
    }

    /** Exact name, then home, then one place whose name starts with or contains it (this dimension first). */
    @Nullable Place place(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        List<Place> places = this.world.places();
        for (Place p : places) {
            if (p.name().equalsIgnoreCase(name)) {
                return p;
            }
        }
        if (lower.equals("home")) {
            Place home = null;
            for (Place p : places) {
                if (p.home() && (home == null || p.dimension().equals(this.world.dimension()))) {
                    home = p;
                }
            }
            if (home != null) {
                return home;
            }
        }
        for (boolean prefix : new boolean[]{true, false}) {
            List<Place> found = new ArrayList<>();
            for (Place p : places) {
                String n = p.name().toLowerCase(Locale.ROOT);
                if (prefix ? n.startsWith(lower) : n.contains(lower)) {
                    found.add(p);
                }
            }
            List<Place> here = found.stream().filter(p -> p.dimension().equals(this.world.dimension())).toList();
            if (here.size() == 1) {
                return here.getFirst();
            }
            if (found.size() == 1) {
                return found.getFirst();
            }
        }
        return null;
    }

    static boolean isCoord(String s) {
        return s.matches("~(-?\\d+)?|-?\\d+");
    }

    static int coord(String s, int base) {
        if (s.startsWith("~")) {
            return s.length() == 1 ? base : base + Integer.parseInt(s.substring(1));
        }
        return Integer.parseInt(s);
    }

    static String coords(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    // ---- mine and tunnel ----

    private Piece mine(List<String> args) {
        List<String> name = new ArrayList<>();
        int count = 0;
        boolean counted = false;
        JobSpec.Pattern pattern = null;
        int y = Integer.MIN_VALUE;
        boolean yGiven = false;
        for (int i = 0; i < args.size(); i++) {
            String a = args.get(i).toLowerCase(Locale.ROOT);
            if (a.equals("y") && i + 1 < args.size() && args.get(i + 1).matches("-?\\d+")) {
                y = Integer.parseInt(args.get(++i));
                yGiven = true;
            } else if (a.matches("\\d+") && !counted && !name.isEmpty()) {
                count = Integer.parseInt(a);
                counted = true;
            } else if (pattern == null && !name.isEmpty() && pattern(a) != null) {
                pattern = pattern(a);
            } else if (!counted && pattern == null) {
                name.add(a);
            } else {
                return new Error(JelloText.t("ai.cmd.mine.form", "Say it as: mine diamond 32 branch"));
            }
        }
        if (name.isEmpty()) {
            return new Error(JelloText.t("ai.cmd.mine.what", "Mine what? For example: mine diamond 32"));
        }
        String word = String.join("_", name);
        Ore ore = this.ore(word);
        if (ore == null) {
            return new Error(JelloText.t("ai.mine.unknownBlock", "Not a block: {0}", String.join(" ", name)));
        }
        if (pattern == null) {
            pattern = ore.bestY() != Integer.MIN_VALUE ? JobSpec.Pattern.BRANCH : JobSpec.Pattern.NEAREST_KNOWN;
        }
        if (!yGiven && pattern == JobSpec.Pattern.BRANCH) {
            y = ore.bestY();
        }
        boolean tunnel = pattern == JobSpec.Pattern.TUNNEL;
        MineRules rules = this.world.settings().mineRules();
        String noun = ore.countable() && count != 1 ? ore.word() + "s" : ore.word();
        String label = count > 0 ? count + " " + noun : noun;
        return new Job(new JobSpec.Mine(ore.blocks(), count, pattern, y, 3, 32, tunnel ? 3 : 1, tunnel ? 3 : 2, null, true,
                rules, label));
    }

    static JobSpec.@Nullable Pattern pattern(String word) {
        return switch (word) {
            case "branch" -> JobSpec.Pattern.BRANCH;
            case "strip" -> JobSpec.Pattern.STRIP;
            case "tunnel" -> JobSpec.Pattern.TUNNEL;
            case "nearest" -> JobSpec.Pattern.NEAREST_KNOWN;
            case "seen" -> JobSpec.Pattern.SEEN;
            default -> null;
        };
    }

    /** A word the player typed, as the blocks to mine: a known ore, "X_ore" and its deepslate twin, or a block id. */
    @Nullable Ore ore(String typed) {
        String word = typed.startsWith("minecraft:") ? typed.substring("minecraft:".length()) : typed;
        Ore known = ORES.get(word);
        if (known == null && word.endsWith("s")) {
            known = ORES.get(word.substring(0, word.length() - 1));
        }
        if (known == null && word.equals("ancient_debris")) {
            known = ORES.get("debris");
        }
        if (known != null) {
            return known;
        }
        if (word.contains(":")) {
            return this.world.isBlock(word) ? new Ore(word, List.of(word), Integer.MIN_VALUE, false) : null;
        }
        String ore = "minecraft:" + word + "_ore";
        if (this.world.isBlock(ore)) {
            String deep = "minecraft:deepslate_" + word + "_ore";
            return new Ore(word.replace('_', ' '), this.world.isBlock(deep) ? List.of(ore, deep) : List.of(ore), Integer.MIN_VALUE, false);
        }
        String id = "minecraft:" + word;
        return this.world.isBlock(id) ? new Ore(word.replace('_', ' '), List.of(id), Integer.MIN_VALUE, false) : null;
    }

    /** Longest tunnel a command can ask for: the pattern's own straight-run limit. */
    static final int TUNNEL_MAX = 1024;

    /** {@code tunnel [height width [length]]}, as Baritone takes it; without a length it digs until stopped. */
    private Piece tunnel(List<String> args) {
        int height = 2;
        int width = 1;
        int length = 0;
        if (!args.isEmpty()) {
            if (args.size() < 2 || args.size() > 3 || !args.stream().allMatch(a -> a.matches("\\d+"))) {
                return new Error(JelloText.t("ai.cmd.tunnel.form2", "Say it as: tunnel, tunnel height width, or tunnel height width length"));
            }
            height = Math.max(2, Math.min(8, Integer.parseInt(args.get(0))));
            width = Math.max(1, Math.min(8, Integer.parseInt(args.get(1))));
            if (args.size() == 3) {
                length = Math.max(1, Math.min(TUNNEL_MAX, Integer.parseInt(args.get(2))));
            }
        }
        String label = length > 0 ? JelloText.t("ai.cmd.tunnel.label_long", "a {0}×{1} tunnel, {2} long", width, height, length)
                : JelloText.t("ai.cmd.tunnel.label", "a {0}×{1} tunnel", width, height);
        return new Job(new JobSpec.Mine(List.of(), 0, JobSpec.Pattern.TUNNEL, Integer.MIN_VALUE, 3, 0, width, height, null, true,
                this.world.settings().mineRules(), label, length));
    }

    // ---- area ----

    private Piece area(List<String> args) {
        if (args.size() == 1 && args.getFirst().equalsIgnoreCase("sel")) {
            JobSpec.Area box = this.world.selection();
            return box != null ? new Job(box)
                    : new Error(JelloText.t("ai.cmd.area.noSel", "Mark a box in the Atlas or the Area screen first"));
        }
        if (args.size() != 6 || !args.stream().allMatch(AiGrammar::isCoord)) {
            return new Error(JelloText.t("ai.cmd.area.form", "Give two corners (x y z x y z), or “sel” for the Atlas box"));
        }
        BlockPos feet = this.world.feet();
        BlockPos a = new BlockPos(coord(args.get(0), feet.getX()), coord(args.get(1), feet.getY()), coord(args.get(2), feet.getZ()));
        BlockPos b = new BlockPos(coord(args.get(3), feet.getX()), coord(args.get(4), feet.getY()), coord(args.get(5), feet.getZ()));
        JobSpec.Area draft = new JobSpec.Area(a, b, JobSpec.AreaOrder.LAYERS, JobSpec.Keep.ORES, false, true,
                this.world.settings().mineRules(), "");
        String label = draft.sizeX() + "×" + draft.sizeY() + "×" + draft.sizeZ();
        return new Job(new JobSpec.Area(a, b, JobSpec.AreaOrder.LAYERS, JobSpec.Keep.ORES, false, true,
                this.world.settings().mineRules(), label));
    }

    // ---- fill, walls, shell, replace ----

    /**
     * The block ({@code oak_planks} or {@code oak planks}; after {@code replace}: the blocks to take out, commas between,
     * then {@code with} the new one), then in any order two corners as x y z x y z or {@code sel} for the marked box (which
     * it takes when none is given), {@code swap} to take out what is there first, {@code empty} to clear the inside and
     * {@code nochest} to use the bag only.
     */
    private Piece fill(JobSpec.Fill.Shape shape, List<String> args) {
        boolean replaces = shape == JobSpec.Fill.Shape.REPLACE;
        BlockPos feet = this.world.feet();
        BlockPos a = null;
        BlockPos b = null;
        boolean swap = false;
        boolean empty = false;
        boolean chests = true;
        boolean with = !replaces;
        List<String> out = new ArrayList<>();
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < args.size(); i++) {
            String w = args.get(i).toLowerCase(Locale.ROOT);
            if (coords(args, i, 6)) {
                a = new BlockPos(coord(args.get(i), feet.getX()), coord(args.get(i + 1), feet.getY()), coord(args.get(i + 2), feet.getZ()));
                b = new BlockPos(coord(args.get(i + 3), feet.getX()), coord(args.get(i + 4), feet.getY()), coord(args.get(i + 5), feet.getZ()));
                i += 5;
            } else if (w.equals("swap")) {
                swap = true;
            } else if (w.equals("empty")) {
                empty = true;
            } else if (w.equals("nochest")) {
                chests = false;
            } else if (!with && (w.equals("with") || w.equals("and") || w.endsWith(","))) {
                name.append(name.isEmpty() || w.equals("with") || w.equals("and") ? "" : "_")
                        .append(w.endsWith(",") ? w.substring(0, w.length() - 1) : "");
                with = w.equals("with");
                if (!name.isEmpty()) {
                    out.add(name.toString());
                }
                name.setLength(0);
            } else if (isCoord(w)) {
                return new Error(JelloText.t("ai.cmd.area.form", "Give two corners (x y z x y z), or “sel” for the Atlas box"));
            } else if (!w.equals("sel")) {
                name.append(name.isEmpty() ? "" : "_").append(w);
            }
        }
        if (name.isEmpty() || !with || replaces && out.isEmpty()) {
            return new Error(replaces ? JelloText.t("ai.cmd.replace.form", "Say which blocks and what with: replace stone with glass")
                    : JelloText.t("ai.cmd.fill.what", "With which block? For example oak_planks"));
        }
        List<String> ids = new ArrayList<>();
        out.add(name.toString());
        for (String n : out) {
            String id = n.contains(":") ? n : "minecraft:" + n;
            if (!this.world.isBlock(id)) {
                return new Error(JelloText.t("ai.mine.unknownBlock", "Not a block: {0}", n));
            }
            ids.add(id);
        }
        if (a == null) {
            JobSpec.Area box = this.world.selection();
            if (box == null) {
                return new Error(JelloText.t("ai.cmd.area.noSel", "Mark a box in the Atlas or the Area screen first"));
            }
            a = box.corner1();
            b = box.corner2();
        }
        return new Job(fillSpec(a, b, shape, ids.getLast(), ids.subList(0, ids.size() - 1), swap, empty, chests));
    }

    /** The spec with its size for a label. */
    public static JobSpec.Fill fillSpec(BlockPos a, BlockPos b, JobSpec.Fill.Shape shape, String block, List<String> replace,
                                        boolean swap, boolean clearInside, boolean chests) {
        JobSpec.Fill draft = new JobSpec.Fill(a, b, shape, block, replace, swap, clearInside, chests, "");
        return new JobSpec.Fill(a, b, shape, block, replace, swap, clearInside, chests,
                draft.sizeX() + "×" + draft.sizeY() + "×" + draft.sizeZ());
    }

    // ---- farm ----

    /**
     * {@code farm}, then in any order: where ({@code here}, how many blocks each way, {@code box x z x z}, two corners as
     * x y z x y z, or {@code sel} for the Atlas box; around the player and {@value #FARM_RADIUS} blocks when none is
     * given), crops (every one when none is named), {@code keep} to keep farming, {@code bonemeal} to use bone meal and
     * {@code nochest} to stop when the bag is full instead of filling the nearest chest in the farm.
     */
    private Piece farm(List<String> args) {
        BlockPos feet = this.world.feet();
        BlockPos a = null;
        BlockPos b = null;
        int radius = -1;
        List<JobSpec.Crop> crops = new ArrayList<>();
        boolean keep = false;
        boolean boneMeal = false;
        boolean store = true;
        for (int i = 0; i < args.size(); i++) {
            String w = args.get(i).toLowerCase(Locale.ROOT).replaceFirst(",$", "");
            String after = i + 1 < args.size() ? args.get(i + 1).toLowerCase(Locale.ROOT).replaceFirst(",$", "") : "";
            JobSpec.Crop crop = crop(w);
            if (crop != null) {
                if (!crops.contains(crop)) {
                    crops.add(crop);
                }
            } else if (coords(args, i, 6)) {
                a = new BlockPos(coord(args.get(i), feet.getX()), coord(args.get(i + 1), feet.getY()), coord(args.get(i + 2), feet.getZ()));
                b = new BlockPos(coord(args.get(i + 3), feet.getX()), coord(args.get(i + 4), feet.getY()), coord(args.get(i + 5), feet.getZ()));
                i += 5;
            } else if (w.equals("box") && coords(args, i + 1, 6)) {
                continue; // "box" before full corners: read on the next turn
            } else if (w.equals("box") && coords(args, i + 1, 4)) {
                // X and Z alone: the player's floor, one block higher than "around me" so it can be told from it
                a = new BlockPos(coord(args.get(i + 1), feet.getX()), feet.getY() - JobSpec.Farm.AROUND_HEIGHT, coord(args.get(i + 2), feet.getZ()));
                b = new BlockPos(coord(args.get(i + 3), feet.getX()), feet.getY() + JobSpec.Farm.AROUND_HEIGHT + 1, coord(args.get(i + 4), feet.getZ()));
                i += 4;
            } else if (w.equals("sel")) {
                JobSpec.Area box = this.world.selection();
                if (box == null) {
                    return new Error(JelloText.t("ai.cmd.area.noSel", "Mark a box in the Atlas or the Area screen first"));
                }
                a = box.corner1();
                b = box.corner2();
            } else if (w.matches("\\d{1,6}") && radius < 0) {
                radius = Math.max(1, Math.min(Integer.parseInt(w), 64));
            } else if (w.equals("keep")) {
                keep = true;
            } else if (w.equals("once")) {
                keep = false;
            } else if (w.equals("bonemeal") || w.equals("bone_meal") || w.equals("bone") && after.equals("meal")) {
                boneMeal = true;
                i += w.equals("bone") ? 1 : 0;
            } else if (w.equals("nochest")) {
                store = false;
            } else if (!FILLERS.contains(w) && !(w.equals("nether") && crop(after) == JobSpec.Crop.NETHER_WART)
                    && !(w.equals("sweet") && crop(after) == JobSpec.Crop.SWEET_BERRIES)) {
                return new Error(JelloText.t("ai.cmd.farm.say",
                        "Say it as: farm [here 32, or box x z x z] [wheat carrots …] [keep] [bonemeal]"));
            }
        }
        if (radius < 0) {
            radius = FARM_RADIUS;
        }
        String what = crops.isEmpty() ? null : String.join(", ", crops.stream().map(AiGrammar::cropWord).toList());
        if (a == null) {
            String label = what != null ? what : JelloText.t("ai.cmd.farm.around", "around you");
            return new Job(JobSpec.Farm.around(feet, radius, List.copyOf(crops), store, null, boneMeal, keep, label));
        }
        JobSpec.Farm draft = new JobSpec.Farm(a, b, List.copyOf(crops), store, null, boneMeal, keep, "");
        String label = what != null ? what : draft.sizeX() + "×" + draft.sizeZ();
        return new Job(new JobSpec.Farm(a, b, List.copyOf(crops), store, null, boneMeal, keep, label));
    }

    /** Whether {@code n} coordinates stand at {@code from}. */
    private static boolean coords(List<String> args, int from, int n) {
        return args.size() >= from + n && args.subList(from, from + n).stream().allMatch(AiGrammar::isCoord);
    }

    /** The crop a word names ("wheat", "carrot", "wart", "cane", "berries"), or null. */
    public static JobSpec.@Nullable Crop crop(String word) {
        return switch (word.toLowerCase(Locale.ROOT)) {
            case "wheat" -> JobSpec.Crop.WHEAT;
            case "carrot", "carrots" -> JobSpec.Crop.CARROTS;
            case "potato", "potatoes" -> JobSpec.Crop.POTATOES;
            case "beetroot", "beetroots", "beet", "beets" -> JobSpec.Crop.BEETROOT;
            case "wart", "netherwart", "nether_wart" -> JobSpec.Crop.NETHER_WART;
            case "cane", "sugarcane", "sugar_cane", "sugar" -> JobSpec.Crop.SUGAR_CANE;
            case "melon", "melons" -> JobSpec.Crop.MELON;
            case "pumpkin", "pumpkins" -> JobSpec.Crop.PUMPKIN;
            case "cocoa", "cocoa_beans" -> JobSpec.Crop.COCOA;
            case "berries", "berry", "sweet_berries" -> JobSpec.Crop.SWEET_BERRIES;
            default -> null;
        };
    }

    /** A crop as a short word for labels ("wheat", "sugar cane"). */
    public static String cropWord(JobSpec.Crop crop) {
        return switch (crop) {
            case WHEAT -> JelloText.t("ai.crop.wheat", "wheat");
            case CARROTS -> JelloText.t("ai.crop.carrots", "carrots");
            case POTATOES -> JelloText.t("ai.crop.potatoes", "potatoes");
            case BEETROOT -> JelloText.t("ai.crop.beetroot", "beetroot");
            case NETHER_WART -> JelloText.t("ai.crop.wart", "nether wart");
            case SUGAR_CANE -> JelloText.t("ai.crop.cane", "sugar cane");
            case MELON -> JelloText.t("ai.crop.melon", "melons");
            case PUMPKIN -> JelloText.t("ai.crop.pumpkin", "pumpkins");
            case COCOA -> JelloText.t("ai.crop.cocoa", "cocoa");
            case SWEET_BERRIES -> JelloText.t("ai.crop.berries", "sweet berries");
        };
    }

    // ---- put and take ----

    /** {@code put [count] items [in place]}, {@code take [count] items [from place]}; the count may come last too. */
    private Piece chest(boolean take, List<String> args) {
        int at = -1;
        for (int i = 0; i < args.size(); i++) {
            if (List.of("in", "into", "at", "from", "to").contains(args.get(i).toLowerCase(Locale.ROOT))) {
                at = i;
                break;
            }
        }
        List<String> what = new ArrayList<>(at < 0 ? args : args.subList(0, at));
        int count = 0;
        for (int i : new int[]{0, what.size() - 1}) {
            if (count == 0 && !what.isEmpty() && what.get(i).matches("\\d{1,5}")) {
                count = Integer.parseInt(what.remove(i));
            }
        }
        List<String> items = new ArrayList<>();
        String typed = String.join(" ", what).toLowerCase(Locale.ROOT);
        if (!List.of("", "everything", "all").contains(typed)) {
            for (String name : typed.split("\\s*,\\s*|\\s+and\\s+")) {
                List<String> ids = AiItems.ids(name);
                if (ids.isEmpty()) {
                    return new Error(JelloText.t("ai.cmd.chest.noItem", "Not an item: {0}", name));
                }
                ids.stream().filter(id -> !items.contains(id)).forEach(items::add);
            }
        } else if (typed.isEmpty() || count > 0) {
            return new Error(take ? JelloText.t("ai.cmd.take.form", "Say it as: take 32 cobblestone from Storage")
                    : JelloText.t("ai.cmd.put.form", "Say it as: put 32 cobblestone in Storage, or put everything"));
        }
        JobSpec.Place place;
        String name = at < 0 ? "" : String.join(" ", args.subList(at + 1, args.size())).replaceFirst("(?i)^(the|my) ", "");
        Place saved = name.isEmpty() ? null : this.place(name);
        if (saved != null) {
            if (!saved.dimension().equals(this.world.dimension())) {
                return new Error(JelloText.t("ai.goto.otherDimension", "That place is in another dimension"));
            }
            place = new JobSpec.Place(saved.name(), saved.pos(), saved.dimension());
        } else if (name.isEmpty() || name.equalsIgnoreCase("chest")) {
            place = this.world.chest(take, items);
            if (place == null) {
                return new Error(noChest(take, items));
            }
        } else {
            return new Error(JelloText.t("ai.cmd.goto.noPlace", "No place called {0}", name));
        }
        return new Job(new JobSpec.Stash(place, place.name(), take, items, count));
    }

    /** Why "the chest" is none. */
    public static String noChest(boolean take, List<String> items) {
        return take && !items.isEmpty() ? JelloText.t("ai.cmd.take.noChest", "No chest you have opened has that; look at one")
                : JelloText.t("ai.cmd.put.noChest", "No chest near you; look at one, or name a saved place");
    }

    // ---- follow and explore ----

    private Piece follow(List<String> args) {
        if (args.isEmpty()) {
            return new Error(JelloText.t("ai.cmd.follow.who", "Follow who? A player, or “mob zombie”"));
        }
        if (args.getFirst().equalsIgnoreCase("mob")) {
            if (args.size() != 2) {
                return new Error(JelloText.t("ai.cmd.follow.mobForm", "Say it as: follow mob zombie"));
            }
            String type = args.get(1).toLowerCase(Locale.ROOT);
            String id = type.contains(":") ? type : "minecraft:" + type;
            if (!this.world.isEntity(id)) {
                return new Error(JelloText.t("ai.cmd.follow.noMob", "Not a mob: {0}", type));
            }
            String shown = id.substring(id.indexOf(':') + 1).replace('_', ' ');
            return new Job(new JobSpec.Follow(id, true, 3, JelloText.t("ai.cmd.follow.mobLabel", "the nearest {0}", shown)));
        }
        if (args.size() != 1) {
            return new Error(JelloText.t("ai.cmd.follow.form", "Say it as: follow Name"));
        }
        String asked = args.getFirst();
        String found = null;
        int matches = 0;
        for (String p : this.world.players()) {
            if (p.equalsIgnoreCase(asked)) {
                found = p;
                matches = 1;
                break;
            }
            if (p.toLowerCase(Locale.ROOT).startsWith(asked.toLowerCase(Locale.ROOT))) {
                found = p;
                matches++;
            }
        }
        if (found == null || matches > 1) {
            return new Error(matches > 1 ? JelloText.t("ai.cmd.follow.which", "More than one player starts with {0}", asked)
                    : JelloText.t("ai.cmd.follow.noPlayer", "No player called {0} is near", asked));
        }
        return new Job(new JobSpec.Follow(found, false, 3, found));
    }

    private Piece explore(List<String> args) {
        if (args.isEmpty()) {
            return new Job(new JobSpec.Explore(null, 0, JelloText.t("ai.cmd.explore.outward", "outward")));
        }
        Direction direction = args.size() == 1 ? direction(args.getFirst()) : null;
        if (direction == null) {
            return new Error(JelloText.t("ai.cmd.explore.form", "Say a direction (north, south, east, west), or nothing for outward"));
        }
        return new Job(new JobSpec.Explore(direction, 0, args.getFirst().toLowerCase(Locale.ROOT)));
    }

    static @Nullable Direction direction(String word) {
        return switch (word.toLowerCase(Locale.ROOT)) {
            case "north", "n" -> Direction.NORTH;
            case "south", "s" -> Direction.SOUTH;
            case "east", "e" -> Direction.EAST;
            case "west", "w" -> Direction.WEST;
            default -> null;
        };
    }

    // ---- queue and engine ----

    private Piece queue(List<String> args) {
        String arg = args.isEmpty() ? "list" : args.getFirst().toLowerCase(Locale.ROOT);
        if (args.size() > 1 || !List.of("list", "next", "clear").contains(arg)) {
            return new Error(JelloText.t("ai.cmd.queue.form", "Say queue list, queue next or queue clear"));
        }
        return new Action("queue", arg);
    }

    private Piece engine(List<String> args) {
        if (args.isEmpty()) {
            return new Action("engine", null);
        }
        String arg = args.getFirst().toLowerCase(Locale.ROOT);
        if (args.size() > 1 || !List.of("auto", "jello", "baritone").contains(arg)) {
            return new Error(JelloText.t("ai.cmd.engine.form", "Say engine auto, engine jello or engine baritone"));
        }
        return new Action("engine", arg);
    }

    // =================================================================================================================
    // Suggestions
    // =================================================================================================================

    /** Whole lines that finish what is typed, the current word matched by its start (any case). */
    public List<String> complete(String partial) {
        int cut = lastThen(partial);
        String before = partial.substring(0, cut);
        String segment = partial.substring(cut);
        String head = segment.substring(0, segment.lastIndexOf(' ') + 1);
        String word = segment.substring(segment.lastIndexOf(' ') + 1);
        List<String> done = words(head);
        List<String> out = new ArrayList<>();
        if (!done.isEmpty() && (done.getFirst().equalsIgnoreCase("goto") || done.getFirst().equalsIgnoreCase("go"))) {
            this.completeGoto(before, segment, out);
            return out;
        }
        String lower = word.toLowerCase(Locale.ROOT);
        if (done.isEmpty() && lower.equals("farm")) { // the lines it can go on to, before a space is typed
            out.add(before + head + word);
            this.complete(partial + " ").stream().limit(4).forEach(out::add);
            return out;
        }
        for (String option : this.next(done)) {
            if (option.toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(before + head + option);
            }
        }
        return out;
    }

    /** Place names may have spaces, so they are matched against everything after "goto ". */
    private void completeGoto(String before, String segment, List<String> out) {
        String verb = segment.substring(0, segment.indexOf(' ') + 1);
        String rest = segment.substring(verb.length());
        String typed = rest.toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();
        names.add("here");
        this.world.places().stream().filter(p -> p.dimension().equals(this.world.dimension())).map(Place::name).forEach(names::add);
        this.world.places().stream().filter(p -> !p.dimension().equals(this.world.dimension())).map(Place::name).forEach(names::add);
        for (String name : names) {
            if (name.toLowerCase(Locale.ROOT).startsWith(typed) && !name.equalsIgnoreCase(rest)) {
                out.add(before + verb + name);
            }
        }
        String chosen = rest.trim();
        if (rest.endsWith(" ") && !chosen.isEmpty() && (this.place(chosen) != null || words(chosen).stream().allMatch(AiGrammar::isCoord))) {
            out.add(before + segment + "then");
        }
    }

    /** Where the last "then" part starts. */
    private static int lastThen(String partial) {
        String lower = partial.toLowerCase(Locale.ROOT);
        int at = lower.lastIndexOf(" then ");
        return at < 0 ? 0 : at + " then ".length();
    }

    private List<String> next(List<String> done) {
        if (done.isEmpty()) {
            return VERBS;
        }
        String verb = done.getFirst().toLowerCase(Locale.ROOT);
        int n = done.size();
        List<String> out = new ArrayList<>();
        switch (verb) {
            case "mine" -> {
                if (n == 1) {
                    out.addAll(ORES.keySet());
                } else if (n == 2) {
                    out.addAll(List.of("16", "32", "64"));
                } else if (n == 3) {
                    out.addAll(PATTERNS);
                } else {
                    out.add("then");
                }
            }
            case "tunnel" -> out.add(n >= 3 ? "then" : "");
            case "area" -> {
                if (n == 1) {
                    out.add("sel");
                    out.add(coords(this.world.feet()));
                } else if (n == 4) {
                    BlockPos look = this.world.look();
                    if (look != null) {
                        out.add(coords(look));
                    }
                } else if (n >= 7 || n == 2 && done.get(1).equalsIgnoreCase("sel")) {
                    out.add("then");
                }
            }
            case "fill", "walls", "shell", "replace" -> {
                if (n == 1) {
                    out.addAll(List.of("oak_planks", "stone_bricks", "cobblestone", "glass"));
                } else {
                    if (verb.equals("replace") && !done.contains("with")) {
                        out.add("with");
                    } else {
                        List<String> words = new ArrayList<>(List.of("sel", "swap", "nochest"));
                        if (!verb.equals("fill") && !verb.equals("replace")) {
                            words.add("empty");
                        }
                        words.removeIf(done::contains);
                        out.addAll(words);
                        out.add("then");
                    }
                }
            }
            case "farm" -> {
                if (n == 1) {
                    // whole lines to pick from (board f08), then the words one by one
                    BlockPos feet = this.world.feet();
                    out.addAll(List.of("here 32", "wheat carrots", "box " + (feet.getX() - 8) + " " + (feet.getZ() - 8) + " " + (feet.getX() + 8)
                            + " " + (feet.getZ() + 8), "keep", "sel"));
                }
                FARM_WORDS.stream().filter(w -> !out.contains(w) && done.stream().noneMatch(w::equalsIgnoreCase)).forEach(out::add);
                if (n > 1) {
                    out.add("then");
                }
            }
            case "follow" -> {
                if (n == 1) {
                    out.addAll(this.world.players());
                    out.add("mob");
                } else if (n == 2 && done.get(1).equalsIgnoreCase("mob")) {
                    out.addAll(this.world.mobs());
                } else {
                    out.add("then");
                }
            }
            case "put", "store", "take" -> {
                String link = verb.equals("take") ? "from" : "in";
                if (n == 1) {
                    out.addAll(List.of("everything", "cobblestone", "logs", "iron", "food"));
                } else if (done.getLast().equalsIgnoreCase(link)) {
                    out.add("chest");
                    this.world.places().stream().filter(p -> p.dimension().equals(this.world.dimension())).map(Place::name).forEach(out::add);
                } else {
                    if (!done.contains(link)) {
                        out.add(link);
                    }
                    out.add("then");
                }
            }
            case "buy", "sell" -> {
                if (n == 1) {
                    out.addAll(verb.equals("buy") ? TradeWords.BUY : TradeWords.SELL);
                } else {
                    if (verb.equals("buy") && !done.contains("max") && !done.contains("for")) {
                        out.add("max");
                    }
                    if (verb.equals("buy") && !done.contains("reroll")) {
                        out.add("reroll");
                    }
                    if (verb.equals("buy") && !done.contains("first")) {
                        out.add("sell first");
                    }
                    out.add("then");
                }
            }
            case "sort", "storage", "keep", "restock" -> out.addAll(StorageGrammar.next(verb, done));
            case "explore" -> {
                if (n == 1) {
                    out.addAll(DIRECTIONS);
                }
                out.add("then");
            }
            case "queue" -> {
                if (n == 1) {
                    out.addAll(List.of("list", "next", "clear"));
                }
            }
            case "engine" -> {
                if (n == 1) {
                    out.addAll(List.of("auto", "jello", "baritone"));
                }
            }
            case "report" -> out.addAll(com.mentalfrostbyte.jello.ai.report.ReportCommand.complete(done.subList(1, n)));
            case "pause", "resume", "stop" -> out.add("then");
            default -> {
            }
        }
        out.removeIf(String::isEmpty);
        return out;
    }
}
