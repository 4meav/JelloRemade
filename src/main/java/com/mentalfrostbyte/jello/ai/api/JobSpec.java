package com.mentalfrostbyte.jello.ai.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One job for Jello AI: what the Go to, Mine setup, Area, Follow and Explore screens, the Atlas, keys and {@code .ai}
 * commands build, and what the queue and history keep. Immutable; ids are registry id strings.
 */
public sealed interface JobSpec {

    /** Short name of the target for lists and the HUD ("Village", "32 diamonds", "13 × 12 × 13"), never null. */
    String label();

    /**
     * Which server rule covers this job: Mine and Area are {@link Permission.Activity#MINE}, Farm is
     * {@link Permission.Activity#FARM}, the rest WALK.
     */
    default Permission.Activity activity() {
        return this instanceof Mine || this instanceof Area || this instanceof Build || this instanceof Goal
                || this instanceof Design d && d.action() == Design.Action.BUILD ? Permission.Activity.MINE
                : this instanceof Farm ? Permission.Activity.FARM : Permission.Activity.WALK;
    }

    /** How close a goto has to get (board 07 "How close"). */
    enum Precision {
        /** Feet on the block. */
        EXACT,
        /** Within {@code radius} blocks. */
        NEAR,
        /** The X/Z column, any height. */
        COLUMN
    }

    /**
     * Walk to a spot. {@code yKnown} false when only X and Z were given (Atlas, "x z"): the engine picks the height.
     *
     * @param avoidWater "Keep out of water": swims only when there is no other way. It takes a boat; when that fails it
     *                   goes round, and stops when there is no way round
     * @param walkOnly   never break or place blocks on this trip
     */
    record GoTo(BlockPos pos, ResourceKey<Level> dimension, boolean yKnown, String label, Precision precision,
                int radius, boolean walkOnly, boolean avoidWater) implements JobSpec {
        /** Within 2 blocks, breaking allowed, water allowed. */
        public static GoTo near(BlockPos pos, ResourceKey<Level> dimension, String label) {
            return new GoTo(pos, dimension, true, label, Precision.NEAR, 2, false, false);
        }
    }

    /** Walk to the nearest known block of a type ("Block: nearest of a type"). Legit: seen blocks only. */
    record GoToBlock(String blockId, String label, boolean walkOnly) implements JobSpec {
    }

    /**
     * Follow a player by name, or the nearest mob of an entity type ({@code mob}: {@code target} is an entity type id
     * such as "minecraft:zombie"). Keeps {@code distance} blocks.
     */
    record Follow(String target, boolean mob, int distance, String label) implements JobSpec {
    }

    /**
     * Walk into chunks not seen yet. {@code direction} null = outward from where it starts; {@code limit} blocks walked,
     * 0 = until stopped.
     */
    record Explore(@Nullable Direction direction, int limit, String label) implements JobSpec {
    }

    /**
     * Mine blocks with a pattern (board 08 / 09).
     *
     * @param blocks        block ids to collect (ore and deepslate variants both listed by the screen)
     * @param quantity      items to bring back, 0 = until stopped
     * @param pattern       how
     * @param y             Y level for BRANCH, STRIP and TUNNEL; Integer.MIN_VALUE = where the player stands
     * @param branchEvery   blocks between side branches (BRANCH)
     * @param branchLength  each side branch's length (BRANCH)
     * @param width         tunnel width (TUNNEL), 1 otherwise
     * @param height        tunnel height (TUNNEL), 2 otherwise
     * @param facing        direction of the main tunnel; null = the way the player faces at start
     * @param keepOtherOres mine other ores the tunnel opens
     * @param rules         inventory, tool, torch, food and "when done" rules
     * @param length        TUNNEL: blocks to dig before it is done; 0 = until stopped (other patterns: 0)
     */
    record Mine(List<String> blocks, int quantity, Pattern pattern, int y, int branchEvery, int branchLength,
                int width, int height, @Nullable Direction facing, boolean keepOtherOres, MineRules rules,
                String label, int length) implements JobSpec {
        public Mine {
            blocks = List.copyOf(blocks);
            length = Math.max(0, length);
        }

        /** No set length: a tunnel digs until stopped. */
        public Mine(List<String> blocks, int quantity, Pattern pattern, int y, int branchEvery, int branchLength,
                    int width, int height, @Nullable Direction facing, boolean keepOtherOres, MineRules rules,
                    String label) {
            this(blocks, quantity, pattern, y, branchEvery, branchLength, width, height, facing, keepOtherOres, rules, label, 0);
        }
    }

