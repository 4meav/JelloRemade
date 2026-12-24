package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What a goal still has to do, from what the bag holds now (CR-B5-AI-GOAL, board G1). Worked out again after every step,
 * so a step the bag already covers never runs: an iron pickaxe in the bag skips wood, stone and iron. Pure: counts in,
 * steps out.
 */
public final class GoalPlan {
    /** The steps, in the order they run; each kind appears at most once in a plan. */
    public enum Kind {
        WOOD, WOOD_TOOLS, STONE, STONE_TOOLS, COAL, FOOD, IRON, IRON_TOOLS, TORCHES, FIRST_DIAMONDS, MAIN, SMELT, STASH,
        GO_HOME, LOG_OFF
    }

    /**
     * One step: {@code count} is what it gets (logs, cobblestone, coal, meat, raw iron, items), 0 when it makes things;
     * {@code make} is what it crafts, item id to how many the bag should hold after.
     */
    public record Step(Kind kind, int count, String label, Map<String, Integer> make) {
        Step(Kind kind, int count, String label) {
            this(kind, count, label, Map.of());
        }
    }

    /**
     * What the bag holds.
     *
     * @param counts    item ids to counts, main inventory and hotbar
     * @param pickTier  the best pickaxe with uses left: 0 wood or gold, 1 stone, 2 iron, 3 diamond, -1 none
     * @param food      safe food items carried (raw meat counts, rotten flesh doesn't)
     */
    record Bag(Map<String, Integer> counts, int pickTier, int food) {
        int n(String id) {
            return this.counts.getOrDefault(id, 0);
        }

        /** Every id that ends with one of {@code suffixes} ("_log", "_planks"). */
        int ending(String... suffixes) {
            int total = 0;
            for (Map.Entry<String, Integer> e : this.counts.entrySet()) {
                for (String suffix : suffixes) {
                    if (e.getKey().endsWith(suffix)) {
                        total += e.getValue();
                        break;
                    }
                }
            }
            return total;
        }

        int logs() {
            return this.ending("_log", "_wood", "_stem", "_hyphae");
        }

        int planks() {
            return this.ending("_planks");
        }

        int cobble() {
            return this.n("minecraft:cobblestone") + this.n("minecraft:cobbled_deepslate") + this.n("minecraft:blackstone");
        }

        int coal() {
            return this.n("minecraft:coal") + this.n("minecraft:charcoal");
        }

        int rawMeat() {
            int total = 0;
            for (String id : RAW_MEAT) {
                total += this.n(id);
            }
            return total;
        }
    }

    /**
     * What a goal item takes: the blocks that drop it, the pickaxe they need, where to dig for it, and the raw item it is
     * smelted from (ingots).
     *
     * @param blocks the blocks to mine ("minecraft:diamond_ore" and its deepslate kind)
     * @param mined  the item those drop (raw iron for an iron ingot goal)
     * @param tier   pickaxe tier the blocks need, -1 for none (logs)
     * @param y      the Y level a branch mine digs at
     * @param branch dig a branch mine for it; else the nearest known blocks first
     */
    public record Target(String item, List<String> blocks, String mined, int tier, int y, boolean branch) {
        boolean smelted() {
            return !this.mined.equals(this.item);
        }
    }

    static final List<String> RAW_MEAT = List.of("minecraft:beef", "minecraft:porkchop", "minecraft:mutton",
            "minecraft:chicken", "minecraft:rabbit");
    static final List<String> LOGS = List.of("minecraft:oak_log", "minecraft:birch_log", "minecraft:spruce_log",
            "minecraft:jungle_log", "minecraft:acacia_log", "minecraft:dark_oak_log", "minecraft:mangrove_log",
            "minecraft:cherry_log", "minecraft:pale_oak_log");
    /** Food it takes along for a long goal, and what it hunts for when it has less. */
    static final int FOOD_WANTED = 8;
    static final int FOOD_LOW = 4;
    /** Torches it makes for a branch mine when it has fewer: 4 coal and 4 sticks make 16. */
    static final int TORCHES_WANTED = 16;
    /** A diamond goal this big makes a diamond pickaxe from its first 3 diamonds: faster, and it lasts. */
    static final int DIAMOND_PICK_FROM = 8;

    private GoalPlan() {
    }

