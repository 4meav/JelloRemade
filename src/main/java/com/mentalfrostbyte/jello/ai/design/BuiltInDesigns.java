package com.mentalfrostbyte.jello.ai.design;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.ai.jobs.AiItems;
import com.mentalfrostbyte.jello.ai.tell.PlainReader;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Designs without an AI model: a cabin or house, a tower, a wall, a bridge, a pen or a platform, with size words,
 * numbers and materials. It writes the same building language a model does, so everything after it is the same. Words it
 * can't build make no design: it says which ones and what it can make.
 */
public final class BuiltInDesigns {
    public enum Kind {
        CABIN, HOUSE, TOWER, WALL, BRIDGE, PEN, PLATFORM
    }

    /** Words that aren't a design this can make; the message is for the player. */
    public static final class Unreadable extends Exception {
        Unreadable(String message) {
            super(message, null, false, false);
        }
    }

    /**
     * What the words came to; a change edits it. x is across the front, z goes away from it.
     *
     * @param material what the walls (deck, fence) are made of, as a block id's path ("oak_planks")
     * @param roof     the roof's material, or null for the walls' own
     * @param shape    gable, hip or flat; houses only
     */
    public record Spec(Kind kind, int width, int depth, int height, String material, @Nullable String roof, String shape, boolean porch,
                       boolean windows) {
        Spec size(int width, int depth, int height) {
            return new Spec(this.kind, width, depth, height, this.material, this.roof, this.shape, this.porch, this.windows);
        }
    }