    enum Pattern {
        /** Target blocks in loaded chunks, nearest first by path cost (Jello mode; Jello Legit: seen only). */
        NEAREST_KNOWN,
        /** Only blocks the player has seen (Jello Legit's own pattern). */
        SEEN,
        /** Staircase to Y, a main tunnel, side branches every N blocks. */
        BRANCH,
        /** One 1 × 2 tunnel straight ahead. */
        STRIP,
        /** Width × height tunnel, floor filled, torches on the wall. */
        TUNNEL
    }

    /**
     * Clear or quarry a box (board 10, Atlas board 17). Corners are inclusive.
     *
     * @param staircase leave a staircase on the side nearest the player
     * @param seal      seal lava and water with throwaway blocks
     */
    record Area(BlockPos corner1, BlockPos corner2, AreaOrder order, Keep keep, boolean staircase, boolean seal,
                MineRules rules, String label) implements JobSpec {
        public int sizeX() {
            return Math.abs(this.corner1.getX() - this.corner2.getX()) + 1;
        }

        public int sizeY() {
            return Math.abs(this.corner1.getY() - this.corner2.getY()) + 1;
        }

        public int sizeZ() {
            return Math.abs(this.corner1.getZ() - this.corner2.getZ()) + 1;
        }

        public long volume() {
            return (long) this.sizeX() * this.sizeY() * this.sizeZ();
        }
    }

    enum AreaOrder {
        /** Top layer first, so the player never stands over a hole. */
        LAYERS,
        /** Column by column. */
        COLUMNS
    }

    /** What an area job keeps in the inventory. */
    enum Keep {
        ORES, EVERYTHING, NOTHING
    }

    /**
     * Walk to a place and put items in its chest, or take some out.
     *
     * @param take  out of the chest instead of into it
     * @param items item ids; empty: everything (putting away keeps tools, food, torches and throwaway blocks)
     * @param count how many of them in all; 0 for every one
     */
    record Stash(Place place, String label, boolean take, List<String> items, int count) implements JobSpec {
        public Stash {
            items = List.copyOf(items);
        }

        /** Puts away everything but what a job needs. */
        public Stash(Place place, String label) {
            this(place, label, false, List.of(), 0);
        }
    }

    /**
     * Sort the storage room of this dimension (CR-B5-AI-STORAGE): what is in its containers goes where it belongs. See
     * {@link com.mentalfrostbyte.jello.ai.storage.Storage}. Not in Jello Legit.
     *
     * @param label the room's name
     * @param look  only opens the containers nobody has opened, to see what is in them; nothing moves
     */
    record Sort(String label, boolean look) implements JobSpec {
        public Sort(String label) {
            this(label, false);
        }
    }

    /**
     * Fetch what is missing of the things the player keeps on them, from chests that were opened before. Not in Jello
     * Legit.
     *
     * @param keep    goes on the player's list first, 0 taking an item off it; empty: the list as it is
     * @param putAway puts the rest of the bag in the storage room before that
     */
    record Restock(List<Keep> keep, boolean putAway) implements JobSpec {
        /** {@code count} of an item id on the player. */
        public record Keep(String item, int count) {
        }

        public Restock {
            keep = List.copyOf(keep);
        }

        @Override
        public String label() {
            return com.mentalfrostbyte.jello.i18n.JelloText.t("ai.name.restock", "Restock");
        }
    }