    /** What {@code item} takes, or null when a goal can't be for it. */
    public static @Nullable Target target(String item) {
        return switch (item) {
            case "minecraft:diamond" -> ore(item, "diamond", item, 2, -58, true);
            case "minecraft:emerald" -> ore(item, "emerald", item, 2, -16, false);
            case "minecraft:redstone" -> ore(item, "redstone", item, 2, -58, true);
            case "minecraft:lapis_lazuli" -> ore(item, "lapis", item, 1, 0, true);
            case "minecraft:coal" -> ore(item, "coal", item, 0, 48, false);
            case "minecraft:raw_iron" -> ore(item, "iron", item, 1, 16, false);
            case "minecraft:iron_ingot" -> ore(item, "iron", "minecraft:raw_iron", 1, 16, false);
            case "minecraft:raw_gold" -> ore(item, "gold", item, 2, -16, true);
            case "minecraft:gold_ingot" -> ore(item, "gold", "minecraft:raw_gold", 2, -16, true);
            case "minecraft:raw_copper" -> ore(item, "copper", item, 1, 48, false);
            case "minecraft:copper_ingot" -> ore(item, "copper", "minecraft:raw_copper", 1, 48, false);
            case "minecraft:cobblestone" -> new Target(item, List.of("minecraft:stone"), item, 0, Integer.MIN_VALUE, false);
            default -> item.endsWith("_log") ? new Target(item, LOGS, item, -1, Integer.MIN_VALUE, false) : null;
        };
    }

    /** Ground a build uses as it is, by the item it drops: the blocks to dig and the pickaxe they need (-1 for none). */
    private static final Map<String, Target> GROUND = ground();

    private static Map<String, Target> ground() {
        Map<String, Target> out = new java.util.HashMap<>();
        for (String id : List.of("sand", "red_sand", "gravel", "soul_sand", "soul_soil", "crimson_stem", "warped_stem")) {
            out.put("minecraft:" + id, dug(id, -1, id));
        }
        for (String id : List.of("andesite", "diorite", "granite", "tuff", "calcite", "netherrack", "basalt", "blackstone", "end_stone")) {
            out.put("minecraft:" + id, dug(id, 0, id));
        }
        out.put("minecraft:dirt", dug("dirt", -1, "dirt", "grass_block"));
        out.put("minecraft:clay_ball", dug("clay_ball", -1, "clay"));
        out.put("minecraft:cobbled_deepslate", dug("cobbled_deepslate", 0, "deepslate"));
        out.put("minecraft:quartz", dug("quartz", 0, "nether_quartz_ore"));
        return Map.copyOf(out);
    }

    private static Target dug(String item, int tier, String... blocks) {
        return new Target("minecraft:" + item, java.util.Arrays.stream(blocks).map(b -> "minecraft:" + b).toList(), "minecraft:" + item, tier,
                Integer.MIN_VALUE, false);
    }

    /**
     * What digging {@code item} for a build takes, or null when it isn't dug: like {@link #target}, but a log is that
     * kind of log, and with the ground a schematic uses.
     */
    static @Nullable Target source(String item) {
        if (item.endsWith("_log")) {
            String log = item.substring(item.indexOf(':') + 1);
            return log.startsWith("stripped_") ? null : dug(log, -1, log);
        }
        return GROUND.getOrDefault(item, target(item));
    }

    private static Target ore(String item, String ore, String mined, int tier, int y, boolean branch) {
        return new Target(item, List.of("minecraft:" + ore + "_ore", "minecraft:deepslate_" + ore + "_ore"), mined, tier, y, branch);
    }

