package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.Known;
import com.mentalfrostbyte.jello.ai.exec.McProbe;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.ai.plan.BreakTime;
import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.ai.world.NavBlocks;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.schematic.build.KnownStock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A {@link NeedsPlan} as the Materials tab shows it (board R6): a line for each item, the steps in a few words, and how
 * long it takes. Times come from where the blocks and chests are and what the tools dig; what nobody can say has none.
 *
 * @param ticks everything, the building too, or -1 when part of it can't be worked out
 */
public record NeedsLook(List<Line> lines, List<String> steps, double ticks) {
    /** Walking there and back, a chest opened, a craft made. */
    private static final double WALK = 20.0 / 4.3;
    private static final double OPEN = 60.0;
    private static final double CRAFT = 40.0;
    /** From one block it digs to the next, as {@link AreaLook} has it. */
    private static final double NEXT = 12.0;
    private static final double SMELT = 200.0;

    public enum Mark {
        /** In the bag or a chest. */
        HAVE,
        /** It digs, smelts or crafts it. */
        GET,
        /** Not all of it by itself. */
        LACKS
    }

    /** "Chop 24", "Trees 38 m away · about 1 min"; {@code sub} is empty where there is nothing to add. */
    public record Line(String item, int need, Mark mark, String title, String sub) {
    }

    /** Where things are; -1 for what isn't known. */
    interface World {
        /** The chests that hold {@code item}, null when none does. */
        KnownStock.@Nullable Held chest(String item);

        /** Blocks to the nearest place to dig {@code item}. */
        double near(String item);

        /** Ticks to dig {@code n} of it, there and back. */
        double dig(String item, int n);
    }

    /** Ticks Jello AI takes to place {@code blocks}, before it has placed any. */
    public static double building(long blocks) {
        return blocks * (double) BuildJob.TICKS_EACH;
    }

    /** It goes somewhere or makes something before it can build. */
    public boolean fetches() {
        return this.steps.size() > 1;
    }

    public NeedsLook {
        lines = List.copyOf(lines);
        steps = List.copyOf(steps);
    }