    /**
     * Fly there with the elytra (Go to's "Fly there"; lane b5-elytra's autopilot flies, see {@link ElytraFlight}).
     * {@link ElytraFlight.TakeOff#HIGH_SPOT_FIRST} walks to {@link ElytraFlight#takeOffSpot} first when there is one.
     * The flight lands near {@code pos}: {@code yKnown} and the y are only a hint. WALK rules; no guide line.
     */
    record Fly(BlockPos pos, ResourceKey<Level> dimension, boolean yKnown, String label, ElytraFlight.TakeOff takeOff)
            implements JobSpec {
    }

    /**
     * Farm a box (CR-B5-AI-FARM): harvest the crops in it that are fully grown, replant the same crop from the
     * inventory, pick up the drops. Never tramples farmland and never breaks a crop that isn't grown. Corners are
     * inclusive; {@link #around} makes the box for "around me". The job runs in the player's dimension.
     *
     * @param crops    what to farm; empty means every {@link Crop}
     * @param store    when the inventory is full, put the harvest in a chest; without it the job stops there
     * @param chest    the chest for the harvest; null means the nearest chest in the box
     * @param boneMeal use bone meal on crops that aren't grown yet (off by default)
     * @param keep     keep farming: wait for regrowth and go round again; false is once round
     */
    record Farm(BlockPos corner1, BlockPos corner2, List<Crop> crops, boolean store, @Nullable BlockPos chest,
                boolean boneMeal, boolean keep, String label) implements JobSpec {
        /** Blocks above and below the player that "around me" takes in, at most. */
        public static final int AROUND_HEIGHT = 4;

        /** The box {@code radius} blocks across from {@code centre} (and up to {@link #AROUND_HEIGHT} up and down). */
        public static Farm around(BlockPos centre, int radius, List<Crop> crops, boolean store, @Nullable BlockPos chest,
                                  boolean boneMeal, boolean keep, String label) {
            int r = Math.max(1, radius);
            int h = Math.min(r, AROUND_HEIGHT);
            return new Farm(centre.offset(-r, -h, -r), centre.offset(r, h, r), crops, store, chest, boneMeal, keep, label);
        }

        /** True when {@code crop} is farmed ({@link #crops} empty: every one). */
        public boolean farms(Crop crop) {
            return this.crops.isEmpty() || this.crops.contains(crop);
        }

        public int sizeX() {
            return Math.abs(this.corner1.getX() - this.corner2.getX()) + 1;
        }

        public int sizeY() {
            return Math.abs(this.corner1.getY() - this.corner2.getY()) + 1;
        }

        public int sizeZ() {
            return Math.abs(this.corner1.getZ() - this.corner2.getZ()) + 1;
        }

        public long volume() {
            return (long) this.sizeX() * this.sizeY() * this.sizeZ();
        }
    }

    /** What a {@link Farm} job harvests. */
    enum Crop {
        WHEAT, CARROTS, POTATOES, BEETROOT, NETHER_WART, SUGAR_CANE, MELON, PUMPKIN, COCOA, SWEET_BERRIES
    }

    /**
     * A whole task from an empty bag (CR-B5-AI-GOAL): get {@code count} of {@code item}. Jello AI looks at the bag and
     * works out the steps itself (wood, a crafting table and pickaxes, cobblestone, coal, food, iron, then the item),
     * runs them one after the other without asking, puts the items in {@code chest} and then does what
     * {@link Away#whenDone} says. Jello only: Jello Legit never runs one.
     *
     * @param item  item id wanted ("minecraft:diamond"); {@link #GOAL_ITEMS} lists the ones it can plan for
     * @param count how many, 1 to 2304
     * @param chest the place whose chest gets them at the end, or null to keep them in the bag
     * @param away  what it does while nobody watches
     * @param task  the goal in the player's words, for the agent that plans and drives it (CR-B5-AI-AGENT); null for a
     *              goal only the built-in planner runs
     */
    record Goal(String item, int count, @Nullable Place chest, Away away, String label, @Nullable String task) implements JobSpec {
        public Goal {
            count = Math.max(item.isEmpty() ? 0 : 1, count);
        }