    /**
     * The steps left.
     *
     * @param left     how many of the goal item it still has to get (not counting the bag, nor the chest)
     * @param chest    the chest's name, or null when the items stay in the bag
     */
    static List<Step> plan(Target t, int left, Bag bag, @Nullable String chest, JobSpec.Away.WhenDone whenDone) {
        int pick = bag.pickTier();
        boolean diamondPick = t.item().equals("minecraft:diamond") && left >= DIAMOND_PICK_FROM && pick < 3;
        int need = diamondPick ? 2 : t.tier();
        boolean makeWood = pick < 0 && need >= 0;
        boolean makeStone = pick < 1 && need >= 1;
        boolean makeIron = pick < 2 && need >= 2;
        int ironIngots = bag.n("minecraft:iron_ingot");
        int ironToSmelt = makeIron ? Math.max(0, 3 - ironIngots) : 0;
        int rawIron = makeIron ? Math.max(0, ironToSmelt - bag.n("minecraft:raw_iron")) : 0;
        boolean longGoal = t.tier() >= 1 && left > 16;
        int meat = longGoal && bag.food() < FOOD_LOW ? Math.max(0, FOOD_WANTED - bag.food()) : 0;
        int toCook = meat + (longGoal ? bag.rawMeat() : 0);
        int smeltGoal = t.smelted() ? left : 0;
        boolean furnace = bag.n("minecraft:furnace") > 0;
        boolean needFurnace = !furnace && (ironToSmelt > 0 || toCook > 0 || smeltGoal > 0);
        boolean torches = t.branch() && bag.n("minecraft:torch") < TORCHES_WANTED;
        boolean diamonds3 = diamondPick && bag.n("minecraft:diamond") < 3;
        int coal = Math.max(0, (torches ? 4 : 0) + ceilDiv(ironToSmelt + toCook + smeltGoal, 8) - bag.coal());
        int cobble = Math.max(0, (makeStone ? 3 : 0) + (needFurnace ? 8 : 0) - bag.cobble());
        boolean table = bag.n("minecraft:crafting_table") == 0 && (makeWood || makeStone || makeIron || diamondPick || needFurnace);
        int sticks = Math.max(0, (makeWood ? 2 : 0) + (makeStone ? 2 : 0) + (makeIron ? 2 : 0) + (diamondPick ? 2 : 0)
                + (torches ? 4 : 0) - bag.n("minecraft:stick"));
        int planks = Math.max(0, (table ? 4 : 0) + (makeWood ? 3 : 0) + 2 * ceilDiv(sticks, 4) - bag.planks());
        int logs = Math.max(0, ceilDiv(planks, 4) - bag.logs());

        List<Step> out = new ArrayList<>();
        if (logs > 0) {
            out.add(new Step(Kind.WOOD, logs, JelloText.t("ai.goal.step.wood", "Get wood")));
        }
        if (makeWood) {
            Map<String, Integer> make = new java.util.LinkedHashMap<>();
            if (table) {
                make.put("minecraft:crafting_table", 1);
            }
            make.put("minecraft:wooden_pickaxe", bag.n("minecraft:wooden_pickaxe") + 1);
            out.add(new Step(Kind.WOOD_TOOLS, 0, table
                    ? JelloText.t("ai.goal.step.woodTools", "Make a crafting table and a wooden pickaxe")
                    : JelloText.t("ai.goal.step.woodPick", "Make a wooden pickaxe"), make));
        }
        if (cobble > 0) {
            out.add(new Step(Kind.STONE, cobble, JelloText.t("ai.goal.step.stone", "Mine cobblestone")));
        }
        if (makeStone || needFurnace) {
            String label = makeStone && needFurnace
                    ? JelloText.t("ai.goal.step.stoneTools", "Make a stone pickaxe and a furnace")
                    : makeStone ? JelloText.t("ai.goal.step.stonePick", "Make a stone pickaxe")
                    : JelloText.t("ai.goal.step.furnace", "Make a furnace");
            Map<String, Integer> make = new java.util.LinkedHashMap<>();
            if (table && !makeWood) {
                make.put("minecraft:crafting_table", 1);
            }
            if (makeStone) {
                make.put("minecraft:stone_pickaxe", bag.n("minecraft:stone_pickaxe") + 1);
            }
            if (needFurnace) {
                make.put("minecraft:furnace", 1);
            }
            out.add(new Step(Kind.STONE_TOOLS, 0, label, make));
        }
        if (coal > 0) {
            out.add(new Step(Kind.COAL, coal, JelloText.t("ai.goal.step.coal", "Mine coal")));
        }
        if (meat > 0 || toCook > 0) {
            out.add(new Step(Kind.FOOD, meat, JelloText.t("ai.goal.step.food", "Get food")));
        }
        if (rawIron > 0) {
            out.add(new Step(Kind.IRON, rawIron, JelloText.t("ai.goal.step.iron", "Mine iron")));
        }
        if (makeIron) {
            Map<String, Integer> make = new java.util.LinkedHashMap<>();
            if (table && !makeWood && !makeStone && !needFurnace) {
                make.put("minecraft:crafting_table", 1);
            }
            make.put("minecraft:iron_pickaxe", bag.n("minecraft:iron_pickaxe") + 1);
            if (torches) {
                make.put("minecraft:torch", bag.n("minecraft:torch") + TORCHES_WANTED);
            }
            out.add(new Step(Kind.IRON_TOOLS, ironToSmelt, JelloText.t("ai.goal.step.ironTools", "Smelt iron and make an iron pickaxe"), make));
        }
        if (torches && !makeIron) {
            // With an iron pickaxe to make, the torches are made in that step.
            out.add(new Step(Kind.TORCHES, TORCHES_WANTED, JelloText.t("ai.goal.step.torches", "Make {0} torches", TORCHES_WANTED),
                    Map.of("minecraft:torch", bag.n("minecraft:torch") + TORCHES_WANTED)));
        }
        if (diamondPick) {
            int get = diamonds3 ? 3 - bag.n("minecraft:diamond") : 0;
            Map<String, Integer> make = new java.util.LinkedHashMap<>();
            if (table && !makeWood && !makeStone && !needFurnace && !makeIron) {
                make.put("minecraft:crafting_table", 1);
            }
            make.put("minecraft:diamond_pickaxe", bag.n("minecraft:diamond_pickaxe") + 1);
            out.add(new Step(Kind.FIRST_DIAMONDS, get, JelloText.t("ai.goal.step.diamondPick", "Mine 3 diamonds, make a diamond pickaxe"), make));
        }
        int main = Math.max(0, left - (t.smelted() ? bag.n(t.mined()) : 0));
        if (main > 0) {
            String name = itemName(t.mined());
            out.add(new Step(Kind.MAIN, main, t.branch()
                    ? JelloText.t("ai.goal.step.branch", "Branch mine for {0} {1} at Y {2}", main, name, yText(t.y()))
                    : JelloText.t("ai.goal.step.mine", "Mine {0} {1}", main, name)));
        }
        if (t.smelted() && left > 0) {
            out.add(new Step(Kind.SMELT, left, JelloText.t("ai.goal.step.smelt", "Smelt {0} {1}", left, itemName(t.item()))));
        }
        if (chest != null) {
            out.add(new Step(Kind.STASH, 0, JelloText.t("ai.goal.step.stash", "Put them in “{0}”", chest)));
        }
        switch (whenDone) {
            case LOG_OFF -> out.add(new Step(Kind.LOG_OFF, 0, JelloText.t("ai.goal.step.logOff", "Log off")));
            case GO_HOME -> out.add(new Step(Kind.GO_HOME, 0, JelloText.t("ai.goal.step.goHome", "Go home")));
            case STAY -> {
            }
        }
        return out;
    }

