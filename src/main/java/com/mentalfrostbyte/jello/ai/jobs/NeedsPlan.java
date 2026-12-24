package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Where the things a build still needs come from: the bag, then chests the player has opened, then mining, crafting and
 * smelting, and what none of those give. The recipes are the game's ({@link RecipeBook}), where to dig and with what is
 * {@link GoalPlan}'s. Pure: counts in, plan out; {@link BuildNeeds} feeds it from the game.
 *
 * @param rows    one per item the build needs
 * @param steps   what has to be done for them, in order, the things on the way (planks, a furnace, coal) included
 * @param looking the loaded chunks aren't searched yet: more may turn up
 * @param unopened names of storage chests nobody has opened yet; gathering looks into them first, so it may find more
 */
public record NeedsPlan(List<Row> rows, List<Step> steps, boolean looking, List<String> unopened) {
    public enum How {
        BAG, CHEST, MINE, SMELT, CRAFT
    }

    /** {@code count} of an item from one place; {@code where} names the nearest chest that has some, else null. */
    public record Part(How how, int count, @Nullable String where) {
    }

    /**
     * @param item    item id
     * @param need    how many the build still takes
     * @param parts   where they come from
     * @param missing how many of them it can't get by itself
     */
    public record Row(String item, int need, List<Part> parts, int missing) {
        public Row {
            parts = List.copyOf(parts);
        }

        /** "12 in your bag · 30 in “Storage” · craft 22 · can't get 4 by itself". */
        public String text() {
            List<String> out = new ArrayList<>();
            for (Part p : this.parts) {
                out.add(switch (p.how()) {
                    case BAG -> JelloText.t("ai.needs.bag", "{0} in your bag", p.count());
                    case CHEST -> JelloText.t("ai.needs.chest", "{0} in “{1}”", p.count(), p.where() == null ? "" : p.where());
                    case MINE -> JelloText.t("ai.needs.mine", "mine {0}", p.count());
                    case SMELT -> JelloText.t("ai.needs.smelt", "smelt {0}", p.count());
                    case CRAFT -> JelloText.t("ai.needs.craft", "craft {0}", p.count());
                });
            }
            if (this.missing > 0) {
                out.add(this.missing == this.need ? JelloText.t("ai.needs.cantAny", "Jello can't get this by itself")
                        : JelloText.t("ai.needs.cant", "Jello can't get {0} by itself", this.missing));
            }
            return String.join(" · ", out);
        }
    }

    /** So many of an item. */
    public record Stack(String item, int count) {
    }

    /**
     * One thing to do: take, mine, smelt or craft {@code count} of {@code item}.
     *
     * @param from what a craft or smelt uses up, the fuel last; empty for the others
     */
    public record Step(How how, String item, int count, @Nullable String where, List<Stack> from) {
        public Step {
            from = List.copyOf(from);
        }

        public Step(How how, String item, int count, @Nullable String where) {
            this(how, item, count, where, List.of());
        }

        /** "Take 30 Oak Planks from “Storage”", "Craft 22 Oak Stairs". */
        public String text() {
            String name = name(this.item);
            return switch (this.how) {
                case BAG, CHEST -> JelloText.t("ai.needs.step.take", "Take {0} {1} from “{2}”", this.count, name, this.where == null ? "" : this.where);
                case MINE -> JelloText.t("ai.needs.step.mine", "Mine {0} {1}", this.count, name);
                case SMELT -> JelloText.t("ai.needs.step.smelt", "Smelt {0} {1}", this.count, name);
                case CRAFT -> JelloText.t("ai.needs.step.craft", "Craft {0} {1}", this.count, name);
            };
        }
    }

    public NeedsPlan {
        rows = List.copyOf(rows);
        steps = List.copyOf(steps);
        unopened = List.copyOf(unopened);
    }

    NeedsPlan(List<Row> rows, List<Step> steps, boolean looking) {
        this(rows, steps, looking, List.of());
    }

    /** Nothing is missing that it can't get. */
    public boolean complete() {
        return this.rows.stream().allMatch(r -> r.missing() == 0);
    }

    /** "46 Oak Leaves, 4 Bell": what it can't get, at most {@code most} of them; empty when it can get it all. */
    public String missingText(int most) {
        List<Row> lacks = this.rows.stream().filter(r -> r.missing() > 0).toList();
        String text = String.join(", ", lacks.stream().limit(most).map(r -> r.missing() + " " + name(r.item())).toList());
        return lacks.size() > most ? text + ", …" : text;
    }

