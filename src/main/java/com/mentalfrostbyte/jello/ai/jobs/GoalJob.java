package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * A goal (CR-B5-AI-GOAL, boards G1 and G2): works out its steps from the bag ({@link GoalPlan}), runs each as one or more
 * child jobs, and works the plan out again after every step, so what the bag covers is skipped and what was lost (a
 * death, a pickaxe worn out) is made again. Nothing waits for the player: problems are answered by
 * {@link JobSpec.Away}, and every one goes into the night's log.
 */
final class GoalJob extends Job {
    /** Log off counts down this long, so a player at the keyboard can stop it. */
    static final long LEAVE_MS = 10_000;
    /** A step that fails this often, after another way, gives up. */
    static final int FAILS = 3;
    /** Times a step may be worked out again with nothing done before the goal gives up on it. */
    static final int REPEATS = 3;

    private final JobSpec.Goal goal;
    private final GoalPlan.@Nullable Target target;
    private final List<AiStatus.GoalStep> done = new ArrayList<>();
    private final List<AiStatus.GoalLog> log = new ArrayList<>();
    private final Deque<Supplier<@Nullable Job>> parts = new ArrayDeque<>();
    private List<GoalPlan.Step> plan = List.of();
    private GoalPlan.@Nullable Step step;
    private @Nullable String stepLabel;
    private @Nullable String stepDetail;
    private String stepIcon = "minecraft:chest";
    private @Nullable Job child;
    private int delivered;
    private int lastBag = -1;
    private int fails;
    private int stucks;
    private int repeats;
    private GoalPlan.@Nullable Kind lastKind;
    /** The other way: nearest known blocks instead of a branch mine, or the other way round; a walk out first. */
    private boolean otherWay;
    private final long stopByMs;
    private long leaveAt = -1;
    private @Nullable String leaveWhy;
    private int deaths;
    private int ticks;
    private boolean saved;
    private @Nullable String gaveUp;
    /** The bag when the goal began: that much of each item is the player's, and never dropped as junk. */
    private Bag.@Nullable Had had;
    /** Full bags in a row with nothing in them to drop; the last safety stop was one. */
    private int fullBags;
    private boolean bagFull;

    // ---- the agent (CR-B5-AI-AGENT) ----
    /** The model that plans and drives the goal; null: the built-in planner ({@link GoalPlan}) runs it. */
    private @Nullable GoalAgent agent;
    private List<GoalAgent.PlanStep> agentPlan = List.of();
    private int agentCurrent;
    /** Answers in a row that went wrong (no answer, no action): three switch to the built-in plan or give up. */
    private int agentErrors;
    private long agentRetryAt;
    /** Actions in a row that failed. */
    private int actionFails;
    /** The running child as the agent named it ("mine blocks=[...] count=8"). */
    private @Nullable String childWhat;
    /** Why the agent started the running child, for its log line. */
    private @Nullable String childWhy;
    /** How many of the goal's item the bag had when the running child started. */
    private int childHaveBefore;
    /** Where the portal it came through is, for the way back. */
    private @Nullable String portalBack;
    /** Where it came out of the last portal: the way back for Go home. */
    private @Nullable BlockPos portalBackPos;
    /** Ended by the agent's finish: what the last part (going home) leads to. */
    private @Nullable String finishing;
    /** Modules the agent switched, and how they were before. */
    private final Map<String, Boolean> modulesBefore = new java.util.LinkedHashMap<>();
    static final int ACTION_FAILS = 8;

    GoalJob(JelloAiEngine ai, JobSpec.Goal goal) {
        this(ai, goal, goal.item().isEmpty() ? null : GoalPlan.target(goal.item()));
    }

    /** One dig of a build ({@link GatherJob}), with the tools it takes: {@code target} says where, and there is no night's log. */
    static GoalJob part(JelloAiEngine ai, JobSpec.Goal goal, GoalPlan.Target target) {
        GoalJob job = new GoalJob(ai, goal, target);
        job.saved = true;
        return job;
    }

    /** What it gets comes out of a furnace. */
    boolean smelts() {
        return this.target != null && this.target.smelted();
    }

    private GoalJob(JelloAiEngine ai, JobSpec.Goal goal, GoalPlan.@Nullable Target target) {
        super(ai, goal);
        this.goal = goal;
        this.target = target;
        this.stopByMs = stopBy(goal.away().stopBy(), System.currentTimeMillis());
        this.agent = goal.task() != null && GoalAgent.ready() ? new GoalAgent() : null;
        this.note(AiStatus.GoalLog.Kind.STEP, JelloText.t("ai.goal.log.start", "Started: {0}", goal.label()));
        GoalAgent.Preview before = this.agent != null ? GoalAgent.previewFor(goal) : null;
        if (before != null && this.agent != null) {
            // The plan the player saw on the card (board G4) is where it starts.
            this.agentPlan = before.steps();
            this.agent.counted(before);
            this.agent.heard("You planned this before the start; the player saw it. Now act on step 1.");
        }
    }

    JobSpec.Goal goalSpec() {
        return this.goal;
    }

    /** True while the model plans and drives it. */
    boolean agentRun() {
        return this.agent != null;
    }

    /** {@code module} is about to be switched by the agent: how it was goes back at the end. */
    void rememberModule(com.mentalfrostbyte.jello.module.Module module) {
        this.modulesBefore.putIfAbsent(module.getName(), module.isEnabled());
    }

