package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Builds the loaded schematic and gets what it needs first: out of known chests, by mining, crafting and smelting, by the
 * {@link NeedsPlan}, which it works out again after every step. What it can't get it says before it starts, and waits
 * for an answer. A build that takes more than the bag holds goes in rounds, the lowest layers first. "Only get them"
 * ({@link JobSpec.Build#only}) ends with the first bagful instead of building.
 */
final class GatherJob extends Job {
    private enum Stage {
        /** Looking over the whole placement, to say what is missing before anything else. */
        LOOK,
        /** What the next layers take, as much as fits the bag. */
        ROUND,
        GATHER, ASK, BUILD
    }

    /** Bag slots left for tools and what crafting needs on the way. */
    private static final int SPARE_SLOTS = 8;
    /** Times a chest, a dig or a craft may bring nothing before it is given up. */
    private static final int TRIES = 2;
    /** On the spot this long with nothing gained, a step is given up; the second is a full furnace load and some. */
    private static final int STALL_TICKS = 1200;
    private static final int FURNACE_TICKS = 15_000;
    /** Longest wait for the loaded chunks to be searched. */
    private static final int LOOK_TICKS = 600;
    /** Builds in a row that placed nothing before it ends. */
    private static final int IDLE_BUILDS = 2;

    /** How a dig with {@link GoalPlan}'s tools runs: like any other job, with the player there. */
    private static final JobSpec.Away AWAY = new JobSpec.Away(JobSpec.Away.WhenDone.STAY, false, false, false, null);

    private Stage stage = Stage.LOOK;
    private @Nullable PlacementView view;
    private BuildNeeds.@Nullable Scan scan;
    private Map<String, Integer> round = Map.of();
    /** Everything the placement takes, by item. */
    private Set<String> wanted = Set.of();
    private Map<String, Integer> total = Map.of();
    private final boolean only;
    private @Nullable Job child;
    /** What the child is for ("mine minecraft:sand"), the items it should bring, and how many there were before. */
    private String doing = "";
    private List<String> brings = List.of();
    private Map<String, Integer> before = Map.of();
    private final Map<String, Integer> fails = new HashMap<>();
    private final Set<String> tried = new HashSet<>();
    /** Items the player said to build without as far as they are missing. */
    private final Set<String> skip = new HashSet<>();
    private Map<String, Integer> missing = Map.of();
    private Map<String, Integer> askedWith = Map.of();
    private Map<String, Integer> lookedAt = Map.of();
    private boolean told;
    private boolean bagFull;
    private int waited;
    private int idle;
    private int replans;

    GatherJob(JelloAiEngine ai, JobSpec.Build spec) {
        super(ai, spec);
        this.only = spec.only();
    }

    @Override
    Tick tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            return Tick.RUNNING;
        }
        if (this.view == null) {
            this.view = SchematicManager.get().activeView();
            if (this.view == null) {
                return Tick.failed(JelloText.t("ai.build.none", "Load a schematic first"));
            }
        } else if (!this.view.isCurrent() && !(this.child instanceof BuildJob)) {
            return Tick.stopped(JelloText.t("ai.build.moved", "The schematic was moved or changed"));
        }
        if (this.child != null) {
            return this.run(player, this.child);
        }
        return switch (this.stage) {
            case LOOK, ROUND -> this.look(player, level, this.view);
            case GATHER -> this.gather(player, this.view);
            case ASK -> this.ask(player);
            case BUILD -> this.only ? this.got(player) : this.build();
        };
    }

    // ---- what is needed ---------------------------------------------------------------------------------------

    private Tick look(LocalPlayer player, ClientLevel level, PlacementView view) {
        if (player.hasInfiniteMaterials()) {
            this.stage = Stage.BUILD;
            return Tick.RUNNING;
        }
        boolean all = this.stage == Stage.LOOK;
        if (all && this.scan == null) {
            List<JobSpec.Place> chests = KnownChests.unopened(player, p -> this.tried.contains("look " + GoalSight.xyz(p)));
            if (!chests.isEmpty()) {
                JobSpec.Place chest = chests.getFirst(); // the player's own storage: a look inside, before it says what is missing
                this.start("look " + GoalSight.xyz(chest.pos()), List.of(), player,
                        new StashJob(this.ai, new JobSpec.Stash(chest, chest.name(), true, List.of(), 0), s -> false),
                        JelloText.t("ai.gather.look", "looking into {0}", chest.name()));
                return Tick.RUNNING;
            }
        }
        if (this.scan == null) {
            this.scan = new BuildNeeds.Scan(view, all ? Integer.MAX_VALUE : Math.max(1, this.room(player)));
        }
        if (!this.scan.tick(level)) {
            return Tick.RUNNING;
        }
        Map<String, Integer> found = this.scan.found();
        if (!all) {
            this.round = found;
            this.scan = null;
            this.waited = 0;
            this.stage = Stage.GATHER;
            return Tick.RUNNING;
        }
        NeedsPlan plan = new BuildNeeds.Finder(this.ai, player, view, this.tried).plan(found).plan();
        if (plan.looking() && ++this.waited < LOOK_TICKS) {
            return Tick.RUNNING;
        }
        this.scan = null;
        this.waited = 0;
        this.wanted = Set.copyOf(found.keySet());
        this.total = found;
        this.tell(plan);
        this.missing = this.lacks(plan);
        this.stage = this.missing.isEmpty() ? Stage.ROUND : Stage.ASK;
        return Tick.RUNNING;
    }

    /** Stacks of materials the bag takes: its free slots and those that hold building blocks already, less a few. */
    private int room(LocalPlayer player) {
        int slots = -SPARE_SLOTS;
        for (int i = 0; i < Bag.SLOTS; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            slots += stack.isEmpty() || !stack.isDamageableItem() && this.wanted.contains(Bag.id(stack)) ? 1 : 0;
        }
        return slots;
    }

    /** The plan's steps in chat, once: what it does for a while without placing a block. */
    private void tell(NeedsPlan plan) {
        if (this.told || plan.steps().isEmpty()) {
            return;
        }
        this.told = true;
        List<String> steps = plan.steps().stream().map(NeedsPlan.Step::text).toList();
        String text = String.join(", ", steps.subList(0, Math.min(6, steps.size())));
        text = steps.size() > 6 ? text + ", …" : text;
        this.ai.say(this.only ? JelloText.t("ai.gather.only", "For the build: {0}", text) : JelloText.t("ai.gather.first", "Before it builds: {0}", text));
    }

    private Map<String, Integer> lacks(NeedsPlan plan) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (NeedsPlan.Row row : plan.rows()) {
            if (row.missing() > 0 && !this.skip.contains(row.item())) {
                out.put(row.item(), row.missing());
            }
        }
        return out;
    }

    // ---- getting it -------------------------------------------------------------------------------------------

    private Tick gather(LocalPlayer player, PlacementView view) {
        BuildNeeds.Finder finder = new BuildNeeds.Finder(this.ai, player, view, this.tried);
        NeedsPlan.Work work = finder.plan(this.round);
        if (finder.looking && ++this.waited < LOOK_TICKS) {
            return Tick.RUNNING;
        }
        this.waited = 0;
        boolean some = this.round.keySet().stream().anyMatch(id -> Workbench.count(player.getInventory(), id) > 0);
        if (work.plan().steps().isEmpty() || some && (this.bagFull || player.getInventory().getFreeSlot() < 0)) {
            // A full bag builds with what it has, and comes back for the rest.
            this.missing = this.bagFull ? Map.of() : this.lacks(work.plan());
            this.bagFull = false;
            this.stage = this.missing.isEmpty() ? Stage.BUILD : Stage.ASK;
            return Tick.RUNNING;
        }
        this.bagFull = false;
        this.next(player, finder, work);
        return Tick.RUNNING;
    }

    /** The first thing to do: chests, then digs that may take new tools, then other digs, then crafting and smelting. */
    private void next(LocalPlayer player, BuildNeeds.Finder finder, NeedsPlan.Work work) {
        Map<String, Integer> bag = Bag.counts(player.getInventory());
        if (!work.take().isEmpty()) {
            ContainerCache.Entry chest = KnownChests.holding(player, s -> work.take().containsKey(Bag.id(s)), finder.skipped());
            if (chest != null) {
                JobSpec.Place place = KnownChests.place(chest);
                Map<String, Integer> until = new HashMap<>();
                work.take().forEach((id, n) -> until.put(id, bag.getOrDefault(id, 0) + n));
                List<String> ids = List.copyOf(work.take().keySet());
                this.start("chest " + GoalSight.xyz(chest.pos()), ids, player,
                        new StashJob(this.ai, new JobSpec.Stash(place, place.name(), true, ids, 0),
                                s -> Workbench.count(player.getInventory(), Bag.id(s)) < until.getOrDefault(Bag.id(s), 0)),
                        JelloText.t("ai.gather.chest", "from {0}", place.name()));
                return;
            }
        }
        for (boolean tools : new boolean[]{true, false}) {
            for (Map.Entry<String, Integer> e : work.mine().entrySet()) {
                String item = e.getKey();
                GoalPlan.Target t = GoalPlan.source(item);
                if (t == null || t.tier() >= 0 != tools) {
                    continue;
                }
                String label = NeedsPlan.name(item);
                Job dig = tools ? GoalJob.part(this.ai, new JobSpec.Goal(item, bag.getOrDefault(item, 0) + e.getValue(), null, AWAY, label), t)
                        : this.ai.goalChild(new JobSpec.Mine(t.blocks(), e.getValue(), JobSpec.Pattern.NEAREST_KNOWN, Integer.MIN_VALUE, 3, 32, 1, 2,
                        null, false, this.rules(), label));
                this.start("mine " + item, List.of(item, t.mined()), player, dig, new NeedsPlan.Step(NeedsPlan.How.MINE, item, e.getValue(), null).text());
                return;
            }
        }
        List<NeedsPlan.Make> make = work.make();
        if (make.isEmpty()) {
            this.stage = Stage.BUILD; // the chest it counted on is gone
            return;
        }
        boolean smelt = make.getFirst().smelted();
        List<NeedsPlan.Make> batch = make.stream().takeWhile(m -> m.smelted() == smelt).toList();
        NeedsPlan.Make first = batch.getFirst();
        List<String> out = batch.stream().map(NeedsPlan.Make::output).toList();
        Job job;
        if (smelt) {
            List<Workbench.Smelt> loads = new ArrayList<>();
            for (NeedsPlan.Make m : batch) {
                for (int left = m.times(); left > 0; left -= 64) {
                    loads.add(new Workbench.Smelt(java.util.Objects.requireNonNull(m.input()), Math.min(64, left)));
                }
            }
            job = new GoalSteps.SmeltStep(this.ai, this.spec, loads);
        } else {
            job = new GoalSteps.CraftStep(this.ai, this.spec, batch.stream()
                    .map(m -> new Workbench.Craft(java.util.Objects.requireNonNull(m.recipe()), m.times())).toList());
        }
        this.start("make " + first.output(), out, player, job,
                new NeedsPlan.Step(smelt ? NeedsPlan.How.SMELT : NeedsPlan.How.CRAFT, first.output(), first.count(), null).text());
    }

    private void start(String doing, List<String> brings, LocalPlayer player, Job job, String label) {
        this.doing = doing;
        this.brings = brings;
        this.before = BuildNeeds.counts(player, brings);
        this.child = job;
        this.label = label;
        this.replans = 0;
        this.moved(player);
        this.ai.message(this.note());
    }

    private String label = "";

    /** Where it was when it last got on, how much was in the bag, and since when. */
    private long lastFeet;
    private int lastItems;
    private long lastMoved;

    private void moved(LocalPlayer player) {
        this.lastFeet = this.ai.feet();
        this.lastItems = items(player);
        this.lastMoved = this.ai.ticks();
    }

    private static int items(LocalPlayer player) {
        return Bag.counts(player.getInventory()).values().stream().mapToInt(Integer::intValue).sum();
    }

    /** On the spot for minutes with nothing gained: this way leads nowhere. A furnace gets the time it takes. */
    private boolean stalled(LocalPlayer player, Job child) {
        if (this.ai.ticks() % 20 != 0) {
            return false;
        }
        if (com.mentalfrostbyte.jello.ai.plan.Pos.dist(this.lastFeet, this.ai.feet()) > 3 || items(player) != this.lastItems) {
            this.moved(player);
        }
        boolean furnace = child instanceof GoalSteps.SmeltStep || child instanceof GoalJob g && g.smelts();
        return this.ai.ticks() - this.lastMoved > (furnace ? FURNACE_TICKS : STALL_TICKS);
    }

    private String note() {
        return JelloText.t("ai.gather.now", "Getting materials: {0}", this.label);
    }

    /** The player's mining rules, but a full bag never leaves for a chest and nothing the build needs is junk. */
    private MineRules rules() {
        MineRules base = this.ai.settings().mineRules();
        List<String> junk = base.junk().stream().filter(id -> !this.wanted.contains(id) && !this.round.containsKey(id)).toList();
        return new MineRules(MineRules.FullRule.DROP_JUNK, base.slotsLeft(), null, junk, base.fortune(), List.of(), true, base.toolFloor(), false,
                base.torches(), base.eat(), base.eatBelow(), MineRules.WhenDone.STAY);
    }

    // ---- building it ------------------------------------------------------------------------------------------

    /** The end of "only get them": all of it, or as much as goes into the bag. */
    private Tick got(LocalPlayer player) {
        Map<String, Integer> bag = BuildNeeds.counts(player, List.copyOf(this.total.keySet()));
        boolean all = player.hasInfiniteMaterials()
                || this.total.entrySet().stream().allMatch(e -> this.skip.contains(e.getKey()) || bag.get(e.getKey()) >= e.getValue());
        return all ? Tick.DONE : Tick.done(JelloText.t("ai.gather.bagFull", "As much as your bag holds: build with it, then get the rest"));
    }

    private Tick build() {
        this.doing = "build";
        BuildJob build = new BuildJob(this.ai, this.spec, true);
        for (String id : this.skip) {
            build.mayLack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id)));
        }
        this.child = build;
        this.ai.message(null);
        return Tick.RUNNING;
    }

    private Tick run(LocalPlayer player, Job child) {
        Tick tick = child.tick();
        switch (tick.kind()) {
            case RUNNING -> {
                if (!(child instanceof BuildJob)) {
                    if (this.stalled(player, child)) {
                        this.tried.add(this.doing);
                        return this.ended(player, child);
                    }
                    if (this.ai.ticks() % 40 == 0) {
                        this.ai.message(this.note());
                    }
                }
                return tick;
            }
            case ASK -> {
                if (tick.ask() == AiStatus.SafetyStop.Reason.INVENTORY_FULL && !(child instanceof BuildJob)) {
                    this.bagFull = true;
                    return this.ended(player, child);
                }
                Predicate<ItemStack> tool = child.wantedTool();
                if (child instanceof GoalJob goal && tool != null && KnownChests.holding(player, tool, p -> false) == null && ++this.replans <= 3) {
                    goal.replan(); // it makes itself a new one
                    return Tick.RUNNING;
                }
                return tick;
            }
            case DONE, FAILED -> {
                if (!(child instanceof BuildJob build)) {
                    if (tick.reason() != null) {
                        this.ai.message(tick.reason());
                    }
                    return this.ended(player, child);
                }
                child.end();
                this.child = null;
                if (tick.kind() == Kind.DONE || !build.ranOut()) {
                    return tick;
                }
                this.idle = build.placed() == 0 ? this.idle + 1 : 0;
                if (this.idle >= IDLE_BUILDS) {
                    return tick;
                }
                this.stage = Stage.ROUND;
                return Tick.RUNNING;
            }
            default -> {
                return tick; // stopped, stuck, lava: the engine's
            }
        }
    }

    /** A chest trip, dig or craft is over: what brought nothing twice isn't tried again. */
    private Tick ended(LocalPlayer player, Job child) {
        child.end();
        this.child = null;
        if (this.doing.startsWith("look ")) {
            this.tried.add(this.doing);
            return Tick.RUNNING; // still in the first look
        }
        Map<String, Integer> now = BuildNeeds.counts(player, this.brings);
        boolean gained = now.entrySet().stream().anyMatch(e -> e.getValue() > this.before.getOrDefault(e.getKey(), 0));
        if (gained) {
            this.fails.remove(this.doing);
        } else if (this.fails.merge(this.doing, 1, Integer::sum) >= TRIES) {
            this.tried.add(this.doing);
        }
        this.stage = Stage.GATHER;
        return Tick.RUNNING;
    }

    // ---- what it can't get ------------------------------------------------------------------------------------

    private Tick ask(LocalPlayer player) {
        this.askedWith = this.lookedAt = BuildNeeds.counts(player, List.copyOf(this.missing.keySet()));
        return Tick.ask(AiStatus.SafetyStop.Reason.NO_MATERIALS);
    }

    /** Some of what is missing is in the bag now, and the player is done putting it there. */
    @Override
    boolean materialsBack() {
        Minecraft mc = Minecraft.getInstance();
        if (this.stage != Stage.ASK || mc.player == null || mc.gui.screen() != null) {
            return false;
        }
        Map<String, Integer> has = BuildNeeds.counts(mc.player, List.copyOf(this.missing.keySet()));
        boolean still = has.equals(this.lookedAt);
        this.lookedAt = has;
        return still && has.entrySet().stream().anyMatch(e -> e.getValue() > this.askedWith.getOrDefault(e.getKey(), 0));
    }

    @Override
    @Nullable String stopDetail() {
        if (this.child != null) {
            return this.child.stopDetail();
        }
        List<String> out = this.missing.entrySet().stream().limit(3).map(e -> e.getValue() + " " + NeedsPlan.name(e.getKey())).toList();
        return String.join(", ", out) + (this.missing.size() > 3 ? ", …" : "");
    }

    @Override
    List<AiChoice> materialChoices() {
        return List.of(AiChoice.RESUME, AiChoice.SKIP_THEM);
    }

    @Override
    boolean choose(AiChoice choice) {
        if (this.child != null) {
            return this.child.choose(choice);
        }
        if (choice == AiChoice.SKIP_THEM && this.stage == Stage.ASK) {
            this.skip.addAll(this.missing.keySet());
            this.missing = Map.of();
            this.stage = Stage.ROUND;
            return true;
        }
        return false;
    }

    /** Asked and told to go on: everything is looked at again, what failed before too. */
    @Override
    void resume() {
        this.lastMoved = this.ai.ticks(); // a pause is no stall
        if (this.child != null) {
            this.child.resume();
        } else if (this.stage == Stage.ASK) {
            this.tried.clear();
            this.fails.clear();
            this.stage = Stage.LOOK;
        }
    }

    // ---- what the engine asks: the step that runs answers -----------------------------------------------------

    @Override
    boolean protects(long pos) {
        return BuildNeeds.partOf(this.view, pos);
    }

    @Override
    void pause() {
        if (this.child != null) {
            this.child.pause();
        } else {
            super.pause();
        }
    }

    @Override
    void end() {
        if (this.child != null) {
            this.child.end();
            this.child = null;
        }
        super.end();
    }

    @Override
    void digAround() {
        if (this.child != null) {
            this.child.digAround();
        }
    }

    @Override
    @Nullable Predicate<ItemStack> wantedTool() {
        return this.child != null ? this.child.wantedTool() : null;
    }

    @Override
    List<AiChoice> stuckChoices() {
        return this.child != null ? this.child.stuckChoices() : List.of(AiChoice.RETRY, AiChoice.STOP);
    }

    @Override
    RouteView route() {
        return this.child != null ? this.child.route() : RouteView.NONE;
    }

    @Override
    @Nullable Trip trip() {
        return this.child != null ? this.child.trip() : null;
    }

    @Override
    boolean planning() {
        return this.child == null || this.child.planning();
    }

    @Override
    boolean canPause() {
        return this.child == null || this.child.canPause();
    }

    @Override
    boolean breaking() {
        return this.child != null && this.child.breaking();
    }

    @Override
    boolean stashNow() {
        return this.child != null && this.child.stashNow();
    }

    /** All the way: the next plan asks what is around. */
    @Override
    boolean usesKnown() {
        return !(this.child instanceof BuildJob);
    }

    @Override
    boolean usesSupplies() {
        return true;
    }

    @Override
    AiStatus.StepKind stepKind() {
        return this.child instanceof BuildJob b ? b.stepKind() : AiStatus.StepKind.NONE;
    }

    @Override
    int step() {
        return this.child instanceof BuildJob b ? b.step() : 0;
    }

    @Override
    int steps() {
        return this.child instanceof BuildJob b ? b.steps() : 0;
    }

    @Override
    AiStatus.@Nullable Building building() {
        return this.child != null ? this.child.building() : null;
    }

    @Override
    int etaTicks() {
        return this.child instanceof BuildJob ? this.child.etaTicks() : NO_ETA; // the way to one tree isn't the time left
    }

    @Override
    @Nullable Long goal() {
        return this.child != null ? this.child.goal() : null;
    }

    @Override
    double remaining() {
        return this.child != null ? this.child.remaining() : -1;
    }
}