    /** The game's name for an item id. */
    public static String name(String item) {
        Identifier id = Identifier.tryParse(item);
        return id == null || !BuiltInRegistries.ITEM.containsKey(id) ? item
                : Component.translatable(BuiltInRegistries.ITEM.getValue(id).getDescriptionId()).getString();
    }

    // ---- working it out ---------------------------------------------------------------------------------------

    /**
     * One recipe to run {@code times} times: a craft with one item picked for each cell, or {@code times} of
     * {@code input} through the furnace, on {@code fuel}.
     */
    record Make(Workbench.@Nullable Recipe recipe, @Nullable String input, String output, int times, int count, @Nullable Stack fuel) {
        boolean smelted() {
            return this.input != null;
        }

        List<Stack> uses() {
            List<Stack> out = new ArrayList<>();
            if (this.recipe != null) {
                this.recipe.uses().forEach((ing, n) -> out.add(new Stack(ing.key(), n * this.times)));
            } else {
                out.add(new Stack(java.util.Objects.requireNonNull(this.input), this.times));
            }
            if (this.fuel != null) {
                out.add(this.fuel);
            }
            return out;
        }
    }

    /** The plan and what a {@link GatherJob} runs of it. */
    record Work(NeedsPlan plan, Map<String, Integer> take, Map<String, Integer> mine, List<Make> make) {
    }

    /** What is at hand and where the rest may come from. Item ids to counts. */
    record Known(Map<String, Integer> bag, Map<String, Integer> chests, Map<String, String> chestNames,
                 Function<String, RecipeBook.@Nullable Entry> recipes, Function<String, GoalPlan.@Nullable Target> sources) {
    }

    static Work of(Map<String, Integer> needs, Known known, boolean looking) {
        return new Planner(known).plan(needs, looking);
    }

    static final String TABLE = "minecraft:crafting_table";
    static final String FURNACE = "minecraft:furnace";
    private static final List<String> COALS = List.of("minecraft:coal", "minecraft:charcoal");
    /** Up to this many smelts, planks do for fuel before it goes looking for coal. */
    private static final int PLANK_FUEL = 24;

    private static final class Planner {
        /** Things made of things made of things, at most. */
        private static final int DEEPEST = 8;
        /** Looks before it calls an item hopeless: a kind of wood has many ways to fail. */
        private static final int MOST_LOOKS = 20_000;

        private final Known known;
        private final Set<String> making = new HashSet<>();
        private int looks;
        private State now;

        /** What is left at hand, and what is to be done so far; copied to try something and take it back. */
        private record State(Map<String, Integer> bag, Map<String, Integer> chests, Map<String, Integer> take, Map<String, Integer> mine,
                             List<Make> make, Set<String> stations) {
            State copy() {
                return new State(new HashMap<>(this.bag), new HashMap<>(this.chests), new LinkedHashMap<>(this.take), new LinkedHashMap<>(this.mine),
                        new ArrayList<>(this.make), new HashSet<>(this.stations));
            }
        }

        Planner(Known known) {
            this.known = known;
            this.now = new State(new HashMap<>(known.bag()), new HashMap<>(known.chests()), new LinkedHashMap<>(), new LinkedHashMap<>(),
                    new ArrayList<>(), new HashSet<>());
        }

        Work plan(Map<String, Integer> needs, boolean looking) {
            // What the build takes as it is comes first: nothing of it goes into making something else.
            Map<String, List<Part>> parts = new LinkedHashMap<>();
            Map<String, Integer> rest = new LinkedHashMap<>();
            needs.forEach((item, need) -> {
                List<Part> from = new ArrayList<>();
                int left = need;
                int bag = this.use(this.now.bag(), item, left);
                left -= bag;
                int chest = this.fromChests(item, left);
                left -= chest;
                if (bag > 0) {
                    from.add(new Part(How.BAG, bag, null));
                }
                if (chest > 0) {
                    from.add(new Part(How.CHEST, chest, this.known.chestNames().get(item)));
                }
                parts.put(item, from);
                rest.put(item, left);
            });
            List<Row> rows = new ArrayList<>();
            needs.forEach((item, need) -> {
                int left = rest.get(item);
                int made = left > 0 ? this.most(item, left) : 0;
                if (made > 0) {
                    parts.get(item).add(new Part(java.util.Objects.requireNonNull(this.make(item, made)), made, null));
                }
                rows.add(new Row(item, need, parts.get(item), left - made));
            });
            List<Make> make = merged(this.now.make());
            List<Step> steps = new ArrayList<>();
            this.now.take().forEach((item, n) -> steps.add(new Step(How.CHEST, item, n, this.known.chestNames().get(item))));
            this.now.mine().forEach((item, n) -> steps.add(new Step(How.MINE, item, n, null)));
            make.forEach(m -> steps.add(new Step(m.smelted() ? How.SMELT : How.CRAFT, m.output(), m.count(), null, m.uses())));
            return new Work(new NeedsPlan(rows, steps, looking), Collections.unmodifiableMap(this.now.take()),
                    Collections.unmodifiableMap(this.now.mine()), make);
        }