    /**
     * What a goal would do from the bag the player has now, for the Tell Jello card (board G1): the step labels, and
     * about how long, in minutes (low, high). Empty steps when it can't plan for the item.
     */
    public record Preview(List<PreviewStep> steps, int lowMinutes, int highMinutes, boolean emptyBag) {
    }

    public static Preview preview(JobSpec.Goal goal, net.minecraft.world.entity.player.Inventory inventory, int toolFloor) {
        Target t = target(goal.item());
        if (t == null) {
            return new Preview(List.of(), 0, 0, false);
        }
        Bag bag = bag(inventory, toolFloor);
        int left = Math.max(0, goal.count() - bag.n(goal.item()));
        List<Step> steps = plan(t, left, bag, goal.chest() != null ? goal.chest().name() : null, goal.away().whenDone());
        int[] m = minutes(t, steps);
        List<PreviewStep> out = steps.stream().map(s -> new PreviewStep(s.label(), detail(s, t, goal.chest()), icon(s, t))).toList();
        return new Preview(out, m[0], m[1], bag.counts().isEmpty());
    }

    public record PreviewStep(String label, String detail, String icon) {
    }

    /** The bag as the plan sees it: counts, the best pickaxe with uses left, and safe cooked food. */
    static Bag bag(net.minecraft.world.entity.player.Inventory inventory, int toolFloor) {
        int pick = -1;
        int food = 0;
        for (int i = 0; i < com.mentalfrostbyte.jello.ai.jobs.Bag.SLOTS; i++) {
            net.minecraft.world.item.ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            int tier = com.mentalfrostbyte.jello.ai.exec.ToolPicker.pickaxeTier(stack);
            if (tier > pick && com.mentalfrostbyte.jello.ai.exec.ToolPicker.usable(stack, toolFloor)) {
                pick = tier;
            }
            String id = com.mentalfrostbyte.jello.ai.jobs.Bag.id(stack);
            if (stack.has(net.minecraft.core.component.DataComponents.FOOD) && !id.equals("minecraft:rotten_flesh")
                    && !id.equals("minecraft:spider_eye") && !id.equals("minecraft:poisonous_potato") && !RAW_MEAT.contains(id)) {
                food += stack.getCount();
            }
        }
        return new Bag(com.mentalfrostbyte.jello.ai.jobs.Bag.counts(inventory), pick, food);
    }