    /** @param blocks blocks still to place */
    public static NeedsLook of(NeedsPlan plan, long blocks) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && player.hasInfiniteMaterials()) {
            return creative(plan, building(blocks));
        }
        return of(plan, player == null || !(JelloAi.get() instanceof JelloAiEngine ai) ? NOWHERE : new Loaded(ai, player), building(blocks));
    }

    static NeedsLook creative(NeedsPlan plan, double build) {
        return new NeedsLook(plan.rows().stream().map(r -> new Line(r.item(), r.need(), Mark.HAVE, JelloText.t("ai.look.creative", "Creative gives it"), "")).toList(),
                List.of(JelloText.t("ai.look.step.build", "Build it")), plan.looking() ? -1 : build);
    }

    static NeedsLook of(NeedsPlan plan, World world, double build) {
        Map<String, NeedsPlan.Step> made = new HashMap<>();
        Set<String> dug = new HashSet<>();
        Set<String> used = new HashSet<>(); // up for something else too: its step makes more than the line says
        plan.steps().forEach(s -> s.from().forEach(f -> used.add(f.item())));
        for (NeedsPlan.Step s : plan.steps()) {
            if (s.how() == NeedsPlan.How.SMELT || s.how() == NeedsPlan.How.CRAFT) {
                made.put(s.item(), s);
            } else if (s.how() == NeedsPlan.How.MINE) {
                dug.add(s.item());
            }
        }
        List<Line> lines = new ArrayList<>();
        for (NeedsPlan.Row row : plan.rows()) {
            lines.add(line(row, made.get(row.item()), dug, used, world));
        }
        return new NeedsLook(lines, steps(plan, dug), ticks(plan, world, build));
    }

    // ---- the lines --------------------------------------------------------------------------------------------

    private static Line line(NeedsPlan.Row row, NeedsPlan.@Nullable Step made, Set<String> dug, Set<String> used, World world) {
        if (row.missing() > 0) {
            String put = row.missing() == 1 ? JelloText.t("ai.look.put_one", "Put 1 in your bag, or it leaves it out")
                    : JelloText.t("ai.look.put", "Put {0} in your bag, or it leaves them out", row.missing());
            return new Line(row.item(), row.need(), Mark.LACKS, row.missing() == row.need() ? JelloText.t("ai.look.cant", "Can't get this by itself")
                    : JelloText.t("ai.look.cant_some", "Can't get {0} of them by itself", row.missing()), put);
        }
        List<String> title = new ArrayList<>();
        List<String> sub = new ArrayList<>();
        Mark mark = Mark.HAVE;
        boolean one = row.parts().size() == 1;
        for (NeedsPlan.Part part : row.parts()) {
            int n = part.count();
            switch (part.how()) {
                case BAG -> title.add(JelloText.t("ai.look.bag", "{0} in your bag", AiWords.num(n)));
                case CHEST -> {
                    KnownStock.Held held = world.chest(row.item());
                    String where = held != null && held.chests() > 1 ? JelloText.t("ai.look.chests", "{0} chests", held.chests())
                            : part.where() == null || part.where().isEmpty() ? JelloText.t("ai.look.chest", "a chest") : part.where();
                    if (one && held != null) {
                        title.add(JelloText.t("ai.look.stored", "{0} in {1}", AiWords.num(held.count()), where));
                        sub.add(JelloText.t("ai.look.takes", "Takes {0}", AiWords.num(n)));
                    } else {
                        title.add(JelloText.t("ai.look.from", "{0} from {1}", AiWords.num(n), where));
                    }
                    if (held != null) {
                        sub.add(JelloText.t("ai.look.away", "{0} away", AiWords.distance(held.distance())));
                    }
                }
                case MINE -> {
                    mark = Mark.GET;
                    title.add(verb(row.item(), n));
                    double near = world.near(row.item());
                    if (near >= 0) {
                        sub.add(chops(row.item()) ? JelloText.t("ai.look.trees", "Trees {0} away", AiWords.distance(near))
                                : JelloText.t("ai.look.away", "{0} away", AiWords.distance(near)));
                    }
                    time(sub, world.dig(row.item(), n));
                }
                case SMELT, CRAFT -> {
                    mark = Mark.GET;
                    boolean smelt = part.how() == NeedsPlan.How.SMELT;
                    NeedsPlan.Stack input = smelt && made != null && !made.from().isEmpty() ? made.from().getFirst() : null;
                    title.add(input != null ? JelloText.t("ai.look.smelt", "Smelt {0} {1}", input.count(), name(input.item()))
                            : smelt ? JelloText.t("ai.look.smelt_n", "Smelt {0}", n)
                            : row.need() == 1 ? JelloText.t("ai.look.craft_it", "Craft it") : JelloText.t("ai.look.craft", "Craft {0}", n));
                    if (input != null) {
                        List<String> how = new ArrayList<>();
                        boolean digs = dug.contains(input.item());
                        if (digs) {
                            how.add(chops(input.item()) ? JelloText.t("ai.look.chops", "Chops the {0}", name(input.item()))
                                    : JelloText.t("ai.look.digs", "Digs the {0}", name(input.item())));
                        }
                        for (NeedsPlan.Stack fuel : made.from().subList(1, made.from().size())) {
                            how.add(how.isEmpty() ? JelloText.t("ai.look.uses_first", "Uses {0} {1}", fuel.count(), name(fuel.item()))
                                    : JelloText.t("ai.look.uses", "uses {0} {1}", fuel.count(), name(fuel.item())));
                        }
                        if (!how.isEmpty()) {
                            sub.add(String.join(", ", how));
                        }
                        double dig = digs ? world.dig(input.item(), input.count()) : 0;
                        time(sub, dig < 0 ? -1 : dig + input.count() * SMELT);
                    } else if (made != null && !made.from().isEmpty()) {
                        sub.add(JelloText.t("ai.look.made_from", "From {0}", String.join(", ",
                                made.from().stream().map(s -> used.contains(row.item()) ? name(s.item()) : s.count() + " " + name(s.item())).toList())));
                    }
                }
            }
        }
        for (int i = 1; i < title.size(); i++) {
            title.set(i, AiWords.lowerFirst(title.get(i)));
        }
        return new Line(row.item(), row.need(), mark, String.join(", ", title), String.join(" · ", sub));
    }

    private static void time(List<String> sub, double ticks) {
        if (ticks >= 0) {
            sub.add(JelloText.t("ai.time.roughly", "about {0}", AiWords.about(ticks)));
        }
    }

    private static String name(String item) {
        return AiWords.lowerName(NeedsPlan.name(item));
    }

    private static boolean chops(String item) {
        return item.endsWith("_log") || item.endsWith("_stem");
    }

    private static String verb(String item, int n) {
        GoalPlan.Target t = GoalPlan.source(item);
        return chops(item) ? JelloText.t("ai.look.chop", "Chop {0}", n)
                : t != null && t.tier() < 0 ? JelloText.t("ai.look.dig", "Dig {0}", n) : JelloText.t("ai.look.mine", "Mine {0}", n);
    }

    // ---- the steps --------------------------------------------------------------------------------------------

    private static List<String> steps(NeedsPlan plan, Set<String> dug) {
        List<String> out = new ArrayList<>();
        Map<String, String> smelted = new HashMap<>(); // what it digs → what that becomes, when only that uses it
        Map<String, Integer> uses = new HashMap<>();
        List<String> crafts = new ArrayList<>();
        for (NeedsPlan.Step s : plan.steps()) {
            s.from().forEach(f -> uses.merge(f.item(), 1, Integer::sum));
        }
        Set<String> wanted = new HashSet<>();
        plan.rows().forEach(r -> wanted.add(r.item()));
        for (NeedsPlan.Step s : plan.steps()) {
            String input = s.how() == NeedsPlan.How.SMELT && !s.from().isEmpty() ? s.from().getFirst().item() : null;
            if (input != null && dug.contains(input) && uses.get(input) == 1 && !wanted.contains(input)) {
                smelted.put(input, s.item());
            }
        }
        for (NeedsPlan.Step s : plan.steps()) {
            String name = name(s.item());
            String said = switch (s.how()) {
                case BAG, CHEST -> JelloText.t("ai.look.step.take", "Take from {0}", s.where() == null || s.where().isEmpty()
                        ? JelloText.t("ai.look.chest", "a chest") : s.where());
                case MINE -> smelted.containsKey(s.item())
                        ? JelloText.t("ai.look.step.dig_smelt", "Dig {0} and smelt {1}", name, name(smelted.get(s.item())))
                        : verb(s.item(), s.count()) + " " + name;
                case SMELT -> smelted.containsValue(s.item()) ? null : JelloText.t("ai.look.step.smelt", "Smelt {0}", name);
                case CRAFT -> {
                    crafts.add(name);
                    yield null;
                }
            };
            if (said != null && !out.contains(said)) {
                out.add(said);
            }
        }
        if (!crafts.isEmpty()) {
            List<String> kinds = crafts.stream().distinct().toList();
            // What the build itself takes, before the planks and sticks on the way there.
            List<String> own = plan.steps().stream().filter(s -> s.how() == NeedsPlan.How.CRAFT && wanted.contains(s.item())).map(s -> name(s.item()))
                    .distinct().toList();
            List<String> named = own.isEmpty() ? kinds : own;
            out.add(named.size() <= 2 ? JelloText.t("ai.look.step.craft", "Craft {0}", String.join(", ", named))
                    : JelloText.t("ai.look.step.craft_more", "Craft {0} and {1} more", String.join(", ", named.subList(0, 1)), named.size() - 1));
        }
        out.add(out.isEmpty() ? JelloText.t("ai.look.step.build", "Build it") : JelloText.t("ai.look.step.back", "Come back and build"));
        return out;
    }

    // ---- the time ---------------------------------------------------------------------------------------------

    private static double ticks(NeedsPlan plan, World world, double build) {
        double sum = build;
        Map<String, Double> chests = new HashMap<>();
        for (NeedsPlan.Step s : plan.steps()) {
            switch (s.how()) {
                case BAG, CHEST -> {
                    KnownStock.Held held = world.chest(s.item());
                    if (held == null) {
                        return -1;
                    }
                    chests.merge(String.valueOf(s.where()), held.distance() * 2 * WALK + OPEN, Math::max);
                }
                case MINE -> {
                    double dig = world.dig(s.item(), s.count());
                    if (dig < 0) {
                        return -1;
                    }
                    sum += dig;
                }
                case SMELT -> sum += s.count() * SMELT;
                case CRAFT -> sum += CRAFT;
            }
        }
        return plan.looking() ? -1 : sum + chests.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    private static final World NOWHERE = new World() {
        @Override
        public KnownStock.@Nullable Held chest(String item) {
            return null;
        }

        @Override
        public double near(String item) {
            return -1;
        }

        @Override
        public double dig(String item, int n) {
            return -1;
        }
    };

    /** The loaded chunks, the known chests and the tools in the bag. */
    private static final class Loaded implements World {
        private final JelloAiEngine ai;
        private final LocalPlayer player;
        private final Map<Item, KnownStock.Held> stock;
        private final BreakTime tools;
        private final McProbe probe = new McProbe();

        Loaded(JelloAiEngine ai, LocalPlayer player) {
            this.ai = ai;
            this.player = player;
            this.stock = KnownStock.near(player);
            this.tools = ToolPicker.breakTime(player.getInventory(), ai.legit(), ai.settings().toolFloor());
            this.probe.level(player.level());
        }

        @Override
        public KnownStock.@Nullable Held chest(String item) {
            Identifier id = Identifier.tryParse(item);
            return id == null ? null : this.stock.get(BuiltInRegistries.ITEM.getValue(id));
        }

        /** The nearest seen block of {@code item}, when it digs the nearest ones rather than a tunnel at some depth. */
        private @Nullable Known nearest(String item, int atLeast) {
            GoalPlan.Target t = GoalPlan.source(item);
            if (t == null || t.branch() || t.smelted() || BuildNeeds.UNDERGROUND.contains(item)) {
                return null;
            }
            Known best = null;
            int count = 0;
            for (String block : t.blocks()) {
                Known k = this.ai.known(block);
                count += k.count();
                if (k.nearest() != null && (best == null || k.distance() < best.distance())) {
                    best = k;
                }
            }
            return count >= atLeast ? best : null;
        }

        @Override
        public double near(String item) {
            Known k = this.nearest(item, 1);
            return k == null ? -1 : k.distance();
        }

        @Override
        public double dig(String item, int n) {
            if (BuildNeeds.UNDERGROUND.contains(item)) { // below any ground: nobody looks for the nearest stone
                Block block = item.endsWith("deepslate") ? Blocks.DEEPSLATE : Blocks.STONE;
                return this.each(NavBlocks.TABLE.entry(NavBlocks.id(block.defaultBlockState())), n);
            }
            Known k = this.nearest(item, n);
            BlockPos at = k == null ? null : k.nearest();
            if (at == null) {
                return -1;
            }
            double each = this.each(this.probe.entry(at.getX(), at.getY(), at.getZ()), n);
            return each < 0 ? -1 : k.distance() * 2 * WALK + each;
        }

        /** Without the tool for it, it makes one first: how long that takes depends on too much. */
        private double each(int entry, int n) {
            return !Nav.breakable(entry) || !this.tools.harvests(entry) ? -1 : n * (this.tools.ticks(entry) + NEXT);
        }
    }
}