        /** How many of {@code n} it can make: all of them, or as many as the ingredients at hand allow. */
        private int most(String item, int n) {
            if (this.fits(item, n)) {
                return n;
            }
            int low = 0;
            int high = n;
            while (high - low > 1) {
                int mid = (low + high) >>> 1;
                if (this.fits(item, mid)) {
                    low = mid;
                } else {
                    high = mid;
                }
            }
            return low;
        }

        private boolean fits(String item, int n) {
            State before = this.now.copy();
            boolean fits = this.make(item, n) != null;
            this.now = before;
            return fits;
        }

        private int use(Map<String, Integer> from, String item, int n) {
            int have = Math.min(n, from.getOrDefault(item, 0));
            if (have > 0) {
                from.merge(item, -have, Integer::sum);
            }
            return Math.max(0, have);
        }

        private int fromChests(String item, int n) {
            int got = this.use(this.now.chests(), item, n);
            if (got > 0) {
                this.now.take().merge(item, got, Integer::sum);
            }
            return got;
        }

        /** {@code n} of an ingredient, from wherever; false leaves {@link #now} half done, for the caller to take back. */
        private boolean get(String item, int n) {
            int left = n - this.use(this.now.bag(), item, n);
            left -= this.fromChests(item, left);
            return left <= 0 || this.make(item, left) != null;
        }

        /** {@code n} of one kind of {@code items}: the kind there is most of, else the first it can get. */
        private @Nullable String getOne(List<String> items, int n) {
            List<String> order = new ArrayList<>(items);
            // After those, a kind it gets anyway: sticks from the spruce it cuts, not one oak more.
            Set<String> anyway = new HashSet<>(this.now.mine().keySet());
            this.now.make().forEach(m -> anyway.add(m.output()));
            order.sort(java.util.Comparator.comparingInt((String i) -> -this.atHand(i)).thenComparing(i -> !anyway.contains(i)));
            for (String item : order) {
                State before = this.now.copy();
                if (this.get(item, n)) {
                    return item;
                }
                this.now = before;
            }
            return null;
        }

        private int atHand(String item) {
            return this.now.bag().getOrDefault(item, 0) + this.now.chests().getOrDefault(item, 0);
        }

        /** Digs, crafts or smelts {@code n}: how, or null when it can't. */
        private @Nullable How make(String item, int n) {
            if (++this.looks > MOST_LOOKS || this.making.size() >= DEEPEST) {
                return null;
            }
            GoalPlan.Target source = this.known.sources().apply(item);
            if (source != null) {
                int raw = source.smelted() ? Math.min(n, this.atHand(source.mined())) : 0;
                if (raw > 0) {
                    State before = this.now.copy();
                    Stack fuel = this.get(source.mined(), raw) ? this.furnace(raw) : null;
                    if (fuel != null) {
                        this.now.make().add(new Make(null, source.mined(), item, raw, raw, fuel));
                    } else {
                        this.now = before;
                        raw = 0;
                    }
                }
                if (n > raw) {
                    this.now.mine().merge(item, n - raw, Integer::sum);
                }
                return n > raw ? How.MINE : How.SMELT;
            }
            RecipeBook.Entry entry = this.known.recipes().apply(item);
            if (entry == null || !this.making.add(item)) {
                return null;
            }
            try {
                return this.make(entry, n);
            } finally {
                this.making.remove(item);
            }
        }