    /** What a chest may hold that saves gathering for a step; empty where nothing does (food is any safe food). */
    static List<String> fromChest(Kind kind) {
        return switch (kind) {
            case WOOD -> LOGS;
            case STONE -> List.of("minecraft:cobblestone", "minecraft:cobbled_deepslate", "minecraft:blackstone");
            case COAL -> List.of("minecraft:coal", "minecraft:charcoal");
            case IRON -> List.of("minecraft:raw_iron", "minecraft:iron_ingot");
            default -> List.of();
        };
    }

    /** The item a step's row shows (boards G1 and G2). */
    public static String icon(Step s, Target t) {
        return switch (s.kind()) {
            case WOOD -> "minecraft:oak_log";
            case WOOD_TOOLS -> "minecraft:crafting_table";
            case STONE -> "minecraft:cobblestone";
            case STONE_TOOLS, SMELT -> "minecraft:furnace";
            case COAL -> "minecraft:coal";
            case FOOD -> "minecraft:cooked_beef";
            case IRON -> "minecraft:raw_iron";
            case IRON_TOOLS -> "minecraft:iron_pickaxe";
            case TORCHES -> "minecraft:torch";
            case FIRST_DIAMONDS -> "minecraft:diamond_pickaxe";
            case MAIN -> t.blocks().size() > 1 && t.y() < 0 ? t.blocks().get(1) : t.blocks().getFirst();
            case STASH -> "minecraft:chest";
            case GO_HOME -> "minecraft:red_bed";
            case LOG_OFF -> "minecraft:oak_door";
        };
    }

    /** A step's second line (boards G1 and G2): how many, and what it is for. */
    public static String detail(Step s, Target t, JobSpec.@Nullable Place chest) {
        return switch (s.kind()) {
            case WOOD -> JelloText.t("ai.goal.detail.wood", "{0} logs · the nearest trees", s.count());
            case WOOD_TOOLS -> JelloText.t("ai.goal.detail.woodTools", "Places the table next to it");
            case STONE -> JelloText.t("ai.goal.detail.stone", "{0} · a stone pickaxe and a furnace", s.count());
            case STONE_TOOLS -> JelloText.t("ai.goal.detail.stoneTools", "Picks the table and furnace up again");
            case COAL -> JelloText.t("ai.goal.detail.coal", "{0} · for smelting and torches", s.count());
            case FOOD -> s.count() > 0
                    ? JelloText.t("ai.goal.detail.food", "{0} meat from animals nearby, cooked in a furnace", s.count())
                    : JelloText.t("ai.goal.detail.cook", "Cooks the meat it carries");
            case IRON -> JelloText.t("ai.goal.detail.iron", "{0} raw iron", s.count());
            case IRON_TOOLS -> t.tier() >= 2
                    ? JelloText.t("ai.goal.detail.ironToolsNeeded", "Iron is the first pickaxe that can mine {0}", itemName(t.item()))
                    : JelloText.t("ai.goal.detail.ironTools", "Smelts {0} raw iron", s.count());
            case TORCHES -> JelloText.t("ai.goal.detail.torches", "Lights the tunnels as it goes");
            case FIRST_DIAMONDS -> JelloText.t("ai.goal.detail.diamondPick", "Lasts a long time: 1,561 blocks");
            case MAIN -> t.branch()
                    ? JelloText.t("ai.goal.detail.branch", "Y {0} · eats, and makes a new pickaxe when one wears out", yText(t.y()))
                    : JelloText.t("ai.goal.detail.nearest", "The nearest ones it knows of first");
            case SMELT -> JelloText.t("ai.goal.detail.smelt", "{0} in a furnace", s.count());
            case STASH -> chest == null ? "" : JelloText.t("ai.goal.detail.stash", "Saved place · {0} {1} {2}",
                    chest.pos().getX(), chest.pos().getY(), chest.pos().getZ());
            case GO_HOME -> JelloText.t("ai.goal.detail.goHome", "Your home in the Atlas");
            case LOG_OFF -> JelloText.t("ai.goal.detail.logOff", "After a 10 s countdown");
        };
    }