        public Goal(String item, int count, @Nullable Place chest, Away away, String label) {
            this(item, count, chest, away, label, null);
        }

        /** The same goal with other away choices. */
        public Goal withAway(Away next) {
            return new Goal(this.item, this.count, this.chest, next, this.label, this.task);
        }
    }

    /** Item ids a {@link Goal} can be for. */
    List<String> GOAL_ITEMS = List.of("minecraft:diamond", "minecraft:emerald", "minecraft:redstone",
            "minecraft:lapis_lazuli", "minecraft:coal", "minecraft:raw_iron", "minecraft:iron_ingot", "minecraft:raw_gold",
            "minecraft:gold_ingot", "minecraft:raw_copper", "minecraft:copper_ingot", "minecraft:cobblestone",
            "minecraft:oak_log");

    /**
     * What a {@link Goal} does while the player is away (board G1, "While you're away"). Nothing waits for an answer.
     *
     * @param whenDone        after the last step
     * @param recover         it died: it respawns, goes back for its things, then carries on (false: the goal ends)
     * @param leaveForPlayers a player hurts it or comes within {@link #PLAYER_RANGE} blocks: it logs off
     * @param stuckLogOff     stuck for {@link #STUCK_MINUTES} minutes and another way didn't work: it logs off (false:
     *                        the goal just ends where it is)
     * @param stopBy          wall-clock time it stops wherever it is (logs off), or null for none
     */
    record Away(WhenDone whenDone, boolean recover, boolean leaveForPlayers, boolean stuckLogOff,
                java.time.@Nullable LocalTime stopBy) {
        public static final int PLAYER_RANGE = 32;
        public static final int STUCK_MINUTES = 5;
        public static final Away DEFAULTS = new Away(WhenDone.LOG_OFF, true, true, true, null);

        public enum WhenDone {
            LOG_OFF, GO_HOME, STAY
        }

        public Away withWhenDone(WhenDone done) {
            return new Away(done, this.recover, this.leaveForPlayers, this.stuckLogOff, this.stopBy);
        }

        public Away withStopBy(java.time.@Nullable LocalTime time) {
            return new Away(this.whenDone, this.recover, this.leaveForPlayers, this.stuckLogOff, time);
        }
    }

    /**
     * Build the loaded schematic where it is placed ({@code SchematicManager}'s active one when the job starts).
     *
     * @param clearAir also take away what stands where the schematic has air
     * @param gather   get what it needs first, from chests, by mining, crafting and smelting; false: build from the bag
     *                 and the chests, and ask for the rest. Not in Jello Legit
     * @param change   don't build: change the placement like this, swaps or a repeat (Tell Jello's "use spruce instead of
     *                 oak"). {@code JelloAi.start} does it at once and leaves the running job alone
     * @param only     with {@code gather}: only get it, as much as the bag holds, and build nothing
     */
    record Build(boolean clearAir, String label, boolean gather,
                 com.mentalfrostbyte.jello.schematic.@Nullable SchematicChange change, boolean only) implements JobSpec {
        public Build(boolean clearAir, String label) {
            this(clearAir, label, false, null);
        }

        public Build(boolean clearAir, String label, boolean gather, com.mentalfrostbyte.jello.schematic.@Nullable SchematicChange change) {
            this(clearAir, label, gather, change, false);
        }

        /** Get what the schematic needs into the bag, and leave building it for later. */
        public static Build materials(String label) {
            return new Build(false, label, true, null, true);
        }
    }

    /**
     * Design a building from words, change the design that is up, or build it ({@code ai.design.Designer}). Never a
     * running job: starting it shows a preview, or starts a {@link Build}.
     *
     * @param label the player's words; for {@link Action#BUILD} the design's name
     */
    record Design(Action action, String label) implements JobSpec {
        public enum Action {
            NEW, CHANGE, BUILD
        }
    }