        private @Nullable How make(RecipeBook.Entry entry, int n) {
            State before = this.now.copy();
            int times = GoalPlan.ceilDiv(n, entry.makes());
            Map<List<String>, Integer> uses = new LinkedHashMap<>();
            for (List<String> cell : entry.cells()) {
                if (!cell.isEmpty()) {
                    uses.merge(cell, 1, Integer::sum);
                }
            }
            Map<List<String>, String> picked = new HashMap<>();
            for (Map.Entry<List<String>, Integer> use : uses.entrySet()) {
                String item = this.getOne(use.getKey(), use.getValue() * times);
                if (item == null) {
                    this.now = before;
                    return null;
                }
                picked.put(use.getKey(), item);
            }
            boolean big = entry.width() > 2 || entry.height() > 2;
            Stack fuel = entry.smelted() ? this.furnace(times) : null;
            if (entry.smelted() ? fuel == null : big && !this.station(TABLE)) {
                this.now = before;
                return null;
            }
            int count = times * entry.makes();
            if (entry.smelted()) {
                this.now.make().add(new Make(null, picked.values().iterator().next(), entry.output(), times, count, fuel));
            } else {
                List<@Nullable String> cells = new ArrayList<>();
                entry.cells().forEach(c -> cells.add(c.isEmpty() ? null : picked.get(c)));
                this.now.make().add(new Make(Workbench.recipe(entry.output(), entry.makes(), entry.width(), entry.height(), cells), null,
                        entry.output(), times, count, null));
            }
            this.now.bag().merge(entry.output(), count - n, Integer::sum);
            return entry.smelted() ? How.SMELT : How.CRAFT;
        }

        /** A crafting table or furnace in the bag; the same one does for everything. */
        private boolean station(String item) {
            if (this.now.stations().contains(item)) {
                return true;
            }
            if (!this.get(item, 1)) {
                return false;
            }
            this.now.stations().add(item);
            return true;
        }

        /** A furnace and what burns for {@code n} items: coal at hand, planks for a few, else coal to mine; null without. */
        private @Nullable Stack furnace(int n) {
            if (!this.station(FURNACE)) {
                return null;
            }
            int coal = GoalPlan.ceilDiv(n, 8);
            for (String item : COALS) {
                if (this.atHand(item) >= coal) {
                    return this.get(item, coal) ? new Stack(item, coal) : null;
                }
            }
            RecipeBook.Entry table = n <= PLANK_FUEL ? this.known.recipes().apply(TABLE) : null;
            int planks = GoalPlan.ceilDiv(coal * 8 * 2, 3);
            String plank = table == null ? null : this.getOne(table.cells().getFirst(), planks);
            if (plank != null) {
                return new Stack(plank, planks);
            }
            return this.get(COALS.getFirst(), coal) ? new Stack(COALS.getFirst(), coal) : null;
        }

        /** The same recipe twice becomes one, unless its ingredients are made in between. */
        private static List<Make> merged(List<Make> all) {
            Set<String> made = new HashSet<>();
            all.forEach(m -> made.add(m.output()));
            List<Make> out = new ArrayList<>();
            for (Make m : all) {
                int same = -1;
                for (int i = 0; i < out.size() && same < 0; i++) {
                    if (sameRecipe(out.get(i), m) && uses(m).stream().noneMatch(made::contains)) {
                        same = i;
                    }
                }
                if (same < 0) {
                    out.add(m);
                } else {
                    Make a = out.get(same);
                    out.set(same, new Make(a.recipe(), a.input(), a.output(), a.times() + m.times(), a.count() + m.count(), sum(a.fuel(), m.fuel())));
                }
            }
            return List.copyOf(out);
        }

        /** Null where it burns two things: nobody asks for both. */
        private static @Nullable Stack sum(@Nullable Stack a, @Nullable Stack b) {
            return a == null || b == null || !a.item().equals(b.item()) ? null : new Stack(a.item(), a.count() + b.count());
        }

        private static boolean sameRecipe(Make a, Make b) {
            return a.output().equals(b.output()) && java.util.Objects.equals(a.input(), b.input())
                    && (a.recipe() == null || b.recipe() != null && java.util.Arrays.equals(a.recipe().cells(), b.recipe().cells()));
        }

        private static List<String> uses(Make m) {
            return m.recipe() == null ? List.of(java.util.Objects.requireNonNull(m.input()))
                    : m.recipe().uses().keySet().stream().map(Workbench.Ing::key).toList();
        }
    }
}