    /** The next time the clock reads {@code time} after {@code now}; 0 for none. */
    static long stopBy(@Nullable LocalTime time, long now) {
        if (time == null) {
            return 0;
        }
        ZoneId zone = ZoneId.systemDefault();
        LocalDateTime start = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone);
        LocalDateTime at = start.toLocalDate().atTime(time);
        if (!at.isAfter(start)) {
            at = at.plusDays(1);
        }
        return at.atZone(zone).toInstant().toEpochMilli();
    }

    // ---- tick -------------------------------------------------------------------------------------------------

    @Override
    Tick tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || this.target == null && this.agent == null) {
            return this.target == null && this.agent == null
                    ? Tick.failed(JelloText.t("ai.goal.cantPlan", "Jello can't plan for that item")) : Tick.RUNNING;
        }
        this.ticks++;
        if (this.had == null) {
            this.had = new Bag.Had(player.getInventory());
        }
        if (this.back) {
            return Tick.done(JelloText.t("ai.goal.back", "You were back, so it didn't log off"));
        }
        if (this.leaveAt > 0) {
            this.ai.executor().stop();
            if (System.currentTimeMillis() >= this.leaveAt) {
                this.ai.logOffSoon();
                return Tick.done(this.leaveWhy);
            }
            return Tick.RUNNING;
        }
        if (this.gaveUp != null) {
            return Tick.failed(this.gaveUp);
        }
        String away = this.awayCheck(level, player);
        if (away != null) {
            this.leave(away, AiStatus.GoalLog.Kind.PROBLEM);
            return Tick.RUNNING;
        }
        if (this.ticks % 10 == 0) {
            this.track(player.getInventory());
        }
        if (this.agent != null && this.child == null && this.parts.isEmpty()) {
            if (this.finishing != null) {
                return Tick.done(this.finishing);
            }
            Tick t = this.agentTick(player);
            if (t != null) {
                return t;
            }
        }
        if (this.agent == null && this.child == null && this.parts.isEmpty() && !this.next(player)) {
            String gaveUp = this.gaveUp;
            return this.leaveAt > 0 ? Tick.RUNNING : gaveUp != null ? Tick.failed(gaveUp) : Tick.done(this.leaveWhy);
        }
        Job child = this.child;
        if (child == null) {
            Supplier<@Nullable Job> part = this.parts.poll();
            child = part == null ? null : part.get();
            if (child instanceof DigJob dig) {
                dig.had(this.had);
            }
            this.child = child;
            if (child == null) {
                // Nothing to do in that part (nothing to smelt): on to the next one.
                if (this.parts.isEmpty() && this.leaveAt <= 0) {
                    this.stepDone();
                }
                return Tick.RUNNING;
            }
        }
        Tick tick = child.tick();
        if (tick.kind() == Job.Kind.DONE || tick.kind() == Job.Kind.FAILED || tick.kind() == Job.Kind.STOPPED) {
            this.track(player.getInventory()); // while it is still known whose doing it was
            if (child instanceof StashJob) {
                this.had.lower(player.getInventory());
            }
        }
        return switch (tick.kind()) {
            case RUNNING -> Tick.RUNNING;
            case DONE -> {
                child.end();
                this.child = null;
                if (tick.reason() != null) {
                    this.note(AiStatus.GoalLog.Kind.NOTE, tick.reason());
                }
                if (this.agent != null) {
                    String said = child instanceof AgentSteps.Says s ? s.said() : null;
                    String label = this.stepLabel != null ? this.stepLabel : this.what(child);
                    String line = said;
                    if (line == null && !this.goal.item().isEmpty()) {
                        // What the bag gained, not only that the action ended (a mine can end with none found).
                        int have = this.have(player.getInventory());
                        int got = have - this.childHaveBefore;
                        String name = GoalPlan.itemName(this.goal.item());
                        if (got > 0) {
                            line = this.goal.count() > 0
                                    ? JelloText.t("ai.agent.log.gotOf", "Got {0} {1} ({2} of {3})", got, name, Math.min(have, this.goal.count()), this.goal.count())
                                    : JelloText.t("ai.agent.log.got", "Got {0} {1}", got, name);
                        } else if (this.childWhat != null && this.childWhat.startsWith("mine")) {
                            line = JelloText.t("ai.agent.log.noneFound", "{0}: none found this way", label);
                        }
                    }
                    this.note(AiStatus.GoalLog.Kind.STEP, line != null ? line
                            : JelloText.t("ai.agent.log.done", "{0}: done", label), this.childWhy);
                    this.childWhy = null;
                    this.agent.heard(this.what(child) + ": done" + (said != null ? ": " + said : tick.reason() != null ? ": " + tick.reason() : "")
                            + ". Bag now: " + GoalSight.bag(player.getInventory()));
                    this.actionFails = 0;
                    this.childWhat = null;
                }
                if (this.parts.isEmpty()) {
                    this.stepDone();
                }
                yield Tick.RUNNING;
            }
            case FAILED, STOPPED -> {
                child.end();
                this.child = null;
                yield this.failed(tick.reason());
            }
            case STUCK -> {
                this.stucks++;
                yield tick;
            }
            default -> tick;
        };
    }

    /** Why it has to leave now (stop-by time, a player), or null. */
    private @Nullable String awayCheck(ClientLevel level, LocalPlayer player) {
        if (this.stopByMs > 0 && System.currentTimeMillis() >= this.stopByMs) {
            return JelloText.t("ai.goal.log.stopBy", "It's {0}: stopping where it is",
                    java.util.Objects.requireNonNull(this.goal.away().stopBy()).toString());
        }
        if (!this.goal.away().leaveForPlayers()) {
            return null;
        }
        DamageSource hurt = player.hurtTime > 0 ? player.getLastDamageSource() : null;
        if (hurt != null && hurt.getEntity() instanceof Player other && other != player) {
            return JelloText.t("ai.goal.log.hurtBy", "{0} hurt it: logging off", other.getGameProfile().name());
        }
        double range = JobSpec.Away.PLAYER_RANGE;
        for (Player other : level.players()) {
            if (other != player && !other.isSpectator() && other.distanceToSqr(player) < range * range) {
                return JelloText.t("ai.goal.log.player", "{0} came close: logging off", other.getGameProfile().name());
            }
        }
        return null;
    }

    /** Works the plan out again and sets up the next step's parts; false when nothing is left (or it is leaving). */
    private boolean next(LocalPlayer player) {
        GoalPlan.Target t = java.util.Objects.requireNonNull(this.target);
        Inventory inventory = player.getInventory();
        int left = Math.max(0, this.goal.count() - this.have(inventory));
        // All of it delivered: nothing left to put away.
        JobSpec.Place chest = left > 0 || Workbench.count(inventory, this.goal.item()) > 0 ? this.goal.chest() : null;
        this.plan = GoalPlan.plan(t, left, bag(inventory, this.ai.settings().toolFloor()), chest != null ? chest.name() : null,
                this.goal.away().whenDone());
        // Home was the last step, and it has been there (a walk that failed clears lastKind).
        boolean home = this.lastKind == GoalPlan.Kind.GO_HOME && !this.plan.isEmpty() && this.plan.get(0).kind() == GoalPlan.Kind.GO_HOME;
        if (this.plan.isEmpty() || home) {
            this.step = null;
            this.leaveWhy = JelloText.t("ai.goal.done", "Done: {0} {1}", this.have(inventory), GoalPlan.itemName(t.item()));
            return false;
        }
        GoalPlan.Step step = this.plan.get(0);
        if (step.kind() == this.lastKind && step.kind() != GoalPlan.Kind.MAIN && ++this.repeats > REPEATS) {
            return this.giveUp(JelloText.t("ai.goal.log.noHeadway", "{0} doesn't get anywhere", step.label()));
        }
        if (step.kind() != this.lastKind) {
            this.repeats = 0;
        }
        if (this.fromChest(step, t, player)) {
            return true;
        }
        this.lastKind = step.kind();
        this.step = step;
        this.stepLabel = step.label();
        this.stepDetail = GoalPlan.detail(step, t, this.goal.chest());
        this.stepIcon = GoalPlan.icon(step, t);
        this.note(AiStatus.GoalLog.Kind.STEP, step.label());
        this.queue(step, t, player);
        return true;
    }

    /** How often a step was looked for in a chest, by "x y z KIND": {@link #LOOKS} at most, or a chest that won't open keeps it there. */
    private final Map<String, Integer> looked = new HashMap<>();
    private static final int LOOKS = 3;

    /**
     * What {@code step} would go and get may lie in a chest it knows: that first. A usable
     * pickaxe better than the bag's comes before all of it. Never the goal's own item: that is to be mined.
     */
    private boolean fromChest(GoalPlan.Step step, GoalPlan.Target t, LocalPlayer player) {
        int floor = this.ai.settings().toolFloor();
        int tier = bag(player.getInventory(), floor).pickTier();
        boolean makesPick = step.kind().ordinal() < GoalPlan.Kind.MAIN.ordinal() && tier < t.tier();
        Predicate<ItemStack> pick = s -> ToolPicker.pickaxeTier(s) >= t.tier() && ToolPicker.usable(s, floor);
        if (makesPick && this.fetch("PICKAXE", pick, 1, player)) {
            return true;
        }
        List<String> ids = GoalPlan.fromChest(step.kind());
        Predicate<ItemStack> want = step.kind() == GoalPlan.Kind.FOOD ? s -> ToolPicker.eatable(s) && !GoalPlan.RAW_MEAT.contains(Bag.id(s))
                : s -> ids.contains(Bag.id(s)) && !Bag.id(s).equals(t.item()) && !Bag.id(s).equals(t.mined());
        return step.count() > 0 && this.fetch(step.kind().name(), want, step.count(), player);
    }

    private boolean fetch(String what, Predicate<ItemStack> want, int count, LocalPlayer player) {
        ContainerCache.Entry chest = KnownChests.holding(player, want, p -> this.looked.getOrDefault(GoalSight.xyz(p) + " " + what, 0) >= LOOKS);
        if (chest == null) {
            return false;
        }
        this.looked.merge(GoalSight.xyz(chest.pos()) + " " + what, 1, Integer::sum);
        List<String> ids = chest.items().stream().filter(want).map(Bag::id).distinct().toList();
        JobSpec.Place place = KnownChests.place(chest);
        JobSpec.Stash take = new JobSpec.Stash(place, place.name(), true, ids, count);
        this.stepLabel = AiWords.jobName(take);
        this.stepDetail = JelloText.t("ai.goal.detail.chest", "A chest it knows, at {0}", GoalSight.xyz(chest.pos()));
        this.stepIcon = "minecraft:chest";
        this.step = null;
        this.note(AiStatus.GoalLog.Kind.STEP, this.stepLabel);
        this.parts.add(() -> new StashJob(this.ai, take, true));
        return true;
    }

    private void queue(GoalPlan.Step step, GoalPlan.Target t, LocalPlayer player) {
        JobSpec.Place chest = this.goal.chest();
        switch (step.kind()) {
            case WOOD -> this.dig(GoalPlan.LOGS, step.count() + 1, false, Integer.MIN_VALUE, step.label());
            case WOOD_TOOLS, STONE_TOOLS, TORCHES -> this.craft(step.make());
            case STONE -> this.dig(List.of("minecraft:stone", "minecraft:deepslate"), step.count(), false, Integer.MIN_VALUE, step.label());
            case COAL -> this.dig(ores("coal"), step.count(), false, 48, step.label());
            case IRON -> this.dig(ores("iron"), step.count(), false, 16, step.label());
            case FOOD -> {
                if (step.count() > 0) {
                    this.parts.add(() -> new GoalSteps.HuntStep(this.ai, this.spec, step.count()));
                }
                this.parts.add(() -> this.smelter(GoalPlan.RAW_MEAT, Integer.MAX_VALUE));
            }
            case IRON_TOOLS -> {
                this.parts.add(() -> this.smelter(List.of("minecraft:raw_iron"), step.count()));
                this.craft(step.make());
            }
            case FIRST_DIAMONDS -> {
                if (step.count() > 0) {
                    this.dig(ores("diamond"), step.count(), false, -58, step.label());
                }
                this.craft(step.make());
            }
            case MAIN -> this.dig(t.blocks(), step.count(), t.branch(), t.y(), step.label());
            case SMELT -> this.parts.add(() -> this.smelter(List.of(t.mined()), step.count()));
            case STASH -> {
                if (chest != null) {
                    // By name first: putting everything away keeps blocks, food and tools, which may be what was asked for.
                    this.parts.add(() -> this.ai.goalChild(new JobSpec.Stash(chest, chest.name(), false, List.of(this.goal.item()), 0)));
                    this.parts.add(() -> this.ai.goalChild(new JobSpec.Stash(chest, chest.name())));
                }
            }
            case GO_HOME -> {
                BlockPos home = this.ai.homeHere();
                if (home != null && this.ai.dimension() != null) {
                    this.parts.add(() -> this.ai.goalChild(JobSpec.GoTo.near(home, java.util.Objects.requireNonNull(this.ai.dimension()),
                            JelloText.t("ai.home", "Home"))));
                }
            }
            case LOG_OFF -> {
                Inventory inventory = player.getInventory();
                this.leave(JelloText.t("ai.goal.done", "Done: {0} {1}", this.have(inventory), GoalPlan.itemName(t.item())),
                        AiStatus.GoalLog.Kind.STEP);
            }
        }
    }

    private static List<String> ores(String ore) {
        return List.of("minecraft:" + ore + "_ore", "minecraft:deepslate_" + ore + "_ore");
    }

    /** A mine job for the step: a branch mine or the nearest known blocks, and the other one the second time. */
    private void dig(List<String> blocks, int count, boolean branch, int y, String label) {
        boolean asBranch = branch != this.otherWay && y != Integer.MIN_VALUE;
        if (this.otherWay && this.fails >= 2) {
            // Nothing near: walk out a way first.
            this.parts.add(() -> this.ai.goalChild(new JobSpec.Explore(null, 160, "")));
        }
        JobSpec.Mine mine = new JobSpec.Mine(blocks, count, asBranch ? JobSpec.Pattern.BRANCH : JobSpec.Pattern.NEAREST_KNOWN,
                asBranch ? y : Integer.MIN_VALUE, 3, 32, 1, 2, null, false, this.rules(), label);
        this.parts.add(() -> this.ai.goalChild(mine));
    }

    private void craft(Map<String, Integer> make) {
        if (!make.isEmpty()) {
            this.parts.add(() -> new GoalSteps.CraftStep(this.ai, this.spec, make));
        }
    }

    /** A furnace step for what the bag holds of {@code inputs} (at most {@code max} of each), or none. */
    private @Nullable Job smelter(List<String> inputs, int max) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        Map<String, Integer> counts = Bag.counts(player.getInventory());
        List<Workbench.Smelt> loads = new ArrayList<>();
        for (String id : inputs) {
            int n = Math.min(max, counts.getOrDefault(id, 0));
            if (n > 0) {
                loads.add(new Workbench.Smelt(id, n));
            }
        }
        return loads.isEmpty() ? null : new GoalSteps.SmeltStep(this.ai, this.spec, loads);
    }

    /** The player's mining rules, with the goal's chest for a full bag and nothing it needs counted as junk. */
    MineRules rules() {
        MineRules base = this.ai.settings().mineRules();
        JobSpec.Place chest = this.goal.chest();
        GoalPlan.Target t = this.target;
        String item = this.goal.item();
        List<String> junk = base.junk().stream().filter(id -> !id.equals(item) && (t == null || !id.equals(t.mined()))).toList();
        return new MineRules(chest != null ? MineRules.FullRule.STASH : MineRules.FullRule.DROP_JUNK, base.slotsLeft(), chest,
                junk, base.fortune(), base.silkTouch(), true, base.toolFloor(), false, true, true, base.eatBelow(),
                MineRules.WhenDone.STAY);
    }

    /** Of the player's mining junk, what came since the goal began; null for any other item, which may all be dropped. */
    @Nullable Map<Integer, Integer> ownJunk(Inventory inventory, String item) {
        return this.had == null || !this.ai.settings().mineRules().junk().contains(item) ? null : this.had.since(inventory);
    }

    private void stepDone() {
        String label = this.stepLabel;
        if (label != null) {
            this.done.add(new AiStatus.GoalStep(label, AiStatus.GoalStep.State.DONE, this.stepDetail, this.stepIcon));
        }
        this.step = null;
        this.stepLabel = null;
        this.fullBags = 0;
        this.fails = 0;
        this.stucks = 0;
        this.otherWay = false;
    }

    /** A part failed: the other way, then once more from the bag, then {@link JobSpec.Away#stuckLogOff}. */
    private Tick failed(@Nullable String reason) {
        String why = reason != null ? reason : JelloText.t("ai.goal.failedStep", "{0} failed", this.stepLabel != null ? this.stepLabel : "");
        this.note(AiStatus.GoalLog.Kind.PROBLEM, why);
        this.parts.clear();
        if (this.agent != null) {
            // The agent hears of it and decides; only a long run of failures ends the goal.
            this.agent.heard((this.childWhat != null ? this.childWhat : "the last action") + ": FAILED: " + why);
            this.childWhat = null;
            this.childWhy = null;
            if (++this.actionFails >= ACTION_FAILS) {
                this.giveUp(JelloText.t("ai.agent.manyFails", "{0} actions in a row failed", ACTION_FAILS));
                String gaveUp = this.gaveUp;
                return this.leaveAt > 0 || gaveUp == null ? Tick.RUNNING : Tick.failed(gaveUp);
            }
            return Tick.RUNNING;
        }
        if (++this.fails >= FAILS) {
            this.giveUp(why);
            return this.leaveAt > 0 ? Tick.RUNNING : Tick.failed(why);
        }
        this.otherWay = !this.otherWay || this.fails >= 2;
        this.note(AiStatus.GoalLog.Kind.NOTE, JelloText.t("ai.goal.log.otherWay", "Trying another way"));
        // Worked out again from the bag: a craft that was short of something gets that first.
        this.step = null;
        this.lastKind = null;
        return Tick.RUNNING;
    }

    private boolean giveUp(String why) {
        if (this.goal.away().stuckLogOff()) {
            this.leave(JelloText.t("ai.goal.log.gaveUp", "{0}: logging off", why), AiStatus.GoalLog.Kind.PROBLEM);
        } else {
            this.gaveUp = why;
        }
        return false;
    }

    /** Starts the 10 s log off countdown. */
    private void leave(String why, AiStatus.GoalLog.Kind kind) {
        if (this.leaveAt > 0) {
            return;
        }
        if (this.child != null) {
            this.child.end();
            this.child = null;
        }
        this.parts.clear();
        this.leaveWhy = why;
        this.leaveAt = System.currentTimeMillis() + LEAVE_MS;
        this.note(kind, why);
        this.ai.executor().stop();
    }

    // ---- the agent ---------------------------------------------------------------------------------------------

    /** Asks the agent, or acts on its answer. Null when a part was queued: the tick goes on to run it. */
    private @Nullable Tick agentTick(LocalPlayer player) {
        GoalAgent agent = java.util.Objects.requireNonNull(this.agent);
        if (agent.waiting()) {
            GoalAgent.Decision d = agent.poll();
            if (d == null) {
                this.ai.executor().stop();
                return Tick.RUNNING;
            }
            return this.apply(d, player);
        }
        if (System.currentTimeMillis() < this.agentRetryAt) {
            return Tick.RUNNING;
        }
        if (agent.calls() >= GoalAgent.MAX_CALLS) {
            return this.agentEnd(JelloText.t("ai.agent.maxCalls", "Asked the model {0} times", GoalAgent.MAX_CALLS));
        }
        if (!GoalAgent.ready()) {
            return this.agentFallback(JelloText.t("ai.agent.unavailable", "The model can't be asked now (Tell Jello's key or spending cap)"));
        }
        agent.ask(GoalSight.sight(this.goal, this.have(player.getInventory()), this.agentPlan, this.agentCurrent,
                agent.history(), agent.calls(), this.portalBack));
        this.ai.executor().stop();
        return Tick.RUNNING;
    }

    private @Nullable Tick apply(GoalAgent.Decision d, LocalPlayer player) {
        GoalAgent agent = java.util.Objects.requireNonNull(this.agent);
        if (d.plan() != null && !d.plan().isEmpty()) {
            this.agentPlan = List.copyOf(d.plan());
        }
        if (d.current() >= 0 && !this.agentPlan.isEmpty()) {
            this.agentCurrent = Math.min(d.current(), this.agentPlan.size() - 1);
        }
        if (d.error() != null || d.action() == null) {
            String error = d.error() != null ? d.error() : JelloText.t("ai.agent.noAction", "The model gave no action");
            this.note(AiStatus.GoalLog.Kind.PROBLEM, error);
            agent.heard("(your last answer had no usable action: " + error + "; call exactly one action tool)");
            if (++this.agentErrors >= 3) {
                return this.agentFallback(error);
            }
            this.agentRetryAt = System.currentTimeMillis() + 5_000L * this.agentErrors;
            return Tick.RUNNING;
        }
        this.agentErrors = 0;
        String action = d.action();
        GoalActs.Act act = GoalActs.act(this, this.ai, action, d.input(), player);
        String why = d.why();
        switch (act) {
            case GoalActs.Now now -> {
                agent.heard(action + GoalActs.args(d.input()) + " -> " + now.result());
                if (action.equals("set_module")) {
                    this.note(AiStatus.GoalLog.Kind.NOTE, now.result(), why);
                }
                return Tick.RUNNING;
            }
            case GoalActs.Run run -> {
                this.childWhy = why != null && !why.isBlank() ? GoalAgent.clip(why, 160) : null;
                this.childHaveBefore = this.have(player.getInventory());
                this.childWhat = run.what();
                GoalAgent.PlanStep now = this.agentPlan.isEmpty() ? null : this.agentPlan.get(this.agentCurrent);
                this.stepLabel = now != null ? now.label() : action;
                this.stepDetail = now != null ? now.detail() : null;
                this.stepIcon = now != null ? GoalAgent.icon(now, this.goal.item()) : "minecraft:chest";
                Job job = run.job();
                this.parts.add(() -> job);
                return null;
            }
            case GoalActs.End end -> {
                this.note(end.done() ? AiStatus.GoalLog.Kind.STEP : AiStatus.GoalLog.Kind.PROBLEM, end.text(), why);
                if (!end.done()) {
                    return this.agentEnd(end.text());
                }
                this.agentCurrent = Math.max(0, this.agentPlan.size() - 1);
                return switch (this.goal.away().whenDone()) {
                    case LOG_OFF -> {
                        this.leave(end.text(), AiStatus.GoalLog.Kind.STEP);
                        yield Tick.RUNNING;
                    }
                    case GO_HOME -> {
                        BlockPos home = this.ai.homeHere();
                        if (home == null && this.ai.dimension() != null) {
                            com.mentalfrostbyte.jello.waypoint.Waypoint far = JelloAiEngine.homeAnywhere(this.ai.dimension());
                            if (far != null && !far.dim().equals(this.ai.dimension())) {
                                // Home is in another dimension: back through the portal it came by (or the nearest), then home.
                                this.finishing = end.text();
                                this.note(AiStatus.GoalLog.Kind.NOTE, JelloText.t("ai.agent.homeAway",
                                        "Home is in the {0}: going back through the portal first", GoalSight.dim(far.dim().identifier().getPath())));
                                BlockPos portal = this.portalBackPos;
                                this.parts.add(() -> new AgentSteps.PortalStep(this.ai, this.spec, portal));
                                this.parts.add(() -> {
                                    BlockPos there = this.ai.homeHere();
                                    var dim = this.ai.dimension();
                                    return there == null || dim == null ? null
                                            : this.ai.goalChild(JobSpec.GoTo.near(there, dim, JelloText.t("ai.home", "Home")));
                                });
                                yield null;
                            }
                        }
                        if (home == null || this.ai.dimension() == null) {
                            yield Tick.done(end.text());
                        }
                        this.finishing = end.text();
                        this.parts.add(() -> this.ai.goalChild(JobSpec.GoTo.near(home, java.util.Objects.requireNonNull(this.ai.dimension()),
                                JelloText.t("ai.home", "Home"))));
                        yield null;
                    }
                    case STAY -> Tick.done(end.text());
                };
            }
        }
    }

    /** Gives up as {@link JobSpec.Away#stuckLogOff} says. */
    private Tick agentEnd(String why) {
        this.giveUp(why);
        String gaveUp = this.gaveUp;
        return this.leaveAt > 0 || gaveUp == null ? Tick.RUNNING : Tick.failed(gaveUp);
    }

    /** The model can't be asked: the built-in plan takes over for an item it knows, else the goal ends. */
    private Tick agentFallback(String why) {
        if (this.target != null) {
            this.note(AiStatus.GoalLog.Kind.PROBLEM, JelloText.t("ai.agent.fallback", "{0}: Jello's own plan takes over", why));
            if (this.agent != null) {
                this.agent.cancel();
            }
            this.agent = null;
            this.restoreModules();
            this.stepLabel = null;
            return Tick.RUNNING;
        }
        return this.agentEnd(why);
    }

    private String what(Job child) {
        return this.childWhat != null ? this.childWhat : child.getClass().getSimpleName();
    }

    /** The dimension changed under the goal (a portal): the agent hears where it is now. */
    void crossed(LocalPlayer player, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> from) {
        String to = GoalSight.dim(player.level().dimension().identifier().getPath());
        this.portalBackPos = player.blockPosition();
        this.portalBack = JelloText.t("ai.agent.portalBack", "came into the {0} through the portal at {1}; use_portal there to go back to the {2}",
                to, GoalSight.xyz(player.blockPosition()), GoalSight.dim(from.identifier().getPath()));
        this.note(AiStatus.GoalLog.Kind.STEP, JelloText.t("ai.agent.inDimension", "In the {0} at {1}", to, GoalSight.xyz(player.blockPosition())));
        Job child = this.child;
        if (child instanceof AgentSteps.PortalStep portal) {
            portal.crossed(player);
            return;
        }
        if (child != null) {
            child.end();
            this.child = null;
        }
        this.parts.clear();
        if (this.agent != null) {
            this.agent.heard("Changed dimension: now in the " + to + " at " + GoalSight.xyz(player.blockPosition()));
            this.childWhat = null;
        }
    }

    private void restoreModules() {
        if (com.mentalfrostbyte.Client.getInstance().moduleManager == null) {
            return;
        }
        for (Map.Entry<String, Boolean> e : this.modulesBefore.entrySet()) {
            com.mentalfrostbyte.jello.module.Module m = com.mentalfrostbyte.Client.getInstance().moduleManager.getModuleByName(e.getKey());
            if (m != null && m.isEnabled() != e.getValue()) {
                m.setEnabled(e.getValue());
            }
        }
        this.modulesBefore.clear();
    }

    private AiStatus.GoalRun agentRunView(int have) {
        GoalAgent agent = java.util.Objects.requireNonNull(this.agent);
        List<AiStatus.GoalStep> steps = new ArrayList<>();
        for (int i = 0; i < this.agentPlan.size(); i++) {
            GoalAgent.PlanStep s = this.agentPlan.get(i);
            AiStatus.GoalStep.State state = i < this.agentCurrent ? AiStatus.GoalStep.State.DONE
                    : i == this.agentCurrent ? AiStatus.GoalStep.State.NOW : AiStatus.GoalStep.State.NEXT;
            String detail = s.detail();
            if (i == this.agentCurrent) {
                String live = this.detail();
                if (live != null) {
                    detail = live;
                } else if (agent.waiting()) {
                    detail = JelloText.t("ai.agent.thinking", "Asking {0} what to do next", agent.model().isEmpty() ? "the model" : agent.model());
                }
            }
            steps.add(new AiStatus.GoalStep(s.label(), state, detail, GoalAgent.icon(s, this.goal.item())));
        }
        long leaving = this.leaveAt > 0 ? Math.max(0, this.leaveAt - System.currentTimeMillis()) : -1;
        return new AiStatus.GoalRun(this.goal.item(), this.goal.count() > 0 ? Math.min(have, this.goal.count()) : have,
                this.goal.count(), steps, this.agentPlan.isEmpty() ? -1 : this.agentCurrent, this.log,
                this.goal.away().whenDone(), this.stopByMs, leaving, this.deaths, agent.planner());
    }

    // ---- the bag and the count ---------------------------------------------------------------------------------

    /** How many of the goal item it has: in the bag, and what went into the chest. */
    int have(Inventory inventory) {
        return Workbench.count(inventory, this.goal.item()) + this.delivered;
    }

    /** Counts what left the bag for the chest: a stash trip in a dig, or the last step. */
    private void track(Inventory inventory) {
        int now = Workbench.count(inventory, this.goal.item());
        Job child = this.child;
        if (this.lastBag >= 0 && now < this.lastBag && (child instanceof DigJob || child instanceof StashJob)) {
            this.delivered += this.lastBag - now;
            this.note(AiStatus.GoalLog.Kind.NOTE, JelloText.t("ai.goal.log.stashed", "Put {0} {1} in the chest",
                    this.lastBag - now, GoalPlan.itemName(this.goal.item())));
        }
        this.lastBag = now;
    }

    static GoalPlan.Bag bag(Inventory inventory, int toolFloor) {
        return GoalPlan.bag(inventory, toolFloor);
    }

    // ---- what happens to it ------------------------------------------------------------------------------------

    /** It died and is back: goes for its things, then works the plan out from what it has. */
    void died(@Nullable GlobalPos where) {
        this.deaths++;
        if (this.child != null) {
            this.child.end();
            this.child = null;
        }
        this.parts.clear();
        this.lastBag = -1;
        this.step = null;
        this.lastKind = null;
        BlockPos at = where != null ? where.pos() : null;
        if (this.agent != null) {
            this.childWhat = null;
            this.agent.heard("DIED" + (at != null ? " at " + GoalSight.xyz(at) : "") + (where != null && this.goal.away().recover()
                    ? "; respawned, and Jello goes back for the things first" : "; respawned"));
        }
        this.note(AiStatus.GoalLog.Kind.DEATH, at != null
                ? JelloText.t("ai.goal.log.died", "Died at {0}, {1}, {2}", at.getX(), at.getY(), at.getZ())
                : JelloText.t("ai.goal.log.diedSomewhere", "Died"));
        if (where != null && this.goal.away().recover()) {
            this.stepLabel = JelloText.t("ai.goal.step.recover", "Go back for its things");
            this.stepDetail = at != null ? JelloText.t("ai.goal.detail.recover", "Where it died: {0} {1} {2}", at.getX(), at.getY(), at.getZ()) : null;
            this.stepIcon = "minecraft:chest";
            this.parts.add(() -> new GoalSteps.RecoverStep(this.ai, this.spec, where));
        }
    }

    /** A safety stop with nobody to answer: what it answers, and a line in the log. Null: work the plan out again. */
    @Nullable AiChoice safetyAnswer(AiStatus.SafetyStop.Reason reason) {
        this.bagFull = reason == AiStatus.SafetyStop.Reason.INVENTORY_FULL;
        if (this.agent != null) {
            this.agent.heard("Safety stop: " + reason.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')
                    + (reason == AiStatus.SafetyStop.Reason.INVENTORY_FULL || reason == AiStatus.SafetyStop.Reason.TOOL_WORN
                    || reason == AiStatus.SafetyStop.Reason.NO_TOOL
                    || reason == AiStatus.SafetyStop.Reason.NO_FOOD ? "; the action stopped, decide what to do" : "; Jello handled it"));
        }
        this.note(AiStatus.GoalLog.Kind.PROBLEM, switch (reason) {
            case LAVA -> JelloText.t("ai.goal.log.lava", "Lava ahead: sealed it and went on");
            case INVENTORY_FULL -> JelloText.t("ai.goal.log.full", "Bag full");
            case TOOL_WORN -> JelloText.t("ai.goal.log.worn", "Pickaxe worn out: making another");
            case NO_TOOL -> JelloText.t("ai.goal.log.noTool", "No pickaxe left: making one");
            case NO_FOOD -> JelloText.t("ai.goal.log.noFood", "Out of food: getting some");
            case LOW_HEALTH -> JelloText.t("ai.goal.log.lowHealth", "Low health: waited to heal");
            default -> JelloText.t("ai.goal.log.safety", "Stopped for safety, then went on");
        });
        return switch (reason) {
            case LAVA -> AiChoice.SEAL_AND_GO;
            case TOOL_WORN, NO_TOOL, NO_FOOD, INVENTORY_FULL -> null;
            default -> AiChoice.RESUME;
        };
    }

    /** {@link #safetyAnswer} said to work the plan out again: the step it was on ends. */
    void replan() {
        if (this.child != null) {
            this.child.end();
            this.child = null;
        }
        this.parts.clear();
        this.step = null;
        this.lastKind = null;
        LocalPlayer player = Minecraft.getInstance().player;
        if (this.agent != null) {
            // The agent decides what to drop or where to take it.
            this.childWhat = null;
            return;
        }
        // A full bag with no chest to empty it in: the junk goes, then the bag is looked at again.
        if (player != null && this.had != null && Bag.SLOTS - Bag.used(player.getInventory()) <= 1
                && this.ai.dropJunk(player, this.rules().junk(), this.had) > 0) {
            this.note(AiStatus.GoalLog.Kind.NOTE, JelloText.t("ai.goal.log.dropJunk", "Dropped junk to make room"));
            this.fullBags = 0;
        } else if (this.bagFull && ++this.fullBags >= 2) {
            this.giveUp(JelloText.t("ai.goal.log.fullKept", "The bag is full, and nothing in it is the goal's own junk"));
        }
    }

    void note(AiStatus.GoalLog.Kind kind, String text) {
        this.note(kind, text, null);
    }

    void note(AiStatus.GoalLog.Kind kind, String text, @Nullable String why) {
        AiStatus.GoalLog last = this.log.isEmpty() ? null : this.log.get(this.log.size() - 1);
        if (last != null && last.text().equals(text) && System.currentTimeMillis() - last.atMs() < 60_000) {
            return;
        }
        this.log.add(new AiStatus.GoalLog(System.currentTimeMillis(), kind, text, why));
        if (this.log.size() > AiStatus.GoalRun.LOG_MAX) {
            this.log.remove(0);
        }
    }

    AiStatus.GoalRun run() {
        LocalPlayer player = Minecraft.getInstance().player;
        int have = player != null ? this.have(player.getInventory()) : this.delivered;
        if (this.agent != null) {
            return this.agentRunView(have);
        }
        List<AiStatus.GoalStep> steps = new ArrayList<>(this.done);
        int current = -1;
        int from = 0;
        if (this.stepLabel != null) {
            current = steps.size();
            String live = this.detail();
            steps.add(new AiStatus.GoalStep(this.stepLabel, AiStatus.GoalStep.State.NOW, live != null ? live : this.stepDetail, this.stepIcon));
            from = this.step != null && !this.plan.isEmpty() && this.plan.get(0) == this.step ? 1 : 0;
        }
        for (int i = from; i < this.plan.size(); i++) {
            GoalPlan.Step next = this.plan.get(i);
            GoalPlan.Target t = java.util.Objects.requireNonNull(this.target);
            steps.add(new AiStatus.GoalStep(next.label(), AiStatus.GoalStep.State.NEXT, GoalPlan.detail(next, t, this.goal.chest()),
                    GoalPlan.icon(next, t)));
        }
        long leaving = this.leaveAt > 0 ? Math.max(0, this.leaveAt - System.currentTimeMillis()) : -1;
        return new AiStatus.GoalRun(this.goal.item(), Math.min(have, this.goal.count()), this.goal.count(), steps, current,
                this.log, this.goal.away().whenDone(), this.stopByMs, leaving, this.deaths);
    }

    private @Nullable String detail() {
        Job child = this.child;
        if (this.leaveAt > 0) {
            return JelloText.t("ai.goal.leavingIn", "Logging off in {0} s",
                    Math.max(0, (this.leaveAt - System.currentTimeMillis() + 999) / 1000));
        }
        if (child instanceof GoalSteps.CraftStep craft) {
            return craft.detail();
        }
        if (child instanceof GoalSteps.StationJob station) {
            return station.detail;
        }
        return null;
    }

    List<AiStatus.GoalLog> log() {
        return this.log;
    }

    boolean leaving() {
        return this.leaveAt > 0;
    }

    /** Stops counting down: the player is at the keyboard. */
    void stayOn() {
        if (this.leaveAt > 0) {
            this.leaveAt = -1;
            this.note(AiStatus.GoalLog.Kind.NOTE, JelloText.t("ai.goal.log.stayed", "Log off cancelled"));
        }
    }

    // ---- what the engine asks of the running job --------------------------------------------------------------

    @Override
    boolean unattended() {
        return true;
    }

    @Override
    AiStatus.GoalRun goalRun() {
        return this.run();
    }

    @Override
    @Nullable AiChoice autoAnswer() {
        return AiChoice.RETRY;
    }

    @Override
    String autoAnswerWhy() {
        return JelloText.t("ai.goal.autoRetry", "Stuck for 30 s, so it tries again");
    }

    @Override
    boolean choose(AiChoice choice) {
        if (choice == AiChoice.RETRY && this.stucks >= 2) {
            // Stuck again and again: the other way.
            if (this.child != null) {
                this.child.end();
                this.child = null;
            }
            this.failed(JelloText.t("ai.goal.log.stuck", "Stuck on {0}", this.stepLabel != null ? this.stepLabel : ""));
            this.stucks = 0;
            return true;
        }
        Job child = this.child;
        return child != null && child.choose(choice);
    }

    @Override
    List<AiChoice> stuckChoices() {
        Job child = this.child;
        return child != null ? child.stuckChoices() : List.of(AiChoice.RETRY, AiChoice.STOP);
    }

    @Override
    RouteView route() {
        Job child = this.child;
        return child != null ? child.route() : RouteView.NONE;
    }

    @Override
    boolean planning() {
        if (this.agent != null) {
            return this.agent.waiting() && this.agentPlan.isEmpty();
        }
        Job child = this.child;
        return child != null && child.planning() && this.done.isEmpty() && this.ticks < 100;
    }

    @Override
    @Nullable Trip trip() {
        Job child = this.child;
        return child != null ? child.trip() : null;
    }

    @Override
    AiStatus.StepKind stepKind() {
        return AiStatus.StepKind.GOAL;
    }

    @Override
    int step() {
        if (this.agent != null) {
            return this.agentPlan.isEmpty() ? 0 : Math.min(this.agentPlan.size(), this.agentCurrent + 1);
        }
        return this.done.size() + (this.stepLabel != null ? 1 : 0);
    }

    @Override
    int steps() {
        if (this.agent != null) {
            return this.agentPlan.size();
        }
        boolean current = this.stepLabel != null && this.step != null && !this.plan.isEmpty() && this.plan.get(0) == this.step;
        return this.done.size() + this.plan.size() + (this.stepLabel != null && !current ? 1 : 0);
    }

    @Override
    AiStatus.@Nullable Mining mining() {
        Job child = this.child;
        return child != null ? child.mining() : null;
    }

    @Override
    Map<String, Integer> loot() {
        LocalPlayer player = Minecraft.getInstance().player;
        int have = player != null ? this.have(player.getInventory()) : this.delivered;
        return Map.of(this.goal.item(), have);
    }

    @Override
    boolean usesKnown() {
        Job child = this.child;
        return child != null && child.usesKnown();
    }

    @Override
    boolean usesSupplies() {
        return true;
    }

    @Override
    @Nullable Long goal() {
        Job child = this.child;
        return child != null ? child.goal() : null;
    }

    @Override
    boolean canPause() {
        Job child = this.child;
        return child == null || child.canPause();
    }

    @Override
    void pause() {
        if (this.leaveAt > 0) {
            // Paused while counting down: somebody is at the keyboard, so it stays on.
            this.leaveAt = -1;
            this.back = true;
            this.note(AiStatus.GoalLog.Kind.NOTE, JelloText.t("ai.goal.log.stayed", "Log off cancelled"));
        }
        Job child = this.child;
        if (child != null) {
            child.pause();
        } else {
            super.pause();
        }
    }

    /** The player stopped the log off: the goal ends where it is. */
    private boolean back;

    @Override
    void resume() {
        Job child = this.child;
        if (child != null) {
            child.resume();
        }
    }

    @Override
    @Nullable Predicate<ItemStack> wantedTool() {
        return this.child != null ? this.child.wantedTool() : null;
    }

    @Override
    void digAround() {
        Job child = this.child;
        if (child != null) {
            child.digAround();
        }
    }

    @Override
    boolean stashNow() {
        Job child = this.child;
        return child != null && child.stashNow();
    }

    @Override
    boolean breaking() {
        Job child = this.child;
        return child != null && child.breaking();
    }

    @Override
    double remaining() {
        Job child = this.child;
        return child != null ? child.remaining() : -1;
    }

    @Override
    void end() {
        Job child = this.child;
        if (child != null) {
            child.end();
            this.child = null;
        }
        this.parts.clear();
        if (this.agent != null) {
            this.agent.cancel();
            this.restoreModules();
        }
        super.end();
        if (!this.saved && this.ticks > 0) {
            this.saved = true;
            this.ai.saveNightLog(this.goal, this.log);
        }
    }
}