    private static final Pattern KIND = Pattern.compile("\\b(?:(log )?cabin|cottage|(hut|shed)|(house|home)|(watch ?tower|tower)|(bridge)"
            + "|((?:animal |cow |sheep |pig |horse |chicken )?(?:pen|corral|paddock))|(platform|deck)|(wall))\\b");
    private static final Pattern DIMS = Pattern.compile("(?<![\\w-])(\\d+) ?x ?(\\d+)(?: ?x ?(\\d+))?(?!\\w)");
    private static final Pattern SIDE = Pattern.compile("(?<![\\w-])(\\d+) (?:blocks? )?(wide|across|long|deep|high|tall|thick)\\b");
    private static final Set<String> WOODS = Set.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak",
            "crimson", "warped", "bamboo");
    /** Everyday words for blocks. */
    private static final Map<String, String> SAID = Map.of("wood", "oak_planks", "wooden", "oak_planks", "plank", "oak_planks", "planks",
            "oak_planks", "cobble", "cobblestone", "brick", "bricks", "stone_brick", "stone_bricks", "quartz", "quartz_block", "log", "oak_planks");
    private static final Set<String> FILLERS = Set.of("a", "an", "the", "me", "please", "with", "and", "of", "out", "made", "from", "in", "for",
            "some", "my", "it", "is", "that", "has", "to", "be", "blocks", "block", "size", "normal", "medium", "sized", "nice", "simple", "using",
            "use", "make", "build", "design", "material", "door", "one", "add", "give", "change", "by", ",", "now", "but", "roof");
    /** Smallest and usual sizes: width, depth, height, by {@link Kind}. */
    private static final int[][] USUAL = {{9, 7, 4}, {11, 9, 5}, {5, 5, 10}, {12, 1, 4}, {5, 14, 1}, {11, 11, 1}, {9, 9, 1}};
    private static final int[][] LEAST = {{5, 5, 3}, {7, 5, 3}, {5, 5, 5}, {2, 1, 1}, {3, 3, 1}, {3, 3, 1}, {1, 1, 1}};

    private BuiltInDesigns() {
    }

    /** "A cabin or house, a tower, …": what it can make, for the player. */
    public static String canMake() {
        return JelloText.t("ai.design.builtIn.canMake",
                "Without an AI model Jello designs a cabin, house, tower, wall, bridge, pen or platform, with a size, a material, a porch and a roof.");
    }

    // ---- Reading -------------------------------------------------------------------------------------------------

    /** Reads "a small oak cabin with a porch". */
    public static Spec read(String words) throws Unreadable {
        String text = plain(words);
        Matcher kind = KIND.matcher(text);
        if (!kind.find()) {
            throw new Unreadable(canMake());
        }
        Kind k = kind.group(3) != null ? Kind.HOUSE : kind.group(4) != null ? Kind.TOWER : kind.group(5) != null ? Kind.BRIDGE
                : kind.group(6) != null ? Kind.PEN : kind.group(7) != null ? Kind.PLATFORM : kind.group(8) != null ? Kind.WALL : Kind.CABIN;
        int[] usual = USUAL[k.ordinal()];
        String material = switch (k) {
            case TOWER, WALL -> "stone_bricks";
            default -> "oak_planks";
        };
        Spec spec = new Spec(k, usual[0], usual[1], usual[2], material, null, "gable", false, true);
        String rest = text.substring(0, kind.start()) + " " + text.substring(kind.end());
        return edit(spec, kind.group(2) != null ? "small " + rest : rest, false);
    }

    /** Reads "make it taller and use spruce" as a change to {@code before}. */
    public static Spec change(Spec before, String words) throws Unreadable {
        String text = plain(words);
        Matcher kind = KIND.matcher(text);
        if (kind.find()) { // "make the cabin taller"
            text = text.substring(0, kind.start()) + " " + text.substring(kind.end());
        }
        Spec after = edit(before, text, true);
        if (after.equals(before)) {
            throw new Unreadable(JelloText.t("ai.design.builtIn.noChange", "That changes nothing. Try “taller”, “bigger”, “use spruce” or “add a porch”."));
        }
        return after;
    }

    private static String plain(String words) {
        String text = words.toLowerCase(Locale.ROOT).replaceAll("[’'`“”\"!?().;:]", " ").replace('×', 'x').replace(",", " , ").replace('_', ' ')
                .replaceAll("\\s+", " ").strip();
        return PlainReader.numbers(text).replaceAll("(\\d) (?:by|x) (?=\\d)", "$1x").replaceAll("(\\d)x (?=\\d)", "$1x");
    }

    private static Spec edit(Spec spec, String said, boolean change) throws Unreadable {
        String text = " " + said + " ";
        int w = spec.width();
        int d = spec.depth();
        int h = spec.height();
        Kind kind = spec.kind();
        boolean porch = spec.porch();
        boolean windows = spec.windows();
        String shape = spec.shape();

        // Size words first, numbers after them: "a big tower 20 high".
        for (String[] size : new String[][]{{"tiny", "0.6"}, {"small|little", "0.75"}, {"smaller", "0.75"}, {"big|large", "1.35"},
                {"bigger|larger", "1.35"}, {"huge|giant|massive", "1.8"}}) {
            Matcher m = Pattern.compile("(?<= )(?:a (?:bit|little) |much |very |really )?(?:" + size[0] + ")(?= )").matcher(text);
            if (m.find()) {
                double by = Double.parseDouble(size[1]);
                w = scale(w, by);
                d = kind == Kind.WALL ? d : scale(d, by);
                h = h == 1 ? 1 : scale(h, by);
                text = m.replaceAll(" ");
            }
        }
        for (String[] more : new String[][]{{"taller|higher", "h+"}, {"shorter|lower", "h-"}, {"wider", "w+"}, {"narrower", "w-"},
                {"longer|deeper", "l+"}, {"thicker", "d+"}}) {
            Matcher m = Pattern.compile("(?<= )(?:a (?:bit|little) |much )?(?:(\\d+) (?:blocks? )?)?(?:" + more[0] + ")(?= )").matcher(text);
            if (change && m.find()) {
                char side = more[1].charAt(0);
                boolean length = side == 'l' && kind != Kind.WALL; // a wall's length runs across
                int from = side == 'h' ? h : length || side == 'd' ? d : w;
                int by = m.group(1) != null ? Integer.parseInt(m.group(1)) : side == 'd' ? 1 : Math.max(kind == Kind.TOWER && side == 'h' ? 4 : 2, from / 4);
                int to = more[1].endsWith("+") ? from + by : from - by;
                if (side == 'h') {
                    h = to;
                } else if (length || side == 'd') {
                    d = to;
                } else {
                    w = to;
                }
                text = m.replaceAll(" ");
            }
        }
        Matcher dims = DIMS.matcher(text);
        if (dims.find()) {
            int a = Integer.parseInt(dims.group(1));
            int b = Integer.parseInt(dims.group(2));
            w = a;
            if (kind == Kind.WALL && dims.group(3) == null) { // "a wall 10 by 4": along, then up
                h = b;
            } else {
                d = b;
            }
            h = dims.group(3) != null ? Integer.parseInt(dims.group(3)) : h;
            text = dims.replaceFirst(" ");
        }
        Matcher side = SIDE.matcher(text);
        while (side.find()) {
            int n = Integer.parseInt(side.group(1));
            switch (side.group(2)) {
                case "high", "tall" -> h = n;
                case "thick" -> d = n;
                case "long", "deep" -> {
                    if (kind == Kind.WALL) {
                        w = n;
                    } else {
                        d = n;
                    }
                }
                default -> w = n;
            }
        }
        text = side.replaceAll(" ");

        // Parts of a house.
        Matcher noPorch = Pattern.compile(" (?:without|no|remove|drop) (?:a |the )?(?:porch|veranda) ").matcher(text);
        if (noPorch.find()) {
            porch = false;
            text = noPorch.replaceAll(" ");
        }
        Matcher noWindows = Pattern.compile(" (?:without|no|remove|drop) (?:any |the )?windows? ").matcher(text);
        if (noWindows.find()) {
            windows = false;
            text = noWindows.replaceAll(" ");
        }
        boolean home = kind == Kind.CABIN || kind == Kind.HOUSE;
        if (text.matches(".* (?:porch|veranda) .*")) {
            porch = true;
            text = text.replaceAll(" (?:small |big )?(?:front )?(?:porch|veranda)(?= )", " ");
        }
        if (home && text.matches(".* windows? .*")) {
            windows = true;
            text = text.replaceAll(" (?:glass )?windows?(?= )", " ");
        }
        if (porch && !home) {
            throw cant("porch");
        }
        for (String[] roof : new String[][]{{"flat", "flat"}, {"pointed|pyramid|hipped|hip", "hip"}, {"gabled?|sloped|sloping", "gable"}}) {
            Matcher m = Pattern.compile(" (?:" + roof[0] + ")(?= (?:[a-z ]+ )?roof )").matcher(text);
            if (home && m.find()) {
                shape = roof[1];
                text = m.replaceAll(" ");
            }
        }

        String material = spec.material();
        String roofMaterial = spec.roof();
        Matcher over = Pattern.compile("(?:(?<= )|^)((?:[a-z]+ ){1,3})roof(?= )").matcher(text);
        if (home && over.find()) {
            String[] words = over.group(1).strip().split(" ");
            for (int from = 0; from < words.length; from++) { // the longest words before "roof" that name a block
                String found = material(String.join("_", Arrays.copyOfRange(words, from, words.length)));
                if (found != null) {
                    if (stairs(found) == null) {
                        throw new Unreadable(JelloText.t("ai.design.builtIn.noStairs", "There are no {0} stairs for a roof.", found.replace('_', ' ')));
                    }
                    roofMaterial = found;
                    text = text.substring(0, over.start()) + String.join(" ", Arrays.copyOfRange(words, 0, from)) + " " + text.substring(over.end());
                    break;
                }
            }
        }

        // What is left: one material, and words that change nothing.
        List<String> left = new ArrayList<>(Arrays.asList(text.strip().split(" ")));
        boolean named = false;
        for (int i = 0; i < left.size(); i++) {
            for (int n = Math.min(3, left.size() - i); n > 0; n--) {
                List<String> some = left.subList(i, i + n);
                String found = n == 1 && FILLERS.contains(some.getFirst()) ? null : material(String.join("_", some));
                if (found == null) {
                    continue;
                }
                if (named && !found.equals(material)) {
                    throw new Unreadable(JelloText.t("ai.design.builtIn.oneMaterial",
                            "Without an AI model Jello builds the walls in one material. A roof can have its own, like “with a spruce roof”."));
                }
                material = found;
                named = true;
                some.clear();
                i--;
                break;
            }
        }
        for (String word : left) {
            if (!word.isEmpty() && !FILLERS.contains(word)) {
                throw cant(word);
            }
        }
        if (kind == Kind.PEN && (named || !change) && fence(material) == null) {
            throw new Unreadable(JelloText.t("ai.design.builtIn.noFence", "There is no {0} fence for a pen.", material.replace('_', ' ')));
        }

        int[] least = LEAST[kind.ordinal()];
        if (w < least[0] || d < least[1] || h < least[2]) {
            throw new Unreadable(JelloText.t("ai.design.builtIn.tooSmall", "That is too small: at least {0} wide, {1} long and {2} high.", least[0], least[1], least[2]));
        }
        Spec out = new Spec(kind, w, d, h, material, roofMaterial, shape, porch, windows);
        Design drawn = Math.max(w, Math.max(d, h)) > Design.MAX_SIDE ? null : draw(out).design();
        if (drawn == null || DesignExpander.expand(drawn, false).schematic() == null) {
            throw new Unreadable(JelloText.t("ai.design.builtIn.tooBig", "That is too big: a design is at most {0} blocks on a side, with its roof and steps.",
                    Design.MAX_SIDE));
        }
        return out;
    }

    private static Unreadable cant(String word) {
        return new Unreadable(JelloText.t("ai.design.builtIn.cant", "Jello can't do “{0}” on its own.", word) + " " + canMake());
    }

    private static int scale(int size, double by) {
        return Math.max(1, (int) Math.round(size * by));
    }

    // ---- Materials -----------------------------------------------------------------------------------------------

    /** A whole block's id path for "dark_oak", "stone_brick", "cobble"; null when the words name none. */
    private static @Nullable String material(String words) {
        String wood = words.replaceFirst("_(?:wood|wooden|planks?|logs?)$", "");
        if (WOODS.contains(wood)) {
            return wood + "_planks";
        }
        List<String> tries = new ArrayList<>();
        if (SAID.containsKey(words)) {
            tries.add(SAID.get(words));
        }
        tries.addAll(AiItems.forms(words));
        tries.addAll(List.of(words + "s", words + "_block"));
        for (String path : tries) {
            BlockState state = DesignBlocks.read(path).state();
            if (state != null && !state.isAir() && state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) {
                return path;
            }
        }
        return null;
    }

    /** The first of {@code paths} that is a block. */
    private static @Nullable String first(String... paths) {
        for (String path : paths) {
            if (DesignBlocks.read(path).state() != null) {
                return path;
            }
        }
        return null;
    }

    /** "oak_planks" → "oak", "stone_bricks" → "stone_brick", "quartz_block" → "quartz". */
    private static String stem(String material) {
        return material.replaceFirst("_(?:planks|block)$", "").replaceFirst("(?<=brick|tile)s$", "");
    }

    private static @Nullable String stairs(String material) {
        return first(stem(material) + "_stairs");
    }

    private static @Nullable String fence(String material) {
        return first(stem(material) + "_fence", stem(material) + "_wall");
    }

    private static String wood(String material) {
        String wood = stem(material);
        return material.endsWith("_planks") && WOODS.contains(wood) ? wood : "oak";
    }

    /** Corner posts: the wood's own log, or the same stone. */
    private static String post(String material) {
        if (!material.endsWith("_planks")) {
            return material;
        }
        String found = first(stem(material) + "_log", stem(material) + "_stem", stem(material) + "_block");
        return found == null ? material : found;
    }

    // ---- Drawing -------------------------------------------------------------------------------------------------

    /** The design for a {@code spec} that {@link #read} or {@link #change} made. */
    public static Design design(Spec spec) {
        return java.util.Objects.requireNonNull(draw(spec).design());
    }

    /** Writes the building language, read by the same parser as a model's answer. */
    private static DesignParser.Result draw(Spec spec) {
        JsonObject json = new JsonObject();
        json.addProperty("name", name(spec));
        Ops ops = new Ops();
        switch (spec.kind()) {
            case CABIN, HOUSE -> house(spec, ops);
            case TOWER -> tower(spec, ops);
            case WALL -> ops.box("box", 0, 0, 0, spec.width() - 1, spec.height() - 1, spec.depth() - 1, spec.material());
            case BRIDGE -> bridge(spec, ops);
            case PEN -> pen(spec, ops);
            case PLATFORM -> ops.box("box", 0, 0, 0, spec.width() - 1, spec.height() - 1, spec.depth() - 1, spec.material());
        }
        json.add("ops", ops.list);
        return DesignParser.parse(json);
    }

    private static String name(Spec spec) {
        String of = stem(spec.material()).replace('_', ' ');
        String kind = spec.kind().name().toLowerCase(Locale.ROOT);
        return of.substring(0, 1).toUpperCase(Locale.ROOT) + of.substring(1) + " " + kind;
    }

    private static void house(Spec s, Ops ops) {
        int x1 = s.width() - 1;
        int z1 = s.depth() - 1;
        int h = s.height();
        String wood = wood(s.material());
        String roof = s.roof() != null ? s.roof() : stairs(s.material()) != null ? s.material() : wood + "_planks";
        String slab = first(stem(roof) + "_slab");
        ops.box("floor", 0, 0, 0, x1, 0, z1, s.material());
        ops.box("walls", 0, 1, 0, x1, h, z1, s.material());
        for (int x : new int[]{0, x1}) {
            for (int z : new int[]{0, z1}) {
                ops.box("box", x, 0, z, x, h, z, post(s.material()));
            }
        }
        if (s.shape().equals("flat")) {
            ops.box("box", 0, h + 1, 0, x1, h + 1, z1, roof);
        } else {
            JsonObject r = ops.box("roof", 0, h + 1, 0, x1, h + 1, z1, java.util.Objects.requireNonNull(stairs(roof)));
            r.addProperty("style", s.shape());
            r.addProperty("overhang", 1);
            if (s.shape().equals("gable")) {
                r.addProperty("gable", s.material());
            }
        }

        int door = x1 / 2;
        if (s.windows()) {
            int top = h >= 5 ? 3 : 2;
            int half = door >= 6 ? 1 : 0; // two panes wide where there is room
            int left = (door + 1) / 2 - half;
            for (int z : new int[]{0, z1}) {
                ops.box("window", left, 2, z, left + half, top, z, "glass_pane");
                ops.box("window", x1 - left - half, 2, z, x1 - left, top, z, "glass_pane");
            }
            for (int x : new int[]{0, x1}) {
                ops.box("window", x, 2, z1 / 2, x, top, z1 / 2 + (z1 >= 6 ? 1 : 0), "glass_pane");
            }
        }
        ops.door(door, 1, z1, wood + "_door");
        ops.block(door, Math.min(3, h), 1, "wall_torch[facing=south]");

        int front = z1 + 1;
        if (s.porch()) {
            ops.box("floor", 0, 0, z1 + 1, x1, 0, z1 + 3, s.material());
            String post = wood + "_fence";
            for (int x : new int[]{0, x1}) {
                ops.box("box", x, 1, z1 + 3, x, h - 1, z1 + 3, post);
                ops.box("box", x, 1, z1 + 1, x, 1, z1 + 2, post);
            }
            ops.box("box", 0, 1, z1 + 3, door - 2, 1, z1 + 3, post);
            ops.box("box", door + 2, 1, z1 + 3, x1, 1, z1 + 3, post);
            int over = s.shape().equals("flat") ? 1 : 2; // the main roof's edge covers the first row
            ops.box("box", s.shape().equals("flat") ? 0 : -1, h, z1 + over, s.shape().equals("flat") ? x1 : x1 + 1, h, z1 + 3,
                    java.util.Objects.requireNonNull(slab));
            front = z1 + 4;
        }
        ops.step(door, front, "north", wood + "_stairs", 1);
    }

    private static void tower(Spec s, Ops ops) {
        int x1 = s.width() - 1;
        int z1 = s.depth() - 1;
        int h = s.height();
        int mid = x1 / 2;
        String wood = wood(s.material());
        ops.box("floor", 0, 0, 0, x1, 0, z1, s.material());
        ops.box("walls", 0, 1, 0, x1, h, z1, s.material());
        for (int x : new int[]{0, x1}) {
            for (int z : new int[]{0, z1}) {
                ops.box("box", x, 0, z, x, h, z, post(s.material()));
            }
        }
        ops.box("floor", 0, h + 1, 0, x1, h + 1, z1, s.material());
        // Every other block of the edge stands up, corners included when the side is odd.
        for (int x = 0; x <= x1; x += 2) {
            ops.block(x, h + 2, 0, s.material());
            ops.block(x, h + 2, z1, s.material());
        }
        for (int z = 2; z < z1; z += 2) {
            ops.block(0, h + 2, z, s.material());
            ops.block(x1, h + 2, z, s.material());
        }
        if (s.windows()) {
            for (int y = 5; y < h; y += 4) {
                ops.box("window", 0, y, z1 / 2, 0, y, z1 / 2, "glass_pane");
                ops.box("window", x1, y, z1 / 2, x1, y, z1 / 2, "glass_pane");
                ops.box("window", mid, y, z1, mid, y, z1, "glass_pane");
            }
        }
        ops.door(mid, 1, z1, wood + "_door");
        ops.box("box", mid, 1, 1, mid, h + 1, 1, "ladder[facing=south]");
        ops.block(1, 3, 1, "wall_torch[facing=south]");
        ops.step(mid, z1 + 1, "north", wood + "_stairs", 1);
    }

    private static void bridge(Spec s, Ops ops) {
        int x1 = s.width() - 1;
        int z1 = s.depth() - 1;
        ops.box("floor", 0, 0, 0, x1, 0, z1, s.material());
        String rail = fence(s.material()) != null ? fence(s.material()) : "oak_fence";
        for (int x : new int[]{0, x1}) {
            ops.box("box", x, 1, 0, x, 1, z1, rail);
        }
        String step = stairs(s.material()) != null ? stairs(s.material()) : "oak_stairs";
        ops.step(1, z1 + 1, "north", step, s.width() - 2);
        ops.step(x1 - 1, -1, "south", step, s.width() - 2);
    }

    private static void pen(Spec s, Ops ops) {
        int x1 = s.width() - 1;
        int z1 = s.depth() - 1;
        ops.box("walls", 0, 0, 0, x1, s.height() - 1, z1, java.util.Objects.requireNonNull(fence(s.material())));
        ops.box("box", x1 / 2, 0, z1, x1 / 2, s.height() - 1, z1, "air");
        ops.block(x1 / 2, 0, z1, wood(s.material()) + "_fence_gate[facing=south]");
    }

    /** Writes operations as JSON. */
    private static final class Ops {
        final JsonArray list = new JsonArray();

        private JsonObject op(String op) {
            JsonObject o = new JsonObject();
            o.addProperty("op", op);
            this.list.add(o);
            return o;
        }

        private static JsonArray at(int x, int y, int z) {
            JsonArray a = new JsonArray();
            a.add(x);
            a.add(y);
            a.add(z);
            return a;
        }

        JsonObject box(String op, int x0, int y0, int z0, int x1, int y1, int z1, String block) {
            JsonObject o = this.op(op);
            o.add("from", at(x0, y0, z0));
            o.add("to", at(x1, y1, z1));
            o.addProperty("block", block);
            return o;
        }

        void block(int x, int y, int z, String block) {
            JsonObject o = this.op("block");
            o.add("at", at(x, y, z));
            o.addProperty("block", block);
        }

        void door(int x, int y, int z, String block) {
            JsonObject o = this.op("door");
            o.add("at", at(x, y, z));
            o.addProperty("outside", "south");
            o.addProperty("block", block);
        }

        void step(int x, int z, String climb, String block, int width) {
            JsonObject o = this.op("stairs");
            o.add("at", at(x, 0, z));
            o.addProperty("climb", climb);
            o.addProperty("steps", 1);
            o.addProperty("width", width);
            o.addProperty("block", block);
        }
    }
}