    /** About how long it takes, in minutes: low and high guesses (board G1 "about 6 to 9 hours"). */
    static int[] minutes(Target t, List<Step> steps) {
        double low = 0;
        double high = 0;
        for (Step s : steps) {
            double[] each = switch (s.kind()) {
                case WOOD -> new double[]{0.4 * s.count(), 0.8 * s.count()};
                case STONE -> new double[]{0.1 * s.count(), 0.2 * s.count()};
                case COAL -> new double[]{0.3 * s.count(), 0.6 * s.count()};
                case FOOD -> new double[]{3, 6};
                case IRON -> new double[]{1 * s.count(), 2 * s.count()};
                case FIRST_DIAMONDS -> new double[]{5, 15};
                case MAIN -> perItem(t, s.count());
                case SMELT -> new double[]{s.count() / 6.0, s.count() / 5.0};
                case STASH -> new double[]{1, 5};
                default -> new double[]{0.5, 1};
            };
            low += each[0];
            high += each[1];
        }
        return new int[]{(int) Math.round(low), (int) Math.round(high)};
    }

    private static double[] perItem(Target t, int n) {
        return switch (t.item()) {
            case "minecraft:diamond" -> new double[]{2.8 * n, 4.2 * n};
            case "minecraft:emerald" -> new double[]{4.0 * n, 8.0 * n};
            case "minecraft:redstone", "minecraft:lapis_lazuli" -> new double[]{0.4 * n, 0.8 * n};
            case "minecraft:raw_gold", "minecraft:gold_ingot" -> new double[]{1.5 * n, 3.0 * n};
            case "minecraft:cobblestone" -> new double[]{0.08 * n, 0.15 * n};
            default -> new double[]{0.5 * n, 1.0 * n};
        };
    }

    public static String itemName(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        return switch (path) {
            case "raw_iron" -> JelloText.t("ai.goal.item.rawIron", "raw iron");
            case "raw_gold" -> JelloText.t("ai.goal.item.rawGold", "raw gold");
            case "raw_copper" -> JelloText.t("ai.goal.item.rawCopper", "raw copper");
            case "iron_ingot" -> JelloText.t("ai.goal.item.ironIngot", "iron ingots");
            case "gold_ingot" -> JelloText.t("ai.goal.item.goldIngot", "gold ingots");
            case "copper_ingot" -> JelloText.t("ai.goal.item.copperIngot", "copper ingots");
            case "lapis_lazuli" -> JelloText.t("ai.goal.item.lapis", "lapis");
            case "diamond" -> JelloText.t("ai.goal.item.diamond", "diamonds");
            case "emerald" -> JelloText.t("ai.goal.item.emerald", "emeralds");
            case "coal" -> JelloText.t("ai.goal.item.coal", "coal");
            case "redstone" -> JelloText.t("ai.goal.item.redstone", "redstone");
            case "cobblestone" -> JelloText.t("ai.goal.item.cobblestone", "cobblestone");
            default -> path.endsWith("_log") ? JelloText.t("ai.goal.item.logs", "logs") : path.replace('_', ' ');
        };
    }

    /** "−58" with a real minus sign, as the boards write it. */
    static String yText(int y) {
        return y < 0 ? "\u2212" + (-y) : Integer.toString(y);
    }

    static int ceilDiv(int a, int b) {
        return a <= 0 ? 0 : (a + b - 1) / b;
    }
}