    /**
     * Fill a box, or put walls or a shell round it, or swap blocks in it for others (CR-B5-AI-FILL). Corners are
     * inclusive. Containers and what can't be broken are left as they are.
     *
     * @param block       block id to place
     * @param replace     {@link Shape#REPLACE}: the block ids to take out
     * @param swap        blocks already where new ones go are taken out first; else only the gaps are filled
     * @param clearInside {@link Shape#WALLS} and {@link Shape#SHELL}: also take away what stands inside
     * @param chests      blocks the bag runs out of come from chests Jello knows
     */
    record Fill(BlockPos corner1, BlockPos corner2, Shape shape, String block, List<String> replace, boolean swap,
                boolean clearInside, boolean chests, String label) implements JobSpec {
        public enum Shape {
            FILL,
            /** The four sides. */
            WALLS,
            /** The four sides, floor and ceiling. */
            SHELL,
            /** Only where one of {@link Fill#replace} is, one block at a time. */
            REPLACE
        }

        public Fill {
            replace = List.copyOf(replace);
        }

        public int sizeX() {
            return Math.abs(this.corner1.getX() - this.corner2.getX()) + 1;
        }

        public int sizeY() {
            return Math.abs(this.corner1.getY() - this.corner2.getY()) + 1;
        }

        public int sizeZ() {
            return Math.abs(this.corner1.getZ() - this.corner2.getZ()) + 1;
        }

        public long volume() {
            return (long) this.sizeX() * this.sizeY() * this.sizeZ();
        }
    }

    /**
     * Buy an item from villagers, or sell one to them (CR-B5-AI-TRADE). Goes to the best villager it knows, else looks at
     * the trades of villagers near the player. Trades in whole steps, never past {@code count} or {@code maxPrice}.
     * WALK rules; Jello only: Jello Legit never runs one.
     *
     * @param buy         buy {@code item} from villagers; false sells it to them
     * @param item        item id ("minecraft:enchanted_book" for a book with {@code enchantment})
     * @param enchantment buying: the enchantment it must have ("minecraft:mending"), or null
     * @param level       the lowest level of {@code enchantment} that will do; 0 for any
     * @param count       how many items; 0 when selling: every one in the bag
     * @param maxPrice    buying: the most emeralds to pay, 0 for no limit
     * @param each        {@code maxPrice} is for one item; false: for all of them together
     * @param reroll      when no villager has the book, reroll a librarian that was never traded with (breaks its lectern
     *                    and puts it back)
     * @param sellFirst   buying: when the bag and known chests are short of emeralds, first sell things from the bag to
     *                    known villagers, just enough for the price
     * @param villager    only with this one, which has to be known; null for the best there is
     */
    record Trade(boolean buy, String item, @Nullable String enchantment, int level, int count, int maxPrice, boolean each,
                 boolean reroll, boolean sellFirst, java.util.@Nullable UUID villager, String label) implements JobSpec {
        public Trade {
            count = Math.max(buy ? 1 : 0, count);
            level = Math.max(0, level);
            maxPrice = Math.max(0, maxPrice);
            sellFirst = sellFirst && buy;
        }

        /** From the best villager, without selling anything first. */
        public Trade(boolean buy, String item, @Nullable String enchantment, int level, int count, int maxPrice, boolean each,
                     boolean reroll, String label) {
            this(buy, item, enchantment, level, count, maxPrice, each, reroll, false, null, label);
        }

        public Trade withSellFirst(boolean on) {
            return new Trade(this.buy, this.item, this.enchantment, this.level, this.count, this.maxPrice, this.each, this.reroll, on, this.villager, this.label);
        }

        public Trade withVillager(java.util.@Nullable UUID only) {
            return new Trade(this.buy, this.item, this.enchantment, this.level, this.count, this.maxPrice, this.each, this.reroll, this.sellFirst, only, this.label);
        }
    }

    /**
     * A named spot (an Atlas place or waypoint) as it was when the spec was made.
     */
    record Place(String name, BlockPos pos, ResourceKey<Level> dimension) {
    }
}
