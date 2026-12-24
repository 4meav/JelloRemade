package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiListener;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.EngineCard;
import com.mentalfrostbyte.jello.ai.api.Estimate;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Known;
import com.mentalfrostbyte.jello.ai.api.LookTarget;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.Origin;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.ai.design.DesignChat;
import com.mentalfrostbyte.jello.ai.exec.Eater;
import com.mentalfrostbyte.jello.ai.exec.ExecOptions;
import com.mentalfrostbyte.jello.ai.exec.Executor;
import com.mentalfrostbyte.jello.ai.exec.Fighter;
import com.mentalfrostbyte.jello.ai.exec.Intent;
import com.mentalfrostbyte.jello.ai.exec.McProbe;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.ai.exec.Turner;
import com.mentalfrostbyte.jello.ai.farm.FarmScan;
import com.mentalfrostbyte.jello.ai.mine.AreaPattern;
import com.mentalfrostbyte.jello.ai.plan.Boats;
import com.mentalfrostbyte.jello.ai.plan.CoarsePlanner;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.MobField;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.PlanOptions;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.safety.KeepAway;
import com.mentalfrostbyte.jello.ai.safety.McSenses;
import com.mentalfrostbyte.jello.ai.safety.MobWatch;
import com.mentalfrostbyte.jello.ai.safety.SafetyMonitor;
import com.mentalfrostbyte.jello.ai.safety.Senses;
import com.mentalfrostbyte.jello.ai.safety.Verdict;
import com.mentalfrostbyte.jello.ai.world.McNavWorld;
import com.mentalfrostbyte.jello.ai.world.NavWorld;
import com.mentalfrostbyte.jello.ai.world.SeenMap;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.pathing.impl.BaritoneProbe;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Jello AI: the engine behind {@link JelloAi} (plan 3, 4, 5). Runs one job at a time from the client tick
 * ({@link #tick()}, wired by AI-4), plans on its own thread, and tells listeners what changes. Client thread only.
 */
public final class JelloAiEngine implements JelloAi {
    public static final String NAME = "Jello AI";
    public static final String VERSION = "1.0";
    /** Paused by moving: stops after this long. */
    static final int INPUT_PAUSE_TICKS = 60 * 20;
    /** A message stays in the status this long. */
    static final int MESSAGE_TICKS = 60;
    /** Status numbers and the route are rebuilt this often while a job runs. */
    static final int REFRESH_TICKS = 5;
    /** A job with an answer of its own ({@link Job#autoAnswer}) gives it after this long stuck: 30 s (CR-B5-AI-FARM). */
    static final int AUTO_ANSWER_TICKS = 30 * 20;
    /** Creeper: walk this far away, for at most this long. */
    static final int FLEE_DISTANCE = 8;
    static final int FLEE_TICKS = 100;
    /** Low health with a mob this close: gets this far away from it, at most this often, before it stops. */
    static final double LOW_HEALTH_RANGE = 8;
    static final int LOW_HEALTH_DISTANCE = 20;
    /** From a mob that shoots: it comes after the player while it sees them, 16 blocks, so well past that. */
    static final int LOW_HEALTH_SHOOTER = 32;
    static final int LOW_HEALTH_FLEES = 3;
    /** Getting away this long without getting anywhere: hits back instead. */
    static final int CORNERED_TICKS = 12;
    /** Walking up to a mob that shoots: at most this long, planned again this often since it moves. */
    static final int HUNT_TICKS = 240;
    static final int HUNT_PLAN_TICKS = 20;
    static final double HUNT_RANGE = 16;
    /** Jello AI can't hit back (Legit, server rules, a mob too strong): gets away at most this often. */
    static final int EVADE_EVERY = 100;
    /** An attacker within this many blocks is worth getting away from. */
    static final double EVADE_RANGE = 4;
    static final int TRAIL_EVERY = 4;

    private enum PausedBy {
        PLAYER, INPUT
    }

    private final AiSettings settings;
    private final List<AiListener> listeners = new CopyOnWriteArrayList<>();
    private final Executor executor = new Executor();
    private final PlanService planner = new PlanService();
    private final KnownBlocks known = new KnownBlocks();
    private final JobQueue queue = new JobQueue();
    private final JobHistory history = new JobHistory();
    private final SafetyMonitor monitor = new SafetyMonitor();
    private final McSenses senses = new McSenses();
    private final Eater eater = new Eater();
    private final Fighter fighter = new Fighter();
    private final KeepAway keepAway = new KeepAway();
    private final McProbe live = new McProbe();
    private final Set<String> acknowledgedThisSession = new HashSet<>();
    private final AiGrammar grammar = new AiGrammar(new GrammarWorld());
    private Consumer<String> chat = JelloAiEngine::chatLine;

    private long ticks;
    /** The player of the last tick: a respawn makes a new one. */
    private @Nullable LocalPlayer body;
    /** When the job went STUCK (engine ticks). */
    private long stuckAt;
    private long nextId = 1;
    private @Nullable Function<ResourceKey<Level>, @Nullable BlockPos> home;

    // The job.
    private @Nullable Job job;
    private long jobId;
    private Origin origin = Origin.PLAYER;
    private long startedAtMs;
    private boolean againstRules;
    private boolean guide;
    private boolean fromQueue;
    private AiStatus.Phase phase = AiStatus.Phase.IDLE;
    private @Nullable PausedBy pausedBy;
    private long pausedAt;
    private AiStatus.@Nullable SafetyStop safetyStop;
    private AiStatus.@Nullable Stuck stuck;
    private List<AiChoice> choices = List.of();
    private @Nullable JobRecord finished;
    /** The finished job's last farm counts, for its DONE status. */
    private AiStatus.@Nullable Farming finishedFarming;
    /** The finished goal's steps and night log, for its DONE status (CR-B5-AI-GOAL). */
    private AiStatus.@Nullable GoalRun finishedGoal;
    /** A goal is done and logs off at the next frame, outside the tick. */
    private boolean logOffPending;
    /** When a job's "when done: log off" happens, or 0. */
    private long logOffAtMs;
    /** A goal's player died at this tick (it respawns them); -1 when alive. */
    private long deadSince = -1;
    /** A goal's safety stop answers itself at this tick. */
    private long autoSafetyAt;
    /** Where night logs go ({@code jello/ai/nights}); null until set. */
    private java.nio.file.@Nullable Path nights;
    private @Nullable String message;
    private long messageUntil;
    /** The status note while a job waits for a stopped flight to land; null when none waits. */
    private @Nullable String landingNote;
    private @Nullable Trip flee;
    /** Fetching a tool or food from a chest, the job waiting; and chests that didn't have it. */
    private @Nullable Errand errand;
    private final Set<BlockPos> errandsFailed = new java.util.HashSet<>();
    /** Restock during long jobs. */
    private final MidRestock midway = new MidRestock();
    /** Getting away from a mob after the job stopped for low health ({@link #keepAway(LocalPlayer)}). */
    private @Nullable Trip retreat;
    private long retreatUntil;
    /** Holding jump at a safety stop in water ({@link #tread}). */
    private boolean treading;
    private long fleeUntil;
    private long nextEvade;
    /** Stops for low health once it is away from the mobs; how often it got away for that stop already. */
    private boolean stopAfter;
    private int lowHealthFlees;
    /** Where the flee stood when it last got a block further, and when: mobs in the only way out hold it there. */
    private double fleeX;
    private double fleeZ;
    private long fleeMoved;
    /** The mob whose name the message shows. */
    private @Nullable Mob shownFoe;
    /** Walking up to {@link #prey}, which shoots at the player while the job stands still. */
    private @Nullable Trip hunt;
    private @Nullable Mob prey;
    private long huntUntil;
    private long nextHuntPlan;
    private boolean eating;
    private int toolSwaps;
    private int safetyStops;
    private long lastPlanMs = -1;
    /** Blocks walked by this job, and where (sampled), for history and the Atlas. */
    private double walked;
    private final List<BlockPos> trail = new ArrayList<>();
    private long lastFeet = Long.MIN_VALUE;
    /** Known-block scanning runs while a job needs it, or until this tick after a screen asked. */
    private long knownUntil;
    private int lastPlanBlocks;

    // What screens read.
    private AiStatus status = AiStatus.IDLE;
    private RouteView route = RouteView.NONE;
    private AiStatus.@Nullable Supplies supplies;

    // The preview.
    private @Nullable JobSpec previewSpec;
    private @Nullable Job previewJob;
    private RouteView previewRoute = RouteView.NONE;

    public JelloAiEngine(AiSettings settings) {
        this.settings = Objects.requireNonNull(settings);
    }

    /** Where Go home leads in a dimension (AI-4 hands in the Atlas home); null when there is none. */
    public void setHome(@Nullable Function<ResourceKey<Level>, @Nullable BlockPos> home) {
        this.home = home;
    }

    /** Jello AI's folder ({@code jello/ai}): goals write the night's log under it. */
    public void setFolder(java.nio.file.Path folder) {
        this.nights = folder.resolve("nights");
    }

    /** Stops the planner thread (the engine is being replaced). */
    public void shutdown() {
        this.finish(JobRecord.Outcome.STOPPED, null, false);
        this.planner.shutdown();
    }

    // =================================================================================================================
    // Client tick
    // =================================================================================================================

    /** Out of a world: ends a running job ("Left the world") and lets go of the preview, once. */
    public void tickWithoutPlayer() {
        if (this.job != null || this.previewJob != null || !this.queue.isEmpty()) {
            this.cancelPreviewJob();
            this.previewSpec = null;
            this.previewRoute = RouteView.NONE;
            this.queue.clear();
            this.tick();
        }
    }

    public void tick() {
        this.ticks++;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            if (this.job != null) {
                this.finish(JobRecord.Outcome.STOPPED, JelloText.t("ai.end.left", "Left the world"), false);
            }
            this.known.clear();
            this.body = null;
            return;
        }
        LocalPlayer before = this.body;
        this.body = player;
        // A goal that goes back for its things lives through a death; every other job ends.
        boolean goalLives = this.job instanceof GoalJob g && ((JobSpec.Goal) g.spec).away().recover();
        if (goalLives && this.goalDeath((GoalJob) this.job, player, before, level)) {
            this.refresh(false);
            return;
        }
        if (!goalLives && this.job != null && died(player.isDeadOrDying(), before != null && before != player,
                before != null && before.connection == player.connection && before.level().dimension().equals(level.dimension()))) {
            // Paused and stopped jobs too: where they were is not where the player wakes up.
            this.died(player.isDeadOrDying() ? player.blockPosition()
                    : player.getLastDeathLocation().map(net.minecraft.core.GlobalPos::pos).orElse(null));
            this.finish(JobRecord.Outcome.STOPPED, JelloText.t("ai.end.died", "You died"), false);
        }
        this.live.level(level);
        McNavWorld.get();
        Job running = this.job;
        if (this.ticks < this.knownUntil || running != null && running.usesKnown()) {
            this.known.tick(level, player.blockPosition());
        } else {
            this.known.rest();
        }
        this.tickPreview();
        if (this.executor.falling()) {
            // On the way down with a water bucket: nothing else drives the player until it stands again.
            this.executor.tickFall();
            this.track();
            this.refresh(false);
            return;
        }
        // Before the job's tick, so a resumed job's keys aren't let go after it pressed them.
        this.tread(player);
        if (this.job != null) {
            switch (this.phase) {
                case STUCK -> this.autoAnswer();
                case SAFETY_STOP -> {
                    this.keepAway(player);
                    this.heal(player);
                    this.autoSafety(player);
                    if (this.phase == AiStatus.Phase.SAFETY_STOP && this.safetyStop != null && this.ticks % 10 == 0
                            && this.safetyStop.reason() == AiStatus.SafetyStop.Reason.NO_MATERIALS && this.job != null
                            && this.job.materialsBack()) {
                        this.choose(AiChoice.RESUME);
                    }
                }
                case PAUSED -> {
                    if (this.pausedBy == PausedBy.INPUT && this.ticks - this.pausedAt > INPUT_PAUSE_TICKS) {
                        this.finish(JobRecord.Outcome.STOPPED, JelloText.t("ai.end.moved", "You moved: paused, then stopped"), true);
                    }
                }
                case PLANNING, RUNNING, GUIDING -> {
                    if (waitsForLanding(ElytraFlight.get(), this.job instanceof FlyJob fly && fly.inTheAir())) {
                        // A flight stopped in mid-air lands before it lets go: the autopilot still has the controls.
                        this.lastFeet = Long.MIN_VALUE;
                        this.landingNote = JelloText.t("ai.wait.landing", "Waiting for the landing");
                        this.message(this.landingNote);
                        this.setPhase(AiStatus.Phase.PLANNING);
                    } else {
                        if (this.landingNote != null) {
                            // Down: the note goes with the wait, not a few seconds into the walk.
                            if (this.landingNote.equals(this.message)) {
                                this.message = null;
                            }
                            this.landingNote = null;
                        }
                        this.track();
                        this.tickJob(player);
                    }
                }
                default -> {
                }
            }
        }
        this.refresh(false);
    }

    /**
     * Dead now, or dead and back since the last tick: where players respawn at once, no tick may see them dead.
     *
     * @param newBody   not the player entity of the last tick
     * @param sameWorld that one was on the same connection, in the same dimension
     */
    static boolean died(boolean dead, boolean newBody, boolean sameWorld) {
        return dead || newBody && sameWorld;
    }

    /** A dead goal's player respawns this long after dying. */
    static final int RESPAWN_TICKS = 40;
    /** Still dead this long (a hardcore world): the goal ends. */
    static final int DEAD_TICKS = 600;
    /** A goal's safety stop answers itself after this long, and low health waits at most this long to heal. */
    static final int AUTO_SAFETY_TICKS = 100;
    static final int HEAL_TICKS = 90 * 20;

    /**
     * A goal lives through a death (CR-B5-AI-GOAL): it respawns the player, then sends them back for their things. True
     * while the player is dead: nothing else runs.
     */
    private boolean goalDeath(GoalJob goal, LocalPlayer player, @Nullable LocalPlayer before, ClientLevel level) {
        Minecraft mc = Minecraft.getInstance();
        if (player.isDeadOrDying()) {
            if (this.deadSince < 0) {
                this.deadSince = this.ticks;
                this.letGo(player);
                this.died(player.blockPosition());
            }
            long dead = this.ticks - this.deadSince;
            if (dead == RESPAWN_TICKS || dead > RESPAWN_TICKS && dead % 100 == 0) {
                player.respawn();
            }
            if (dead > DEAD_TICKS) {
                this.deadSince = -1;
                this.finish(JobRecord.Outcome.STOPPED, JelloText.t("ai.end.died", "You died"), false);
            }
            return true;
        }
        boolean back = this.deadSince >= 0 || died(false, before != null && before != player,
                before != null && before.connection == player.connection && before.level().dimension().equals(level.dimension()));
        if (!back) {
            return false;
        }
        if (this.deadSince < 0) { // respawned at once: nobody saw them dead
            this.died(player.getLastDeathLocation().map(net.minecraft.core.GlobalPos::pos).orElse(null));
        }
        this.deadSince = -1;
        if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.DeathScreen) {
            mc.gui.setScreen(null);
        }
        this.letGo(player);
        goal.died(player.getLastDeathLocation().orElse(null));
        this.safetyStop = null;
        this.stuck = null;
        this.choices = List.of();
        this.pausedBy = null;
        this.monitor.clear();
        this.fighter.forget();
        this.setPhase(AiStatus.Phase.RUNNING);
        return false;
    }

    private void died(@Nullable BlockPos at) {
        long id = this.jobId;
        this.listeners.forEach(l -> l.died(id, at));
    }

    /** Pauses what runs: the job, or the errand it waits for. */
    private void hold(Job job) {
        this.landing = false;
        if (this.errand != null) {
            this.errand.pause();
        } else {
            job.pause();
        }
    }

    /** Falling, and not by plan: the job waits for the ground and goes on from there. */
    private boolean landing;
    private long landUntil;
    static final int LAND_TICKS = 200;

    /** Goes on with it. */
    private void carryOn(Job job) {
        if (this.errand != null) {
            this.errand.resume();
        } else {
            job.resume();
        }
    }

    private void endErrand() {
        if (this.errand != null) {
            this.errand.end();
            if (this.errand instanceof RestockErrand) {
                this.midway.done(Minecraft.getInstance().player, this.ticks);
            }
            this.errand = null;
        }
    }

    /**
     * What the job is about to stop for may lie in a chest Jello AI knows: goes and gets it. False when there is none, or
     * nothing to fetch for {@code reason}.
     */
    private boolean startErrand(AiStatus.SafetyStop.Reason reason, LocalPlayer player, @Nullable Predicate<ItemStack> tool) {
        Job job = this.job;
        if (job == null || this.guide || job.ownSafety() || !job.canPause()) {
            return false;
        }
        boolean food = reason == AiStatus.SafetyStop.Reason.NO_FOOD;
        int floor = this.execOptions().toolFloor();
        Predicate<ItemStack> want = food ? ToolPicker::eatable : tool == null ? null : s -> tool.test(s) && ToolPicker.usable(s, floor);
        ContainerCache.Entry chest = want == null ? null : KnownChests.holding(player, want, this.errandsFailed::contains);
        if (chest == null) {
            return false;
        }
        if (!food) {
            // The best kind in there, not the first.
            ItemStack best = ItemStack.EMPTY;
            for (ItemStack s : chest.items()) {
                if (want.test(s) && (best.isEmpty() || ToolPicker.pickaxeTier(s) > ToolPicker.pickaxeTier(best))) {
                    best = s;
                }
            }
            net.minecraft.world.item.Item kind = best.getItem();
            Predicate<ItemStack> any = want;
            want = s -> s.is(kind) && any.test(s);
        }
        job.pause();
        this.endFight(player);
        this.errand = new Errand(this, reason, KnownChests.place(chest), want);
        this.message(food ? JelloText.t("ai.errand.food", "Out of food: getting some from {0}", this.errand.place.name())
                : JelloText.t("ai.errand.tool", "Getting a tool from {0}", this.errand.place.name()));
        return true;
    }

    private void tickErrand(LocalPlayer player, Job job, Errand errand) {
        this.messageUntil = this.ticks + MESSAGE_TICKS;
        this.setPhase(AiStatus.Phase.RUNNING);
        Errand.State state = errand.tick(player);
        if (state == Errand.State.RUNNING) {
            return;
        }
        this.endErrand();
        this.message = null;
        if (state == Errand.State.DONE || errand instanceof RestockErrand) {
            job.resume();
            return;
        }
        this.errandsFailed.add(errand.chestAt());
        if (!this.startErrand(errand.reason, player, errand.want)) {
            this.safetyStop(errand.reason, player.blockPosition(), null);
        }
    }

    /** Something on the keep list ran out and the storage room has more: the job waits while it is fetched. */
    private boolean restockMidway(LocalPlayer player, Job job) {
        if (this.ticks % MidRestock.EVERY != 0 || this.guide || this.legit() || job.ownSafety() || !job.canPause() || job.planning()
                || !this.steady()) {
            return false;
        }
        RestockErrand next = this.midway.look(this, job.spec, player, this.ticks);
        if (next == null) {
            return false;
        }
        job.pause();
        this.endFight(player);
        this.errand = next;
        this.say(JelloText.t("ai.errand.restock", "Out of {0}: getting more from {1}", next.what, next.place.name()));
        return true;
    }

    /** Lets go of everything the engine drives for a job, the job itself staying. */
    private void letGo(LocalPlayer player) {
        this.endErrand();
        this.executor.stop();
        if (this.eating) {
            this.eater.stop(player, this.executor.input());
            this.eating = false;
        }
        if (this.flee != null) {
            this.flee.stop();
            this.flee = null;
        }
        this.takeOver();
        this.stopAfter = false;
        this.endFight(player);
    }

    /** A goal's safety stop with nobody to answer it: after a moment, what the goal says. */
    private void autoSafety(LocalPlayer player) {
        AiStatus.SafetyStop stop = this.safetyStop;
        if (stop == null || !(this.job instanceof GoalJob goal) || this.ticks < this.autoSafetyAt) {
            return;
        }
        if (stop.reason() == AiStatus.SafetyStop.Reason.LOW_HEALTH && player.getHealth() < healedAt(player.getMaxHealth(), this.settings.lowHealthHearts())
                && this.ticks - this.autoSafetyAt < HEAL_TICKS) {
            return;
        }
        AiChoice answer = goal.safetyAnswer(stop.reason());
        if (answer != null && this.choices.contains(answer) && this.choose(answer)) {
            return;
        }
        // Work the plan out again: a new pickaxe, food, room in the bag.
        this.choices = List.of();
        this.safetyStop = null;
        this.takeOver();
        this.endErrand();
        goal.replan();
        this.setPhase(AiStatus.Phase.RUNNING);
        this.refresh(true);
    }

    /**
     * The elytra autopilot is still in the air and the flight isn't the job's own. That happens after a skip, a new job
     * replacing a flight, or a flight that failed in the air: a flight stopped in mid-air lands first. The job waits,
     * driving nothing (not even the safety monitor's checks), and starts on touchdown, so two things never drive the
     * controls at once.
     */
    static boolean waitsForLanding(ElytraFlight flight, boolean ownFlight) {
        return !ownFlight && flight.flying();
    }

    /** Adds the blocks walked since last tick; keeps a point every {@value #TRAIL_EVERY} blocks (at most 300). */
    private void track() {
        long feet = this.feet();
        if (this.lastFeet != Long.MIN_VALUE && feet != this.lastFeet) {
            double d = Pos.dist(this.lastFeet, feet);
            if (d < 8) {
                this.walked += d;
            }
        }
        this.lastFeet = feet;
        BlockPos last = this.trail.isEmpty() ? null : this.trail.get(this.trail.size() - 1);
        BlockPos here = RouteBuild.pos(feet);
        if (last == null || last.distManhattan(here) >= TRAIL_EVERY) {
            this.trail.add(here);
            if (this.trail.size() > 300) {
                for (int i = this.trail.size() - 1; i > 0; i -= 2) {
                    this.trail.remove(i);
                }
            }
        }
    }

    private void tickJob(LocalPlayer player) {
        Job job = this.job;
        if (job == null) {
            return;
        }
        if (this.eating) {
            if (!this.eater.tick(player, this.executor.inventory(), this.executor.input())) {
                this.eating = false;
                this.carryOn(job);
            }
            return;
        }
        boolean hotbarOnly = this.legit();
        Senses senses = this.senses.read(player, this.executor.plannedDrop(), this.executor.breaking(), hotbarOnly,
                this.settings.neverBreakTool() ? this.settings.toolFloor() : 0, this.settings.hostileRange());
        if (senses.fallDamage() && !this.noFallFailed && moduleOn(com.mentalfrostbyte.jello.module.impl.player.NoFall.class)) {
            this.noFallFailed = true;
            this.chat.accept(JelloText.t("ai.nofall.failed", "NoFall let fall damage through: routes keep to short drops for this job"));
        }
        Verdict verdict = this.monitor.tick(senses, this.settings, this.flee != null ? SafetyMonitor.Busy.FLEEING
                : this.fighter.busy() || this.hunt != null ? SafetyMonitor.Busy.FIGHTING : SafetyMonitor.Busy.NO);
        if (this.flee != null) {
            if (verdict.none()) {
                this.tickFlee(player, job, this.flee);
                return;
            }
            this.flee.stop();
            this.flee = null;
            this.stopAfter = false;
            if (!this.onVerdict(verdict, player)) {
                this.carryOn(job);
            }
            return;
        }
        // A guide line only ends on death or a dimension change: the player walks it.
        boolean onlyCancel = this.guide || job.ownSafety();
        if (!verdict.none() && (!onlyCancel || verdict.kind() == Verdict.Kind.CANCEL) && this.onVerdict(verdict, player)) {
            this.endFight(player);
            this.stopAfter &= this.flee != null;
            return;
        }
        if (this.landing) {
            if (!this.steady() && this.ticks < this.landUntil) {
                return;
            }
            this.landing = false;
            this.carryOn(job);
        }
        // In a boat the mobs fall behind by themselves.
        if (!onlyCancel && job.canPause() && !player.isPassenger() && this.tickMobs(player, job)) {
            return;
        }
        if (this.errand != null) {
            this.tickErrand(player, job, this.errand);
            return;
        }
        if (this.restockMidway(player, job)) {
            return;
        }
        Job.Tick tick = job.tick();
        if (this.job != job) {
            return;
        }
        switch (tick.kind()) {
            case RUNNING -> {
                AiStatus.Phase now = this.guide ? AiStatus.Phase.GUIDING
                        : job.planning() ? AiStatus.Phase.PLANNING : AiStatus.Phase.RUNNING;
                this.setPhase(now);
            }
            case DONE -> this.finish(JobRecord.Outcome.DONE, tick.reason(), true);
            case FAILED -> {
                if (this.queue.waitsFor(job.spec)) {
                    this.hold(job);
                    Trip trip = job.trip();
                    this.ask(job, new AiStatus.Stuck(tick.reason() != null ? tick.reason() : "", trip != null && trip.walkOnly(),
                            trip != null ? trip.stuck(job.remaining()).tried() : List.of(), null, job.remaining()));
                } else {
                    this.finish(JobRecord.Outcome.FAILED, tick.reason(), true);
                }
            }
            case STOPPED -> this.finish(JobRecord.Outcome.STOPPED, tick.reason(), false);
            case STUCK -> {
                this.hold(job);
                Trip trip = job.trip();
                this.ask(job, trip != null ? trip.stuck(job.remaining())
                        : new AiStatus.Stuck("", false, List.of(), null, job.remaining()));
            }
            case SAFETY -> {
                Verdict lava = this.executor.verdict();
                if (lava.kind() == Verdict.Kind.GO_AROUND) {
                    this.message(lava.reason() == AiStatus.SafetyStop.Reason.WATER
                            ? JelloText.t("ai.safety.waterAround", "Water: going around")
                            : JelloText.t("ai.safety.goingAround", "Lava: going around"));
                    job.digAround();
                } else {
                    long at = this.executor.blockedAt();
                    this.safetyStop(AiStatus.SafetyStop.Reason.LAVA, RouteBuild.pos(at), null);
                }
            }
            case ASK -> {
                AiStatus.SafetyStop.Reason reason = Objects.requireNonNull(tick.ask());
                if (!this.startErrand(reason, player, reason == AiStatus.SafetyStop.Reason.TOOL_WORN
                        || reason == AiStatus.SafetyStop.Reason.NO_TOOL ? job.wantedTool() : null)) {
                    this.safetyStop(reason, player.blockPosition(), job.stopDetail());
                }
            }
        }
    }

    /** True when the verdict took this tick (the job does not run). */
    private boolean onVerdict(Verdict verdict, LocalPlayer player) {
        Job job = Objects.requireNonNull(this.job);
        switch (verdict.kind()) {
            case CANCEL -> {
                if (!player.isDeadOrDying() && job instanceof GoalJob goal && goal.agentRun()) {
                    // A goal the agent drives goes through portals (CR-B5-AI-AGENT): it carries on in the new dimension.
                    ResourceKey<Level> from = this.senses.dimension();
                    this.letGo(player);
                    this.known.clear();
                    this.monitor.clear();
                    this.senses.start(player, false);
                    goal.crossed(player, from != null ? from : Level.OVERWORLD);
                    return true;
                }
                if (player.isDeadOrDying()) {
                    this.died(player.blockPosition());
                }
                this.finish(JobRecord.Outcome.STOPPED, player.isDeadOrDying()
                        ? JelloText.t("ai.end.died", "You died")
                        : JelloText.t("ai.end.dimension", "You changed dimension"), false);
                return true;
            }
            case FLEE -> {
                Creeper creeper = this.nearestCreeper(player);
                if (creeper == null) {
                    return false;
                }
                this.safetyStops++;
                this.fleeFrom(job, creeper, JelloText.t("ai.safety.flee", "Creeper: walking away"));
                return true;
            }
            case STOP -> {
                AiStatus.SafetyStop.Reason reason = Objects.requireNonNull(verdict.reason());
                if (reason == AiStatus.SafetyStop.Reason.FALL) {
                    // Nothing to stop for in the air. What the landing costs is the low health rule's business.
                    this.hold(job);
                    this.landing = true;
                    this.landUntil = this.ticks + LAND_TICKS;
                    this.message(JelloText.t("ai.safety.fell", "Fell: going on from where it lands"));
                    return true;
                }
                if (reason == AiStatus.SafetyStop.Reason.LOW_HEALTH && this.leaveFirst(player, job)) {
                    return true;
                }
                if (this.errand == null && (reason == AiStatus.SafetyStop.Reason.NO_FOOD || reason == AiStatus.SafetyStop.Reason.TOOL_WORN)) {
                    TagKey<net.minecraft.world.item.Item> kind = com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil.toolKind(player.getMainHandItem());
                    if (this.startErrand(reason, player, kind == null ? null : s -> s.is(kind))) {
                        return true;
                    }
                }
                // WATER from the monitor is the air running out (the executor's water rule never stops).
                this.safetyStop(reason, player.blockPosition(), reason == AiStatus.SafetyStop.Reason.WATER
                        ? JelloText.t("ai.safety.outOfAir", "Out of air: swimming up") : null);
                return true;
            }
            case PAUSE -> {
                this.hold(job);
                this.pausedBy = PausedBy.INPUT;
                this.pausedAt = this.ticks;
                this.message(JelloText.t("ai.pause.moved", "You moved: paused"));
                this.setPhase(AiStatus.Phase.PAUSED);
                return true;
            }
            case EAT -> {
                // Pause first: it drops the inventory clicks under way, and the eater may queue one.
                this.hold(job);
                if (this.eater.start(player, this.legit(), this.executor.inventory(), this.legit())) {
                    this.eating = true;
                    this.message(JelloText.t("ai.safety.eating", "Eating"));
                    return true;
                }
                this.carryOn(job);
                return false;
            }
            case SWAP_TOOL -> {
                this.toolSwaps++;
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    /** Low health beside a mob: stopping there is how to die. Gets away from it, then stops ({@link #tickFlee}). */
    private boolean leaveFirst(LocalPlayer player, Job job) {
        if (!this.stopAfter) {
            this.stopAfter = true;
            this.lowHealthFlees = 0;
        }
        Mob near = this.lowHealthFlees < LOW_HEALTH_FLEES ? this.senses.mobs().tooNear(player, LOW_HEALTH_RANGE) : null;
        if (near == null) {
            this.stopAfter = false;
            return false;
        }
        this.endFight(player);
        this.lowHealthFlees++;
        this.fleeFrom(job, near, LOW_HEALTH_DISTANCE, JelloText.t("ai.safety.lowHealthAway", "Low health: getting away first"));
        return true;
    }

    private void tickFlee(LocalPlayer player, Job job, Trip flee) {
        if (this.stopAfter && this.hitBackCornered(player, flee)) {
            return;
        }
        this.messageUntil = this.ticks + MESSAGE_TICKS;
        Trip.State s = flee.tick();
        if ((s == Trip.State.PLANNING || s == Trip.State.WALKING) && this.ticks <= this.fleeUntil) {
            return;
        }
        flee.stop();
        this.flee = null;
        if (this.stopAfter) {
            this.leaveOrStop(player, job);
            return;
        }
        if (s != Trip.State.FAILED) {
            // Nowhere to go: the job's own way is the only one left, so don't try again at once.
            this.monitor.fled();
        }
        this.carryOn(job);
    }

    private void leaveOrStop(LocalPlayer player, Job job) {
        if (!this.leaveFirst(player, job)) {
            this.message = null;
            this.safetyStop(AiStatus.SafetyStop.Reason.LOW_HEALTH, player.blockPosition(), null);
        }
    }

    /** Low health, and the mobs stand in the only way out: standing there would be the end, so it hits back. */
    private boolean hitBackCornered(LocalPlayer player, Trip flee) {
        double dx = player.getX() - this.fleeX;
        double dz = player.getZ() - this.fleeZ;
        if (dx * dx + dz * dz >= 1) {
            this.fleeX = player.getX();
            this.fleeZ = player.getZ();
            this.fleeMoved = this.ticks;
        }
        Mob mob = this.ticks - this.fleeMoved >= CORNERED_TICKS && this.fights()
                ? this.senses.mobs().pressing(player, Fighter.REACH, this.fighter::gaveUpOn) : null;
        if (mob == null) {
            return false;
        }
        flee.stop();
        this.flee = null;
        // It didn't get away, so it doesn't count.
        this.lowHealthFlees--;
        this.fight(player, mob, false);
        return true;
    }

    /** Walks away from {@code entity}; then the job carries on where it was. */
    private void fleeFrom(Job job, Entity entity, String message) {
        this.fleeFrom(job, entity, FLEE_DISTANCE, message);
    }

    private void fleeFrom(Job job, Entity entity, int distance, String message) {
        this.hold(job);
        int x = entity.getBlockX();
        int z = entity.getBlockZ();
        this.flee = new Trip(this, (radius, column) -> Goals.flee(x, z, distance + radius), false, false, true, false).quiet();
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            this.fleeX = player.getX();
            this.fleeZ = player.getZ();
        }
        this.fleeMoved = this.ticks;
        this.fleeUntil = this.ticks + FLEE_TICKS;
        this.message(message);
    }

    /**
     * A mob that blocks the way or hits the player (CR-B5-AI-MOBS): hits back where that is allowed, else gets away
     * from it. True when that took this tick (the job does not run); the job then resumes the same route.
     */
    private boolean tickMobs(LocalPlayer player, Job job) {
        if (this.fighter.busy()) {
            if (this.fighter.tick(player, this.executor.input(), this.turning(), this.feet(), this.live)) {
                this.showFoe(Objects.requireNonNull(this.fighter.target()));
            } else if (this.stopAfter) {
                this.leaveOrStop(player, job);
            } else {
                this.carryOn(job);
            }
            return true;
        }
        if (this.hunt != null) {
            this.tickHunt(player, job, this.hunt);
            return true;
        }
        MobWatch watch = this.senses.mobs();
        Mob attacker = watch.attacker(player);
        Trip trip = this.errand != null ? this.errand.trip() : job.trip();
        boolean walking = trip != null && trip.state() == Trip.State.WALKING;
        if (this.fights()) {
            Mob target = attacker != null && watch.mayFight(attacker) && MobWatch.distance(player, attacker) <= Fighter.REACH
                    ? attacker : walking ? watch.inTheWay(player, trip.steps(), trip.index(), trip.mobs(), Fighter.REACH) : null;
            if (target != null && !this.fighter.gaveUpOn(target)) {
                this.hold(job);
                this.fight(player, target, false);
                return true;
            }
            if (attacker != null && !walking && watch.mayFight(attacker) && !this.fighter.gaveUpOn(attacker)
                    && MobWatch.distance(player, attacker) <= HUNT_RANGE) {
                // It hit from out of reach, so it shoots, and the job stands still. A walk just walks on.
                this.hold(job);
                this.prey = attacker;
                this.huntUntil = this.ticks + HUNT_TICKS;
                this.nextHuntPlan = this.ticks + HUNT_PLAN_TICKS;
                this.hunt = new Trip(this, (radius, column) -> Goals.near(attacker.getBlockX(), attacker.getBlockY(), attacker.getBlockZ(), 2),
                        false, false, false, false).quiet();
                this.showFoe(attacker);
                return true;
            }
        }
        if (attacker == null || this.ticks < this.nextEvade || MobWatch.distance(player, attacker) > EVADE_RANGE
                || this.fights() && watch.mayFight(attacker) && !this.fighter.gaveUpOn(attacker)
                || walking && leaves(player, trip, attacker)) {
            return false;
        }
        this.nextEvade = this.ticks + EVADE_EVERY;
        this.fleeFrom(job, attacker, JelloText.t("ai.safety.away", "Getting away: {0}", attacker.getType().getDescription().getString()));
        return true;
    }

    private void fight(LocalPlayer player, Mob target, boolean follow) {
        this.fighter.start(player, target, follow, this.senses.mobs(), this.settings.neverBreakTool() ? this.settings.toolFloor() : 0);
        this.showFoe(target);
    }

    /** "Fighting: Husk", as long as the fight lasts. */
    private void showFoe(Mob mob) {
        if (mob != this.shownFoe || this.message == null) {
            this.shownFoe = mob;
            this.message(JelloText.t("ai.fight.fighting", "Fighting: {0}", mob.getType().getDescription().getString()));
        }
        this.messageUntil = this.ticks + MESSAGE_TICKS;
    }

    /** Walks up to the mob that shoots; then the fight, or after a while the job again. */
    private void tickHunt(LocalPlayer player, Job job, Trip hunt) {
        Mob prey = this.prey;
        if (prey != null && prey.isAlive() && !prey.isRemoved() && this.ticks <= this.huntUntil && hunt.state() != Trip.State.FAILED) {
            if (MobWatch.distance(player, prey) <= Fighter.REACH && player.hasLineOfSight(prey)) {
                this.endHunt();
                this.fight(player, prey, true);
                return;
            }
            if (this.ticks >= this.nextHuntPlan && this.steady()) {
                this.nextHuntPlan = this.ticks + HUNT_PLAN_TICKS;
                hunt.replan();
            }
            this.showFoe(prey);
            hunt.tick();
            return;
        }
        if (prey != null && prey.isAlive()) {
            this.fighter.spare(prey);
        }
        this.endHunt();
        this.carryOn(job);
    }

    private void endHunt() {
        if (this.hunt != null) {
            this.hunt.stop();
            this.hunt = null;
            this.prey = null;
        }
    }

    /** Lets go of a fight or the way to one; the job is paused already. */
    private void endFight(LocalPlayer player) {
        this.endHunt();
        this.shownFoe = null;
        this.fighter.stop(player, this.executor.input());
    }

    /** The route already leads away from {@code mob}: walking on is the way out. */
    private static boolean leaves(LocalPlayer player, Trip trip, Mob mob) {
        List<PathStep> steps = trip.steps();
        int ahead = Math.min(steps.size() - 1, trip.index() + 4);
        if (ahead < 0) {
            return false;
        }
        long to = steps.get(ahead).to();
        double wayX = Pos.x(to) + 0.5 - player.getX();
        double wayZ = Pos.z(to) + 0.5 - player.getZ();
        return wayX * (mob.getX() - player.getX()) + wayZ * (mob.getZ() - player.getZ()) <= 0;
    }

    /** Jello AI may hit mobs: the setting, never in Jello Legit, never where the server bans combat automation. */
    private boolean fights() {
        if (!this.settings.fightMobs() || this.legit()) {
            return false;
        }
        ServerRules.Verdict verdict = ServerLocks.aiVerdict("JelloAiFight");
        return verdict == null || verdict.kind() != ServerRules.Kind.BANNED;
    }

    /** The mobs plans leave room; none when the player turned that off. */
    MobField mobsToAvoid() {
        // Nobody looks for mobs between jobs (a preview): what the last job saw is old.
        return this.job != null && this.settings.goAroundMobs() ? this.senses.mobs().field() : MobField.NONE;
    }

    /** The player stands, swims or sits in a boat: a plan made now starts where they are. */
    boolean steady() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && (player.onGround() || player.isInWater() || Executor.inBoat(player));
    }

    private @Nullable Creeper nearestCreeper(LocalPlayer player) {
        Creeper best = null;
        double bestD = 10 * 10;
        for (Entity e : player.level().getEntities(player, player.getBoundingBox().inflate(10))) {
            if (e instanceof Creeper c && c.isAlive() && c.distanceToSqr(player) < bestD) {
                best = c;
                bestD = c.distanceToSqr(player);
            }
        }
        return best;
    }

    /**
     * At a safety stop in water, holds jump so the head stays above it (plan 3.6: step away from the danger): a stopped
     * job must not leave the player sinking. Lets go once out of the water or no longer stopped.
     */
    private void tread(LocalPlayer player) {
        boolean tread = this.job != null && this.phase == AiStatus.Phase.SAFETY_STOP && player.isInWater() && this.retreat == null;
        if (tread) {
            Intent up = new Intent();
            up.jump = true;
            this.executor.input().drive(player, up, player.getYRot(), player.getXRot());
            this.treading = true;
        } else if (this.treading) {
            this.treading = false;
            this.executor.input().release();
        }
    }

    /** Stopped for low health: the job stays stopped, but a mob that comes after the player is got away from. */
    private void keepAway(LocalPlayer player) {
        if (!this.keepAway.on()) {
            return;
        }
        Senses senses = this.senses.read(player, this.executor.plannedDrop(), false, this.legit(), 0, this.settings.hostileRange());
        Mob near = this.senses.mobs().tooNear(player, LOW_HEALTH_RANGE);
        if (near == null) {
            // It hit from further away, or from out of sight.
            Mob attacker = this.senses.mobs().attacker(player);
            near = attacker != null && MobWatch.distance(player, attacker) <= HUNT_RANGE ? attacker : null;
        }
        Trip away = this.retreat;
        switch (this.keepAway.tick(this.ticks, senses.input() || senses.dead() || senses.dimensionChanged(),
                KeepAway.mayWalk(this.permission(Permission.Activity.WALK).value()), near != null && this.steady(), away != null)) {
            case GO -> {
                int x = Objects.requireNonNull(near).getBlockX();
                int z = near.getBlockZ();
                // With no way that far, as far as from any other mob.
                boolean far = MobWatch.shoots(near);
                this.retreat = new Trip(this, (radius, column) -> Goals.flee(x, z, far && radius == 0 ? LOW_HEALTH_SHOOTER
                        : LOW_HEALTH_DISTANCE + radius), true, false, true, false).quiet();
                this.retreatUntil = this.ticks + FLEE_TICKS;
                this.sayWhyStopped(JelloText.t("ai.safety.keepAway", "Low health, keeping away: {0}",
                        near.getType().getDescription().getString()));
            }
            case WALK -> {
                Trip.State s = Objects.requireNonNull(away).tick();
                if (s != Trip.State.PLANNING && s != Trip.State.WALKING || this.ticks > this.retreatUntil) {
                    this.endRetreat();
                    this.keepAway.ended(s == Trip.State.FAILED, this.ticks);
                }
            }
            case STAND -> this.endRetreat();
        }
    }

    /** Lets go of the keys; the player stands still and the stop says "Low health" again. */
    private void endRetreat() {
        Trip away = this.retreat;
        if (away != null) {
            this.retreat = null;
            away.stop();
            this.sayWhyStopped(null);
        }
    }

    /** Food the body needs to heal by itself. */
    static final int HEALING_FOOD = 18;
    /** Eating while stopped for low health. */
    private boolean mending;

    /** Health to go on with after a low-health stop: well over the line, or the next scratch stops it again. */
    static float healedAt(float max, int lowHearts) {
        return Math.min(max, Math.max(lowHearts * 2 + 4, max * 0.7f));
    }

    /**
     * Stopped for low health: eats while the body is too hungry to heal, and goes on once it has healed. Not once the
     * player took over ({@link KeepAway}), and not in Jello Legit. A goal goes on by {@link #autoSafety}.
     */
    private void heal(LocalPlayer player) {
        AiStatus.SafetyStop stop = this.safetyStop;
        if (this.phase != AiStatus.Phase.SAFETY_STOP || stop == null || stop.reason() != AiStatus.SafetyStop.Reason.LOW_HEALTH
                || this.retreat != null) {
            this.endMeal();
            return;
        }
        boolean on = this.keepAway.on() && !this.legit();
        String note = on ? JelloText.t("ai.safety.healing", "Goes on by itself once you have healed") : null;
        if (!Objects.equals(note, stop.detail())) {
            this.sayWhyStopped(note);
        }
        if (!on) {
            this.endMeal();
            return;
        }
        if (this.mending) {
            this.mending = this.eater.tick(player, this.executor.inventory(), this.executor.input());
            return;
        }
        if (player.getHealth() >= healedAt(player.getMaxHealth(), this.settings.lowHealthHearts())) {
            if (!(this.job instanceof GoalJob)) {
                this.choose(AiChoice.RESUME);
            }
        } else if (this.settings.eat() && player.getFoodData().getFoodLevel() < HEALING_FOOD && !player.isUsingItem()
                && player.containerMenu == player.inventoryMenu) {
            this.mending = this.eater.start(player, false, this.executor.inventory(), false);
        }
    }

    private void endMeal() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (this.mending && player != null) {
            this.eater.stop(player, this.executor.input());
        }
        this.mending = false;
    }

    /** The player has the controls from here on. */
    private void takeOver() {
        this.endMeal();
        this.keepAway.end();
        this.endRetreat();
    }

    /** What screens show under the stop: why the player character moves though the job is stopped. */
    private void sayWhyStopped(@Nullable String detail) {
        AiStatus.SafetyStop stop = this.safetyStop;
        if (stop != null) {
            this.safetyStop = new AiStatus.SafetyStop(stop.reason(), stop.at(), detail);
            this.message = null;
            this.refresh(true);
        }
    }

    private void safetyStop(AiStatus.SafetyStop.Reason reason, @Nullable BlockPos at, @Nullable String detail) {
        Job job = this.job;
        if (job == null) {
            return;
        }
        this.hold(job);
        this.keepAway.stopped(reason);
        this.safetyStops++;
        this.safetyStop = new AiStatus.SafetyStop(reason, at, detail);
        List<AiChoice> out = new ArrayList<>();
        boolean home = this.homePos() != null && !(job.spec instanceof JobSpec.GoTo);
        switch (reason) {
            case LAVA -> {
                out.add(AiChoice.SEAL_AND_GO);
                out.add(AiChoice.DIG_AROUND);
                if (home) {
                    out.add(AiChoice.GO_HOME);
                }
            }
            case INVENTORY_FULL, TOOL_WORN, NO_TOOL, NO_FOOD, LOW_HEALTH -> {
                if (home) {
                    out.add(AiChoice.GO_HOME);
                }
                out.add(AiChoice.RESUME);
            }
            case NO_SEEDS -> out.addAll(job.seedChoices());
            case NO_MATERIALS -> out.addAll(job.materialChoices());
            default -> out.add(AiChoice.RESUME);
        }
        out.add(AiChoice.STOP);
        this.choices = List.copyOf(out);
        this.autoSafetyAt = this.ticks + AUTO_SAFETY_TICKS;
        this.setPhase(AiStatus.Phase.SAFETY_STOP);
    }

    // =================================================================================================================
    // Starting and ending
    // =================================================================================================================

    @Override
    public StartResult start(JobSpec spec) {
        return this.start(spec, Origin.PLAYER);
    }

    @Override
    public StartResult start(JobSpec spec, Origin origin) {
        if (spec instanceof JobSpec.Design design) {
            return DesignChat.start(design, false, this.chat);
        }
        if (spec instanceof JobSpec.Build b && b.change() != null) {
            // Only the placement changes: no job, and what runs goes on.
            com.mentalfrostbyte.jello.schematic.SchematicHelper.Result did = b.change().apply();
            return did.ok() ? new StartResult(StartResult.Outcome.STARTED, 0, null, null) : StartResult.refused(did.text());
        }
        StartResult check = this.admit(spec);
        if (check.outcome() != StartResult.Outcome.STARTED && check.outcome() != StartResult.Outcome.GUIDING) {
            return check;
        }
        boolean guide = check.outcome() == StartResult.Outcome.GUIDING;
        long id = this.nextId++;
        this.begin(id, spec, origin, guide, false);
        return new StartResult(check.outcome(), id, null, null);
    }

    @Override
    public StartResult enqueue(JobSpec spec) {
        return this.enqueue(spec, Origin.PLAYER);
    }

    @Override
    public StartResult enqueue(JobSpec spec, Origin origin) {
        if (spec instanceof JobSpec.Design design) {
            return DesignChat.start(design, true, this.chat);
        }
        if (this.job == null) {
            return this.start(spec, origin);
        }
        StartResult check = this.admit(spec);
        if (check.outcome() != StartResult.Outcome.STARTED && check.outcome() != StartResult.Outcome.GUIDING) {
            return check;
        }
        long id = this.nextId++;
        this.queue.add(id, spec, origin, System.currentTimeMillis());
        this.listeners.forEach(AiListener::queueChanged);
        return new StartResult(StartResult.Outcome.QUEUED, id, null, null);
    }

    /** What {@link #start} would answer, starting nothing: STARTED, GUIDING, NEEDS_ANSWER or REFUSED. */
    StartResult admit(JobSpec spec) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return StartResult.refused(this.unavailableReason());
        }
        if (mc.player.isDeadOrDying()) {
            return StartResult.refused(JelloText.t("ai.start.dead", "Respawn first"));
        }
        String invalid = this.invalid(spec);
        if (invalid != null) {
            return StartResult.refused(invalid);
        }
        Permission permission = this.permission(spec.activity());
        return switch (permission.value()) {
            case ALLOWED, AGAINST_RULES -> new StartResult(StartResult.Outcome.STARTED, 0, null, null);
            case ASK, WARN -> StartResult.needsAnswer(permission.value());
            case GUIDE_ONLY -> guides(spec)
                    ? new StartResult(StartResult.Outcome.GUIDING, 0, null, null)
                    : StartResult.refused(permission.why() != null ? permission.why() : offHere());
            case OFF -> StartResult.refused(permission.why() != null ? permission.why() : offHere());
        };
    }

    /** Jobs that can be shown for the player to do: walks as a line, a farm as marks. */
    static boolean guides(JobSpec spec) {
        return spec instanceof JobSpec.Farm || spec.activity() == Permission.Activity.WALK && !(spec instanceof JobSpec.Stash)
                && !(spec instanceof JobSpec.Fly) && !(spec instanceof JobSpec.Sort) && !(spec instanceof JobSpec.Restock)
                && !(spec instanceof JobSpec.Trade);
    }

    private static String offHere() {
        return JelloText.t("ai.rules.offHere", "Off on this server: its rules ban bots");
    }

    /** Why a goal can't run {@code spec} as a step, or null. */
    @Nullable String refuses(JobSpec spec) {
        return this.invalid(spec);
    }

    private @Nullable String invalid(JobSpec spec) {
        ResourceKey<Level> here = this.dimension();
        switch (spec) {
            case JobSpec.GoTo g -> {
                if (!g.dimension().equals(here)) {
                    return JelloText.t("ai.goto.otherDimension", "That place is in another dimension");
                }
            }
            case JobSpec.Mine m -> {
                boolean targets = m.pattern() == JobSpec.Pattern.NEAREST_KNOWN || m.pattern() == JobSpec.Pattern.SEEN;
                if (targets && m.blocks().isEmpty()) {
                    return JelloText.t("ai.mine.chooseBlocks", "Choose what to mine");
                }
                for (String id : m.blocks()) {
                    if (KnownBlocks.block(id) == null) {
                        return JelloText.t("ai.mine.unknownBlock", "Not a block: {0}", id);
                    }
                }
            }
            case JobSpec.Area a -> {
                if (a.volume() > 1_000_000L) {
                    return JelloText.t("ai.area.tooBig", "That area is too big (a million blocks at most)");
                }
            }
            case JobSpec.Farm f -> {
                if (f.sizeX() > FarmJob.MAX_ACROSS || f.sizeZ() > FarmJob.MAX_ACROSS || f.sizeY() > FarmJob.MAX_HEIGHT) {
                    return JelloText.t("ai.farm.tooBig", "That farm is too big ({0} × {1} × {2} at most)",
                            FarmJob.MAX_ACROSS, FarmJob.MAX_HEIGHT, FarmJob.MAX_ACROSS);
                }
            }
            case JobSpec.Fill f -> {
                if (f.volume() > FillPlan.MOST) {
                    return JelloText.t("ai.fill.tooBig", "That box is too big (100,000 blocks at most)");
                }
                if (!FillPlan.placeable(f.block())) {
                    return JelloText.t("ai.fill.cantPlace", "Jello can't place that: {0}", f.block());
                }
                if (f.shape() == JobSpec.Fill.Shape.REPLACE && f.replace().isEmpty()) {
                    return JelloText.t("ai.fill.whatOut", "Say which blocks to take out");
                }
                for (String id : f.replace()) {
                    if (KnownBlocks.block(id) == null) {
                        return JelloText.t("ai.mine.unknownBlock", "Not a block: {0}", id);
                    }
                }
            }
            case JobSpec.Build b -> {
                if (com.mentalfrostbyte.jello.schematic.SchematicManager.get().activeView() == null) {
                    return JelloText.t("ai.build.none", "Load a schematic first");
                }
                if (b.gather() && this.legit()) {
                    return JelloText.t("ai.gather.notLegit", "Jello gets a build's materials in Jello, not in Jello Legit");
                }
            }
            case JobSpec.GoToBlock g -> {
                if (KnownBlocks.block(g.blockId()) == null) {
                    return JelloText.t("ai.mine.unknownBlock", "Not a block: {0}", g.blockId());
                }
            }
            case JobSpec.Stash s -> {
                if (!s.place().dimension().equals(here)) {
                    return JelloText.t("ai.goto.otherDimension", "That place is in another dimension");
                }
            }
            case JobSpec.Trade t -> {
                if (this.legit()) {
                    return JelloText.t("ai.trade.notLegit", "Trading runs in Jello, not in Jello Legit");
                }
            }
            case JobSpec.Sort s -> {
                return this.legit() ? notInLegit() : com.mentalfrostbyte.jello.ai.storage.Storage.room() == null
                        ? com.mentalfrostbyte.jello.ai.storage.Storage.noRoom() : null;
            }
            case JobSpec.Restock r -> {
                return this.legit() ? notInLegit() : r.keep().isEmpty() && this.keepList().isEmpty() ? RestockJob.noList() : null;
            }
            case JobSpec.Goal g -> {
                if (this.legit()) {
                    return JelloText.t("ai.goal.notLegit", "Goals run in Jello, not in Jello Legit");
                }
                if ((g.item().isEmpty() || GoalPlan.target(g.item()) == null) && (g.task() == null || !GoalAgent.ready())) {
                    return g.task() != null
                            ? JelloText.t("ai.agent.needsModel", "This goal needs Tell Jello's model to plan it: set it up in Tell Jello")
                            : JelloText.t("ai.goal.cantPlan", "Jello can't plan for that item");
                }
                if (g.chest() != null && !g.chest().dimension().equals(here)) {
                    return JelloText.t("ai.goto.otherDimension", "That place is in another dimension");
                }
            }
            case JobSpec.Fly f -> {
                if (!f.dimension().equals(here)) {
                    return JelloText.t("ai.goto.otherDimension", "That place is in another dimension");
                }
                if (!ElytraFlight.get().ready()) {
                    return Objects.requireNonNullElse(ElytraFlight.get().unavailableReason(),
                            JelloText.t("ai.fly.notReady", "Can't fly there now"));
                }
            }
            default -> {
            }
        }
        return null;
    }

    private static String notInLegit() {
        return JelloText.t("ai.storage.notLegit", "Sorting and restocking run in Jello, not in Jello Legit");
    }

    /** The job that waits while the bag is restocked for it, or null. */
    private @Nullable Waiting waiting;

    private record Waiting(long id, JobSpec spec, Origin origin, boolean fromQueue) {
    }

    java.util.Map<String, Integer> keepList() {
        var store = com.mentalfrostbyte.jello.ai.storage.StorageStore.current();
        return store == null ? java.util.Map.of() : store.keep();
    }

    /** The player switched it on, the job is work and not just a walk, and a known chest has something that is missing. */
    private boolean restockFirst(JobSpec spec, boolean guide) {
        var store = com.mentalfrostbyte.jello.ai.storage.StorageStore.current();
        LocalPlayer player = Minecraft.getInstance().player;
        boolean work = spec instanceof JobSpec.Mine || spec instanceof JobSpec.Area || spec instanceof JobSpec.Farm || spec instanceof JobSpec.Fill
                || spec instanceof JobSpec.Build || spec instanceof JobSpec.Goal || spec instanceof JobSpec.Explore;
        return work && !guide && !this.legit() && player != null && store != null && store.restockFirst() && RestockJob.worthIt(player, store.keep());
    }

    private void begin(long id, JobSpec spec, Origin origin, boolean guide, boolean fromQueue) {
        this.logOffAtMs = 0L;
        if (this.restockFirst(spec, guide)) {
            this.run(this.nextId++, new JobSpec.Restock(List.of(), com.mentalfrostbyte.jello.ai.storage.Storage.is(
                    com.mentalfrostbyte.jello.ai.storage.StorageSwitch.PUT_AWAY)), origin, false, fromQueue);
            this.waiting = new Waiting(id, spec, origin, fromQueue);
            return;
        }
        this.run(id, spec, origin, guide, fromQueue);
    }

    private void run(long id, JobSpec spec, Origin origin, boolean guide, boolean fromQueue) {
        if (this.job != null) {
            this.finish(JobRecord.Outcome.STOPPED, JelloText.t("ai.end.replaced", "Another job started"), false);
        }
        LocalPlayer player = Minecraft.getInstance().player;
        this.jobId = id;
        this.origin = origin;
        this.guide = guide;
        this.fromQueue = fromQueue;
        this.againstRules = this.permission(spec.activity()).value() == Permission.Value.AGAINST_RULES;
        this.startedAtMs = System.currentTimeMillis();
        this.finished = null;
        this.finishedFarming = null;
        this.finishedGoal = null;
        this.deadSince = -1;
        this.safetyStop = null;
        this.stuck = null;
        this.choices = List.of();
        this.pausedBy = null;
        this.toolSwaps = 0;
        this.safetyStops = 0;
        this.walked = 0;
        this.trail.clear();
        this.lastFeet = Long.MIN_VALUE;
        this.monitor.clear();
        this.fighter.forget();
        this.nextEvade = 0;
        // What the job before said is not this one's.
        this.message = null;
        this.executor.takeBroken();
        if (player != null) {
            this.senses.start(player, spec instanceof JobSpec.Farm);
        }
        this.job = this.create(spec);
        this.midway.clear();
        this.noFallFailed = false;
        this.executor.forgetBucket();
        this.phase = AiStatus.Phase.PLANNING;
        this.listeners.forEach(l -> l.jobStarted(id, spec));
        this.refresh(true);
    }

    private Job create(JobSpec spec) {
        return switch (spec) {
            case JobSpec.GoTo g -> new WalkJobs.GoTo(this, g);
            case JobSpec.GoToBlock g -> new WalkJobs.GoToBlock(this, g);
            case JobSpec.Follow f -> new WalkJobs.Follow(this, f);
            case JobSpec.Explore e -> new WalkJobs.Explore(this, e);
            case JobSpec.Mine m -> new DigJob(this, m.pattern() == JobSpec.Pattern.NEAREST_KNOWN && this.legit()
                    ? new JobSpec.Mine(m.blocks(), m.quantity(), JobSpec.Pattern.SEEN, m.y(), m.branchEvery(),
                    m.branchLength(), m.width(), m.height(), m.facing(), m.keepOtherOres(), m.rules(), m.label()) : m);
            case JobSpec.Area a -> new DigJob(this, a);
            case JobSpec.Stash s -> new StashJob(this, s);
            case JobSpec.Sort s -> new SortJob(this, s);
            case JobSpec.Restock r -> new RestockJob(this, r);
            case JobSpec.Fly f -> new FlyJob(this, f);
            case JobSpec.Farm f -> this.guide ? new FarmGuideJob(this, f) : new FarmJob(this, f);
            case JobSpec.Build b -> b.change() != null ? new SchematicChangeJob(this, b) : b.gather() ? new GatherJob(this, b) : new BuildJob(this, b, false);
            case JobSpec.Design d -> throw new IllegalStateException("A design is no job"); // start and enqueue take it first
            case JobSpec.Fill f -> new BuildJob(this, f, false);
            case JobSpec.Goal g -> new GoalJob(this, g);
            case JobSpec.Trade t -> new TradeJob(this, t);
        };
    }

    // ---- what goals ask of the engine (CR-B5-AI-GOAL) ----

    /** A job a goal runs as one of its steps. */
    Job goalChild(JobSpec spec) {
        return spec instanceof JobSpec.Build b && !b.gather() && b.change() == null || spec instanceof JobSpec.Fill ? new BuildJob(this, spec, true) : this.create(spec);
    }

    @Nullable BlockPos homeHere() {
        return this.homePos();
    }

    /** A goal's hunt: the fighter takes on {@code prey}. False where Jello AI may not hit anything. */
    boolean huntDown(LocalPlayer player, Mob prey) {
        Job job = this.job;
        ServerRules.Verdict verdict = ServerLocks.aiVerdict("JelloAiFight");
        if (job == null || this.legit() || verdict != null && verdict.kind() == ServerRules.Kind.BANNED) {
            return false;
        }
        if (!this.fighter.busy()) {
            this.hold(job);
            this.fight(player, prey, true);
        }
        return true;
    }

    /** Throws out the stacks of {@code junk} that came since {@code had} (a goal with no chest and a full bag); how many. */
    int dropJunk(LocalPlayer player, List<String> junk, Bag.Had had) {
        if (player.containerMenu != player.inventoryMenu) {
            return 0;
        }
        int[] slots = Bag.droppable(player.getInventory(), Set.copyOf(junk), Set.of(), had);
        for (int index : slots) {
            int slot = index < 9 ? 36 + index : index;
            com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil.click(player.inventoryMenu.containerId, slot, 1,
                    net.minecraft.world.inventory.ContainerInput.THROW);
        }
        return slots.length;
    }

    /** The goal is done: log off at the next frame ({@link #frame}). */
    void logOffSoon() {
        this.logOffPending = true;
    }

    /** Once a frame, outside the tick: a goal's log off (as the pause screen does it). */
    public void frame() {
        if (this.logOffAtMs > 0L && System.currentTimeMillis() >= this.logOffAtMs) {
            this.logOffPending = true;
        }
        if (!this.logOffPending) {
            return;
        }
        this.logOffPending = false;
        this.logOffAtMs = 0L;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        boolean local = mc.isLocalServer();
        mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
        mc.gui.setScreen(local ? new net.minecraft.client.gui.screens.TitleScreen()
                : new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(new net.minecraft.client.gui.screens.TitleScreen()));
    }

    /** Writes a goal's night log to {@code jello/ai/nights/<date time>.txt}, to read in the morning. */
    void saveNightLog(JobSpec.Goal goal, List<AiStatus.GoalLog> log) {
        java.nio.file.Path dir = this.nights;
        if (dir == null || log.isEmpty()) {
            return;
        }
        java.time.format.DateTimeFormatter file = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm");
        java.time.format.DateTimeFormatter line = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        StringBuilder out = new StringBuilder(goal.label()).append(System.lineSeparator()).append(System.lineSeparator());
        for (AiStatus.GoalLog entry : log) {
            out.append(java.time.Instant.ofEpochMilli(entry.atMs()).atZone(zone).format(line)).append("  ")
                    .append(entry.text()).append(System.lineSeparator());
        }
        try {
            java.nio.file.Files.createDirectories(dir);
            String name = java.time.Instant.ofEpochMilli(log.get(0).atMs()).atZone(zone).format(file) + ".txt";
            java.nio.file.Files.writeString(dir.resolve(name), out.toString());
        } catch (java.io.IOException | RuntimeException ignored) {
            // A log that can't be written is still in the Hub.
        }
    }

    /** The job can't go on and waits for the player's answer. */
    private void ask(Job job, AiStatus.Stuck stuck) {
        this.stuck = stuck;
        this.choices = this.queue.waitsFor(job.spec) ? JobQueue.withNextJob(job.stuckChoices()) : job.stuckChoices();
        this.stuckAt = this.ticks;
        this.setPhase(AiStatus.Phase.STUCK);
    }

    /**
     * Ends the job: into history, to the listeners. {@code next}: then what comes after it (going home when the job
     * says so, the next queued job, or the queue's end).
     */
    private void finish(JobRecord.Outcome outcome, @Nullable String reason, boolean next) {
        Job job = this.job;
        if (job == null) {
            return;
        }
        this.endErrand();
        this.errandsFailed.clear();
        job.end();
        this.executor.stop();
        if (this.eating) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                this.eater.stop(player, this.executor.input());
            }
            this.eating = false;
        }
        if (this.flee != null) {
            this.flee.stop();
            this.flee = null;
        }
        this.takeOver();
        this.stopAfter = false;
        this.endHunt();
        LocalPlayer fighting = Minecraft.getInstance().player;
        if (fighting != null) {
            this.fighter.stop(fighting, this.executor.input());
        }
        this.finishedGoal = job.goalRun();
        this.deadSince = -1;
        JobRecord record = new JobRecord(this.jobId, job.spec, outcome, reason, NAME, this.startedAtMs,
                System.currentTimeMillis(), this.dimension(), this.walked, job.loot(), job.mining(), List.copyOf(this.trail),
                this.origin);
        this.history.add(record);
        this.finishedFarming = job.farming();
        this.job = null;
        this.finished = record;
        this.safetyStop = null;
        this.stuck = null;
        this.choices = List.of();
        this.pausedBy = null;
        this.guide = false;
        this.againstRules = false;
        this.phase = AiStatus.Phase.DONE;
        this.route = RouteView.NONE;
        this.listeners.forEach(l -> l.jobFinished(record));
        this.refresh(true);
        Waiting waits = this.waiting;
        this.waiting = null;
        if (next && waits != null) {
            StartResult check = this.admit(waits.spec());
            if (check.outcome() == StartResult.Outcome.STARTED) {
                this.run(waits.id(), waits.spec(), waits.origin(), false, waits.fromQueue());
                return;
            }
            this.message(check.reason());
        }
        if (next) {
            this.after(job.spec, outcome);
        }
    }

    private void after(JobSpec spec, JobRecord.Outcome outcome) {
        Origin origin = this.origin;
        MineRules rules = spec instanceof JobSpec.Mine m ? m.rules() : spec instanceof JobSpec.Area a ? a.rules() : null;
        if (outcome == JobRecord.Outcome.DONE && rules != null && rules.whenDone() == MineRules.WhenDone.GO_HOME
                && this.startHome(origin)) {
            return;
        }
        if (outcome == JobRecord.Outcome.DONE && rules != null && rules.whenDone() == MineRules.WhenDone.STAY) {
            return;
        }
        if (outcome == JobRecord.Outcome.DONE && rules != null && rules.whenDone() == MineRules.WhenDone.LOG_OFF) {
            this.logOffAtMs = System.currentTimeMillis() + 10_000L;
            this.message(JelloText.t("ai.logOff.soon", "Logging off in 10 seconds. Start or stop anything to stay."));
            return;
        }
        QueuedJob next = this.queue.poll();
        if (next != null) {
            this.listeners.forEach(AiListener::queueChanged);
            StartResult check = this.admit(next.spec());
            if (check.outcome() == StartResult.Outcome.STARTED || check.outcome() == StartResult.Outcome.GUIDING) {
                this.begin(next.id(), next.spec(), next.origin(), check.outcome() == StartResult.Outcome.GUIDING, true);
            } else {
                this.message(check.reason() != null ? check.reason() : JelloText.t("ai.queue.skipped", "Skipped a queued job"));
            }
            return;
        }
        if (this.fromQueue && this.settings.queueEnd() == AiSettings.QueueEnd.GO_HOME && !(spec instanceof JobSpec.GoTo)) {
            this.startHome(origin);
        }
    }

    private boolean startHome(Origin origin) {
        BlockPos home = this.homePos();
        ResourceKey<Level> dimension = this.dimension();
        if (home == null || dimension == null) {
            return false;
        }
        JobSpec.GoTo go = JobSpec.GoTo.near(home, dimension, JelloText.t("ai.home", "Home"));
        this.begin(this.nextId++, go, origin, false, false);
        return true;
    }

    private @Nullable BlockPos homePos() {
        ResourceKey<Level> dimension = this.dimension();
        Function<ResourceKey<Level>, @Nullable BlockPos> home = this.home;
        return home == null || dimension == null ? null : home.apply(dimension);
    }

    // =================================================================================================================
    // Pause, stop, choices
    // =================================================================================================================

    @Override
    public void pause() {
        if (this.keepAway.on()) {
            this.takeOver();
            return;
        }
        Job job = this.job;
        if (job == null || this.phase != AiStatus.Phase.RUNNING && this.phase != AiStatus.Phase.PLANNING
                && this.phase != AiStatus.Phase.GUIDING) {
            return;
        }
        if (!job.canPause()) {
            this.message(JelloText.t("ai.fly.noPause", "Can't pause a flight: Stop ends it"));
            this.refresh(true);
            return;
        }
        this.hold(job);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            this.endFight(player);
        }
        this.pausedBy = PausedBy.PLAYER;
        this.pausedAt = this.ticks;
        this.setPhase(AiStatus.Phase.PAUSED);
    }

    @Override
    public void resume() {
        Job job = this.job;
        if (job == null || this.phase != AiStatus.Phase.PAUSED) {
            return;
        }
        this.pausedBy = null;
        this.message = null;
        this.carryOn(job);
        this.setPhase(this.guide ? AiStatus.Phase.GUIDING : AiStatus.Phase.RUNNING);
    }

    @Override
    public void togglePause() {
        if (this.isPaused()) {
            this.resume();
        } else {
            this.pause();
        }
    }

    @Override
    public boolean isPaused() {
        return this.phase == AiStatus.Phase.PAUSED;
    }

    @Override
    public void stop() {
        this.logOffAtMs = 0L;
        boolean cleared = this.queue.clear();
        this.finish(JobRecord.Outcome.STOPPED, null, false);
        if (cleared) {
            this.listeners.forEach(AiListener::queueChanged);
        }
    }

    /**
     * Ends the running job only (the pathing service's cancel): the queue stays and nothing from it starts. {@code arrived}:
     * the goto it ran for got there first, so the job counts as done.
     */
    public void stopJob(boolean arrived) {
        this.finish(arrived ? JobRecord.Outcome.DONE : JobRecord.Outcome.STOPPED, null, false);
    }

    @Override
    public void skipToNext() {
        if (this.job == null || this.choose(AiChoice.NEXT_JOB)) {
            return;
        }
        this.finish(JobRecord.Outcome.STOPPED, JelloText.t("ai.end.skipped", "Skipped"), false);
        this.after(Objects.requireNonNull(this.finished).spec(), JobRecord.Outcome.STOPPED);
    }

    /**
     * The world must not stop for a screen or a window in the background (CR-B5-AI-SCREENS): a job plans or works, or it
     * is stuck and answers by itself soon. A paused job, a question to the player and a guide line pause as vanilla does.
     */
    public boolean keepsWorldRunning() {
        Job job = this.job;
        return job != null && (keepsWorldRunning(this.phase, job.autoAnswer() != null)
                || job.unattended() && (this.phase == AiStatus.Phase.SAFETY_STOP || this.deadSince >= 0));
    }

    static boolean keepsWorldRunning(AiStatus.Phase phase, boolean answersItself) {
        return switch (phase) {
            case PLANNING, RUNNING -> true;
            case STUCK -> answersItself;
            default -> false;
        };
    }

    /** A block is being broken: vanilla must not abort it because the attack key is up ({@code BreakHold}). */
    public boolean breaking() {
        Job job = this.job;
        return job != null && (this.executor.breaking() || job.breaking());
    }

    /** Stuck long enough with nobody answering: the job's own answer, and a toast that says so. */
    private void autoAnswer() {
        Job job = this.job;
        if (job == null || !autoAnswerDue(this.stuckAt, this.ticks)) {
            return;
        }
        AiChoice auto = job.autoAnswer();
        long id = this.jobId;
        String why = job.autoAnswerWhy();
        if (auto != null && this.choices.contains(auto) && this.choose(auto)) {
            this.message(why);
            this.listeners.forEach(l -> l.autoAnswered(id, auto, why));
        }
    }

    /** Stuck since {@code stuckAt} (engine ticks), it is {@code now}: time for a job's own answer. */
    static boolean autoAnswerDue(long stuckAt, long now) {
        return now - stuckAt >= AUTO_ANSWER_TICKS;
    }

    @Override
    public boolean choose(AiChoice choice) {
        Job job = this.job;
        if (job == null || !this.choices.contains(choice)) {
            return false;
        }
        long answered = this.jobId;
        this.listeners.forEach(l -> l.answered(answered, choice));
        this.choices = List.of();
        this.takeOver();
        this.safetyStop = null;
        String why = this.stuck != null ? this.stuck.reason() : null;
        this.stuck = null;
        switch (choice) {
            case NEXT_JOB -> this.finish(JobRecord.Outcome.FAILED, why, true);
            case STOP -> this.finish(JobRecord.Outcome.STOPPED, null, false);
            case GO_HOME -> {
                Origin origin = this.origin;
                this.finish(JobRecord.Outcome.STOPPED, JelloText.t("ai.end.wentHome", "Went home"), false);
                this.startHome(origin);
            }
            case RESUME -> {
                this.carryOn(job);
                this.setPhase(this.guide ? AiStatus.Phase.GUIDING : AiStatus.Phase.RUNNING);
            }
            case DIG_AROUND -> {
                job.digAround();
                this.setPhase(AiStatus.Phase.RUNNING);
            }
            case GUIDE_ME -> {
                this.guide = true;
                job.choose(choice);
                this.setPhase(AiStatus.Phase.GUIDING);
            }
            default -> {
                // SEAL_AND_GO, RETRY, ALLOW_BREAKING
                if (!job.choose(choice)) {
                    this.carryOn(job);
                }
                this.setPhase(this.guide ? AiStatus.Phase.GUIDING : AiStatus.Phase.RUNNING);
            }
        }
        this.refresh(true);
        return true;
    }

    @Override
    public boolean stashNow() {
        Job job = this.job;
        return job != null && this.status.active() && job.stashNow();
    }

    @Override
    public void dismiss() {
        if (this.phase == AiStatus.Phase.DONE) {
            this.phase = AiStatus.Phase.IDLE;
            this.finished = null;
            this.finishedFarming = null;
            this.finishedGoal = null;
            this.refresh(true);
        }
    }

    // =================================================================================================================
    // Status and route
    // =================================================================================================================

    private void setPhase(AiStatus.Phase phase) {
        if (this.phase != phase) {
            this.phase = phase;
            this.refresh(true);
        }
    }

    private void refresh(boolean now) {
        if (!now && this.ticks % REFRESH_TICKS != 0) {
            return;
        }
        if (this.message != null && this.ticks > this.messageUntil) {
            this.message = null;
        }
        Job job = this.job;
        LocalPlayer player = Minecraft.getInstance().player;
        AiStatus next;
        if (job == null) {
            next = this.phase == AiStatus.Phase.DONE && this.finished != null
                    ? new AiStatus(AiStatus.Phase.DONE, this.finished.id(), this.finished.spec(), NAME, AiStatus.StepKind.NONE,
                    0, 0, -1, -1, 0, 0, this.startedAtMs, this.finished.reason(), null, null, null, null, this.finished,
                    false, List.of(), this.finishedFarming, this.finishedGoal)
                    : AiStatus.IDLE;
            if (next.phase() == AiStatus.Phase.IDLE) {
                this.phase = AiStatus.Phase.IDLE;
            }
        } else {
            this.route = this.errand != null ? this.errand.route() : job.route();
            if (job.usesSupplies() && player != null && (this.supplies == null || this.ticks % 20 == 0 || now)) {
                this.supplies = Bag.supplies(player.getInventory(), this.legit());
            }
            String message = this.message;
            if (message == null && this.phase == AiStatus.Phase.SAFETY_STOP && this.safetyStop != null) {
                message = this.retreat != null ? this.safetyStop.detail() : new Verdict(Verdict.Kind.STOP, this.safetyStop.reason()).message();
            }
            if (message == null && this.phase == AiStatus.Phase.STUCK && this.stuck != null) {
                message = this.stuck.reason();
            }
            int eta = job.etaTicks();
            next = new AiStatus(this.phase, this.jobId, job.spec, NAME, job.stepKind(), job.step(), job.steps(),
                    eta >= 0 ? eta : eta == Job.NO_ETA ? -1 : this.route.etaTicks(), job.remaining(), this.route.toBreak().size(), this.route.toPlace().size(),
                    this.startedAtMs, message, job.mining(), job.usesSupplies() ? this.supplies : null, this.safetyStop,
                    this.stuck, null, this.againstRules, this.choices, job.farming(), job.goalRun(), job.building());
        }
        AiStatus previous = this.status;
        if (!previous.equals(next)) {
            this.status = next;
            this.listeners.forEach(l -> l.statusChanged(previous, next));
        }
    }

    @Override
    public AiStatus status() {
        return this.status;
    }

    @Override
    public RouteView route() {
        return this.job != null ? this.route : RouteView.NONE;
    }

    @Override
    public void addListener(AiListener listener) {
        this.listeners.add(listener);
    }

    @Override
    public void removeListener(AiListener listener) {
        this.listeners.remove(listener);
    }

    @Override
    public boolean available() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.level != null;
    }

    @Override
    public @Nullable String unavailableReason() {
        return this.available() ? null : JelloText.t("ai.engine.noWorld", "Join a world first");
    }

    @Override
    public boolean legit() {
        Client client = Client.getInstance();
        return client != null && client.clientMode == ClientMode.LEGIT;
    }

    // =================================================================================================================
    // Preview
    // =================================================================================================================

    @Override
    public void preview(JobSpec spec) {
        this.cancelPreviewJob();
        if (this.previewSpec instanceof JobSpec.Fly && !(spec instanceof JobSpec.Fly)) {
            ElytraFlight.get().cancelPreview();
        }
        this.previewSpec = spec;
        this.previewRoute = RouteView.NONE;
        if (this.available() && this.invalid(spec) == null) {
            if (spec instanceof JobSpec.GoTo || spec instanceof JobSpec.GoToBlock || spec instanceof JobSpec.Stash) {
                boolean wasGuide = this.guide;
                this.guide = true;
                this.previewJob = this.create(spec);
                this.guide = wasGuide;
            } else if (spec instanceof JobSpec.Area a) {
                long c1 = Pos.pack(a.corner1().getX(), a.corner1().getY(), a.corner1().getZ());
                long c2 = Pos.pack(a.corner2().getX(), a.corner2().getY(), a.corner2().getZ());
                AreaPattern pattern = new AreaPattern(c1, c2, this.feet(), a.staircase(), a.order() == JobSpec.AreaOrder.COLUMNS);
                this.previewRoute = RouteBuild.view(RouteView.State.READY, this.dimension(), this.feet(), List.of(), 0, null,
                        null, null, List.of(), pattern, List.of(), List.of(), null, 0, null, null);
            } else if (spec instanceof JobSpec.Farm f) {
                // No route: a farm walks to whichever ripe crop is nearest. The nearest ones are marked.
                LocalPlayer player = Minecraft.getInstance().player;
                this.previewRoute = new RouteView(RouteView.State.READY, this.dimension(), List.of(), List.of(), 0,
                        player == null ? List.of() : FarmScan.ripe(f, player.blockPosition(), FarmJob.MARKS), List.of(), null, List.of(),
                        List.of(), null, List.of(), -1, -1, 0, 0, false, false, 0, null, null);
            } else if (spec instanceof JobSpec.Fly f) {
                // The autopilot draws the flight; Jello AI the walk to a high take-off spot, when there is one.
                ElytraFlight flight = ElytraFlight.get();
                flight.preview(f.pos(), f.yKnown(), f.dimension(), f.label(), f.takeOff());
                BlockPos spot = f.takeOff() == ElytraFlight.TakeOff.HIGH_SPOT_FIRST ? flight.takeOffSpot(f.pos(), f.dimension()) : null;
                if (spot != null) {
                    boolean wasGuide = this.guide;
                    this.guide = true;
                    this.previewJob = this.create(new JobSpec.GoTo(spot, f.dimension(), true, f.label(),
                            JobSpec.Precision.EXACT, 0, false, false));
                    this.guide = wasGuide;
                } else {
                    this.previewRoute = RouteBuild.view(RouteView.State.READY, this.dimension(), this.feet(), List.of(), 0,
                            null, null, null, List.of(), null, List.of(), List.of(), null, 0, null, null);
                }
            }
        }
        RouteView view = this.previewRoute;
        this.listeners.forEach(l -> l.previewChanged(view));
    }

    private void tickPreview() {
        Job preview = this.previewJob;
        if (preview == null) {
            return;
        }
        boolean wasGuide = this.guide;
        this.guide = true;
        Trip trip = preview.trip();
        if (trip == null) {
            // Go to a block: the job picks its block first.
            preview.tick();
            trip = preview.trip();
        } else if (trip.state() == Trip.State.PLANNING) {
            trip.tick();
        }
        this.guide = wasGuide;
        if (trip != null && trip.state() != Trip.State.PLANNING) {
            RouteView view = preview.route();
            this.previewRoute = view;
            this.previewJob = null;
            this.listeners.forEach(l -> l.previewChanged(view));
        }
    }

    private void cancelPreviewJob() {
        Job preview = this.previewJob;
        if (preview != null) {
            Trip trip = preview.trip();
            if (trip != null) {
                trip.stop();
            }
            this.previewJob = null;
        }
    }

    @Override
    public RouteView previewRoute() {
        return this.previewRoute;
    }

    @Override
    public @Nullable JobSpec previewSpec() {
        return this.previewSpec;
    }

    @Override
    public StartResult goPreview() {
        JobSpec spec = this.previewSpec;
        if (spec == null) {
            return StartResult.refused(JelloText.t("ai.preview.none", "Nothing to start"));
        }
        StartResult result = this.start(spec);
        if (result.outcome() == StartResult.Outcome.STARTED || result.outcome() == StartResult.Outcome.GUIDING) {
            this.cancelPreview();
        }
        return result;
    }

    @Override
    public StartResult queuePreview() {
        JobSpec spec = this.previewSpec;
        if (spec == null) {
            return StartResult.refused(JelloText.t("ai.preview.none", "Nothing to start"));
        }
        StartResult result = this.enqueue(spec);
        if (result.outcome() != StartResult.Outcome.REFUSED && result.outcome() != StartResult.Outcome.NEEDS_ANSWER) {
            this.cancelPreview();
        }
        return result;
    }

    @Override
    public void cancelPreview() {
        this.cancelPreviewJob();
        if (this.previewSpec instanceof JobSpec.Fly) {
            ElytraFlight.get().cancelPreview();
        }
        boolean had = this.previewSpec != null || this.previewRoute != RouteView.NONE;
        this.previewSpec = null;
        this.previewRoute = RouteView.NONE;
        if (had) {
            this.listeners.forEach(l -> l.previewChanged(RouteView.NONE));
        }
    }

    @Override
    public Estimate estimate(JobSpec spec) {
        if (spec instanceof JobSpec.Fly) {
            // ElytraFlight.estimate has the flight's numbers.
            return Estimate.UNKNOWN;
        }
        if (spec.equals(this.previewSpec) && this.previewRoute.state() == RouteView.State.READY) {
            RouteView r = this.previewRoute;
            int lava = 0;
            for (RouteDetail.Hazard h : r.detail().hazards()) {
                lava += h.kind() == RouteDetail.Hazard.Kind.LAVA ? 1 : 0;
            }
            boolean exact = r.rough().isEmpty() && !(spec instanceof JobSpec.Area);
            if (spec instanceof JobSpec.Area a) {
                return areaEstimate(a);
            }
            return new Estimate(r.toBreak().size(), r.etaTicks(), r.toBreak().size(), lava, r.toPlace().size(), exact);
        }
        if (spec instanceof JobSpec.Area a) {
            return areaEstimate(a);
        }
        if (spec instanceof JobSpec.Fill f && this.invalid(f) == null) {
            ClientLevel level = Minecraft.getInstance().level;
            FillPlan plan = level == null ? null : FillPlan.of(f, level, this::liveEntry);
            if (plan == null) {
                return Estimate.UNKNOWN;
            }
            FillLook look = FillLook.of(plan, level, this::liveEntry);
            return new Estimate(look.toBreak(), look.etaTicks(), (int) look.toBreak(), 0, (int) look.toPlace(), false);
        }
        if (spec instanceof JobSpec.Mine m && m.quantity() > 0) {
            return new Estimate(m.quantity(), -1, m.quantity(), 0, 0, false);
        }
        return Estimate.UNKNOWN;
    }

    /** Counts blocks, not the air in the box. */
    private static Estimate areaEstimate(JobSpec.Area area) {
        AreaLook look = AreaLook.of(area, true);
        return new Estimate(look.blocks(), look.etaTicks(), look.blocks(), look.lava(), 0, false);
    }

    /** Rough per-block numbers for estimates without a plan. */
    private static final class Costs {
        static final double BREAK = 8;
        static final double WALK = 4.6;
    }

    // =================================================================================================================
    // Queue, history, known blocks
    // =================================================================================================================

    @Override
    public List<QueuedJob> queue() {
        return this.queue.list();
    }

    @Override
    public boolean removeQueued(long id) {
        boolean removed = this.queue.remove(id);
        if (removed) {
            this.listeners.forEach(AiListener::queueChanged);
        }
        return removed;
    }

    @Override
    public boolean moveQueued(long id, int index) {
        boolean moved = this.queue.move(id, index);
        if (moved) {
            this.listeners.forEach(AiListener::queueChanged);
        }
        return moved;
    }

    @Override
    public void clearQueue() {
        if (this.queue.clear()) {
            this.listeners.forEach(AiListener::queueChanged);
        }
    }

    @Override
    public List<JobRecord> history() {
        return this.history.list();
    }

    // ---- what the report needs (CR-B5-AI-REPORT) ----

    /** Another world: its history starts empty; {@link #historyFrom} brings what was kept. */
    public void clearHistory() {
        this.history.clear();
    }

    /** Jobs kept from before, most recent first, behind the ones already here. Returns them with their ids of this start. */
    public List<JobRecord> historyFrom(List<JobRecord> older) {
        List<JobRecord> out = new ArrayList<>(older.size());
        for (JobRecord r : older) {
            out.add(new JobRecord(this.nextId++, r.spec(), r.outcome(), r.reason(), r.engine(), r.startedAtMs(), r.endedAtMs(),
                    r.dimension(), r.walked(), r.loot(), r.mining(), r.route(), r.origin()));
        }
        this.history.addOlder(out);
        return out;
    }

    /** Who asked for the running (or last) job. */
    public Origin origin() {
        return this.origin;
    }

    /** Items by id in the player's main and hotbar slots; empty without a player. */
    public static Map<String, Integer> bag() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? Map.of() : Bag.counts(player.getInventory());
    }

    @Override
    public StartResult runAgain(long recordId) {
        JobRecord record = this.history.find(recordId);
        if (record == null) {
            return StartResult.refused(JelloText.t("ai.history.gone", "That job is no longer in the history"));
        }
        return this.start(record.spec(), record.origin());
    }

    @Override
    public Known known(String blockId) {
        this.known.want(List.of(blockId));
        this.knownUntil = this.ticks + 200;
        return this.available() ? this.known.known(blockId, this.feet(), this.seenOrNull()) : Known.NONE;
    }

    @Override
    public Map<String, Known> known(List<String> blockIds) {
        Map<String, Known> out = new HashMap<>();
        for (String id : blockIds) {
            out.put(id, this.known(id));
        }
        return out;
    }

    @Override
    public @Nullable LookTarget lookTarget(int maxDistance) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            return null;
        }
        HitResult hit = player.pick(maxDistance, 1.0f, false);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos pos = block.getBlockPos();
        BlockPos stand = pos.relative(block.getDirection());
        String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
        return new LookTarget(pos, stand, id, level.dimension(), Math.sqrt(player.getEyePosition().distanceToSqr(hit.getLocation())));
    }

    // =================================================================================================================
    // Engines and rules
    // =================================================================================================================

    @Override
    public AiSettings settings() {
        return this.settings;
    }

    @Override
    public List<EngineCard> engines() {
        McNavWorld.Stats stats = McNavWorld.get().stats();
        EngineCard.State state = this.job != null ? EngineCard.State.IN_USE : EngineCard.State.READY;
        BaritoneProbe.Result baritone = baritone();
        EngineCard.State other;
        if (!baritone.usable()) {
            other = EngineCard.State.NOT_INSTALLED;
        } else if (this.legit()) {
            other = EngineCard.State.OFF_HERE;
        } else {
            other = this.baritoneChosen() ? EngineCard.State.READY : EngineCard.State.STANDBY;
        }
        return List.of(
                new EngineCard(AiSettings.Engine.JELLO_AI, NAME, VERSION, true, state, stats.bytes(), stats.fineColumns(),
                        this.lastPlanMs, this.lastPlanBlocks),
                new EngineCard(AiSettings.Engine.BARITONE, "Baritone", baritone.usable() ? baritone.version() : null, false, other,
                        0, 0, -1, 0));
    }

    /** Plan 5's table: who does each kind of work now, and who would without the Baritone add-on. */
    @Override
    public EngineCard.Assignment assignment(EngineCard.Capability capability) {
        boolean baritone = baritone().usable() && !this.legit();
        boolean chosen = this.baritoneChosen();
        boolean jelloOnly = this.settings.engine() == AiSettings.Engine.JELLO_AI;
        EngineCard.Doer now = switch (capability) {
            case GOTO, MINE, AREA, CONSOLE -> chosen ? EngineCard.Doer.BARITONE : EngineCard.Doer.JELLO_AI;
            case FARM -> EngineCard.Doer.JELLO_AI; // a Farm job is always Jello AI's (create)
            case BUILD -> baritone && !jelloOnly ? EngineCard.Doer.BARITONE : EngineCard.Doer.PRINTER;
            case ELYTRA -> baritone && !jelloOnly ? EngineCard.Doer.BARITONE : EngineCard.Doer.JELLO_AI;
        };
        EngineCard.Doer without = switch (capability) {
            case GOTO, MINE, AREA, FARM, CONSOLE, ELYTRA -> EngineCard.Doer.JELLO_AI;
            case BUILD -> EngineCard.Doer.PRINTER;
        };
        return new EngineCard.Assignment(now, without);
    }

    private static BaritoneProbe.@Nullable Result baritoneProbe;

    /** Whether the Baritone add-on is there (checked once: mods don't come and go while the game runs). */
    private static BaritoneProbe.Result baritone() {
        if (baritoneProbe == null) {
            baritoneProbe = BaritoneProbe.check();
        }
        return baritoneProbe;
    }

    /** Baritone walks and digs: installed, not Jello Legit, and picked in Settings › Engine. */
    private boolean baritoneChosen() {
        return baritone().usable() && !this.legit() && (this.settings.engine() == AiSettings.Engine.BARITONE
                || this.settings.engine() == AiSettings.Engine.AUTO && this.settings.preferBaritone());
    }

    /** Development runs: this world counts as a server whose rules ban bots. It only ever takes permissions away. */
    private boolean devBanned;

    public void devBanned(boolean banned) {
        this.devBanned = banned;
    }

    @Override
    public Permission permission(Permission.Activity activity) {
        if (this.devBanned) {
            return ServerAnswer.of(activity, this.legit(), new ServerRules.Verdict(ServerRules.Kind.BANNED, "Development run", false),
                    "dev.example.net", null, false);
        }
        String host = host();
        ServerRules.Verdict verdict = ServerLocks.aiVerdict(switch (activity) {
            case WALK -> "JelloAiWalk";
            case MINE -> "JelloAiMine";
            case FARM -> "JelloAiFarm";
        });
        ServerData data = Minecraft.getInstance().getCurrentServer();
        if (host == null || verdict == null && (!this.legit() || data != null && data.isLan())) {
            return Permission.ALLOWED;
        }
        ServerRules.Server server = data != null ? ServerRules.server(data.ip) : null;
        return ServerAnswer.of(activity, this.legit(), verdict, server != null ? server.name() : host,
                this.settings.serverAnswers().get(host), this.acknowledgedThisSession.contains(host)
                        || Boolean.TRUE.equals(this.settings.rulesAcknowledged().get(host)));
    }

    private static @Nullable String host() {
        Minecraft mc = Minecraft.getInstance();
        ServerData data = mc.getCurrentServer();
        return data == null || mc.isLocalServer() ? null : ServerRules.host(data.ip);
    }

    @Override
    public void answerServer(boolean allow) {
        String host = host();
        if (host != null) {
            this.settings.setServerAnswer(host, allow);
        }
    }

    @Override
    public void acknowledgeRules(boolean dontAskAgain) {
        String host = host();
        if (host == null) {
            return;
        }
        this.acknowledgedThisSession.add(host);
        if (dontAskAgain) {
            this.settings.setRulesAcknowledged(host, true);
        }
    }

    /** Runs a {@code .ai} line (board 27); replies go to chat. */
    @Override
    public boolean execute(String line) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            this.chat.accept(JelloText.t("ai.end.notInWorld", "Not in a world"));
            return false;
        }
        DesignChat.Line design = DesignChat.read(line);
        if (design != null) {
            return DesignChat.run(design, this.chat);
        }
        return AiChat.run(this, this.grammar, line, player.getBlockY(), this.chat);
    }

    @Override
    public List<String> complete(String partial) {
        return Minecraft.getInstance().player == null ? List.of()
                : DesignChat.read(partial) != null ? DesignChat.complete(partial) : this.grammar.complete(partial);
    }

    /** Where {@code .ai} replies go; chat by default. */
    public void setChat(Consumer<String> chat) {
        this.chat = Objects.requireNonNull(chat);
    }

    public static void chatLine(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui == null || mc.level == null) {
            return;
        }
        MinecraftUtil.addChatMessage(Component.literal("[" + NAME + "] ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    /** What the grammar reads from the game. */
    private final class GrammarWorld implements AiGrammar.World {
        @Override
        public List<AiGrammar.Place> places() {
            List<AiGrammar.Place> out = new ArrayList<>();
            for (Waypoint w : WaypointStore.current().all()) {
                if (w.type() == Waypoint.Type.DEATH || w.type() == Waypoint.Type.PORTAL) {
                    continue;
                }
                out.add(new AiGrammar.Place(w.name(), w.pos(), w.dim(), w.yKnown(), isHome(w)));
            }
            return out;
        }

        @Override
        public BlockPos feet() {
            LocalPlayer player = Minecraft.getInstance().player;
            return player == null ? BlockPos.ZERO : player.blockPosition();
        }

        @Override
        public ResourceKey<Level> dimension() {
            return JelloAiEngine.this.dimension();
        }

        @Override
        public List<String> players() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                return List.of();
            }
            List<String> out = new ArrayList<>();
            for (var p : mc.level.players()) {
                if (p != mc.player) {
                    out.add(p.getGameProfile().name());
                }
            }
            return out;
        }

        @Override
        public List<String> mobs() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) {
                return List.of();
            }
            Set<String> out = new java.util.TreeSet<>();
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof net.minecraft.world.entity.Mob && e.distanceToSqr(mc.player) < 64 * 64) {
                    out.add(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath());
                }
            }
            return List.copyOf(out);
        }

        @Override
        public boolean isBlock(String id) {
            return KnownBlocks.block(id) != null;
        }

        @Override
        public boolean isEntity(String id) {
            Identifier key = Identifier.tryParse(id);
            return key != null && BuiltInRegistries.ENTITY_TYPE.containsKey(key);
        }

        @Override
        public @Nullable BlockPos look() {
            LookTarget target = JelloAiEngine.this.lookTarget(128);
            return target == null ? null : target.block();
        }

        @Override
        public JobSpec.@Nullable Area selection() {
            return switch (JelloAiEngine.this.previewSpec) {
                case JobSpec.Area area -> area;
                case JobSpec.Fill f -> new JobSpec.Area(f.corner1(), f.corner2(), JobSpec.AreaOrder.LAYERS, JobSpec.Keep.ORES, false, true,
                        JelloAiEngine.this.settings.mineRules(), f.label());
                case null, default -> null;
            };
        }

        @Override
        public AiSettings settings() {
            return JelloAiEngine.this.settings;
        }

        @Override
        public JobSpec.@Nullable Place chest(boolean take, List<String> items) {
            return KnownChests.pick(take, items);
        }

        @Override
        public String storage() {
            return com.mentalfrostbyte.jello.ai.storage.Storage.label();
        }
    }

    /** The home place: one with the home icon, else one called "home". */
    static boolean isHome(Waypoint w) {
        return WaypointIcons.HOME.equals(w.icon()) || w.name().equalsIgnoreCase("home");
    }

    /** The home place in {@code dimension} from the saved places; null when there is none. */
    /**
     * Home wherever it is: the one in {@code here} first, else a waypoint with the Home icon in any dimension (the
     * overworld's first), else one named "home". For a goal that ends in another dimension than home.
     */
    public static @Nullable Waypoint homeAnywhere(@Nullable ResourceKey<Level> here) {
        Waypoint icon = null;
        Waypoint named = null;
        for (Waypoint w : WaypointStore.current().all()) {
            boolean better = here != null && w.dim().equals(here) || w.dim().equals(Level.OVERWORLD);
            if (WaypointIcons.HOME.equals(w.icon())) {
                if (here != null && w.dim().equals(here)) {
                    return w;
                }
                if (icon == null || better && !icon.dim().equals(Level.OVERWORLD)) {
                    icon = w;
                }
            } else if (w.name().equalsIgnoreCase("home") && (named == null || better)) {
                named = w;
            }
        }
        return icon != null ? icon : named;
    }

    public static @Nullable BlockPos homeIn(ResourceKey<Level> dimension) {
        BlockPos named = null;
        for (Waypoint w : WaypointStore.current().all()) {
            if (!w.dim().equals(dimension)) {
                continue;
            }
            if (WaypointIcons.HOME.equals(w.icon())) {
                return w.pos();
            }
            if (named == null && w.name().equalsIgnoreCase("home")) {
                named = w.pos();
            }
        }
        return named;
    }

    // =================================================================================================================
    // For jobs (package)
    // =================================================================================================================

    long ticks() {
        return this.ticks;
    }

    /** The player's feet block (packed), as the executor sees it. */
    long feet() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? Pos.pack(0, 0, 0) : Executor.body(player).feet();
    }

    @Nullable ResourceKey<Level> dimension() {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? null : level.dimension();
    }

    NavWorld world() {
        return McNavWorld.get().world(this.legit());
    }

    CoarsePlanner.Columns columns() {
        return McNavWorld.get().grid()::column;
    }

    /** Jello Legit's seen blocks, or null in Jello mode (everything loaded counts). */
    @Nullable SeenMap seenOrNull() {
        return this.legit() ? McNavWorld.get().seen() : null;
    }

    PlanService planner() {
        return this.planner;
    }

    Executor executor() {
        return this.executor;
    }

    KnownBlocks known() {
        return this.known;
    }

    boolean guiding() {
        return this.guide;
    }

    Turner.Mode turning() {
        return this.settings.effectiveTurning(this.legit()) == AiSettings.Turning.QUICK ? Turner.Mode.QUICK : Turner.Mode.HUMAN;
    }

    /** Highest drop a route may take with NoFall on (blocks). */
    static final int NOFALL_DROP = 40;
    /** Health kept even when NoFall does nothing on a drop (half-hearts). */
    static final int NOFALL_SPARE = 4;
    /** NoFall let fall damage through on this job: routes drop as far as the setting says again. */
    private boolean noFallFailed;

    private static boolean moduleOn(Class<? extends com.mentalfrostbyte.jello.module.Module> type) {
        var modules = Client.getInstance().moduleManager;
        var module = modules == null ? null : modules.getModuleByClass(type);
        return module != null && module.isEnabled();
    }

    /**
     * The drop a route may take: Settings › Movement's, or with NoFall on (not Jello Legit) as far as the fall would
     * leave {@link #NOFALL_SPARE} health even if NoFall does nothing (fall damage is the drop less 3), up to
     * {@link #NOFALL_DROP}. Once NoFall lets fall damage through, the setting's again until the job ends.
     */
    int maxDrop(@Nullable LocalPlayer player) {
        int base = this.settings.maxDrop();
        if (player == null || this.legit() || this.noFallFailed || !moduleOn(com.mentalfrostbyte.jello.module.impl.player.NoFall.class)) {
            return base;
        }
        return Math.max(base, noFallDrop(player.getHealth() + player.getAbsorptionAmount()));
    }

    /** The drop that leaves {@link #NOFALL_SPARE} of {@code health} if it all lands as fall damage. */
    static int noFallDrop(float health) {
        return Math.clamp(3 + (int) Math.floor(health) - NOFALL_SPARE, 0, NOFALL_DROP);
    }

    PlanOptions planOptions(boolean walkOnly, boolean avoidWater, boolean noPlacing) {
        LocalPlayer player = Minecraft.getInstance().player;
        boolean legit = this.legit();
        int floor = this.settings.neverBreakTool() ? this.settings.toolFloor() : 0;
        int throwaways = player == null ? 0 : ToolPicker.throwaways(player.getInventory(), legit);
        boolean breaks = this.settings.breakBlocks() && !walkOnly;
        boolean places = this.settings.placeBlocks() && !walkOnly && !noPlacing;
        PlanOptions defaults = PlanOptions.defaults();
        boolean jesus = !legit && moduleOn(com.mentalfrostbyte.jello.module.impl.movement.Jesus.class);
        return new PlanOptions(breaks, places, throwaways, this.settings.effectiveParkour(legit), this.maxDrop(player),
                this.settings.doors(), this.settings.swim() || jesus, avoidWater && !jesus,
                this.settings.sprint() && canSprint(player), breaks,
                player == null ? defaults.breakTime() : ToolPicker.breakTime(player.getInventory(), legit, floor),
                400_000, 1500, defaults.minPartial(), null, null).withBucket(this.bucketDrop(player));
    }

    /** Highest drop landed in poured water: from here up the water is in reach for a tick at least. */
    static final int BUCKET_DROP = 64;

    /** How far a route may drop into water it pours itself; 0 without a water bucket or where that doesn't work. */
    int bucketDrop(@Nullable LocalPlayer player) {
        if (player == null || !this.settings.landWithBucket() || this.legit() || this.executor.bucketFailed()
                || player.getAbilities().instabuild || moduleOn(com.mentalfrostbyte.jello.module.impl.movement.Jesus.class)
                || player.level().environmentAttributes().getValue(
                        net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES, player.blockPosition())) {
            return 0;
        }
        return ToolPicker.waterBucket(player.getInventory(), false) >= 0 ? BUCKET_DROP : 0;
    }

    /** The boat plans may count on: the one the player steers, or one they carry (Jello Legit: in the hotbar). */
    Boats.Use boat() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !this.settings.useBoats()) {
            return Boats.Use.NO;
        }
        if (player.isPassenger()) {
            return Executor.inBoat(player) ? Boats.Use.RIDING : Boats.Use.NO;
        }
        return this.executor.hasBoat() || ToolPicker.boat(player.getInventory(), this.legit()) >= 0 ? Boats.Use.CARRIED
                : Boats.Use.NO;
    }

    /** Fed enough to sprint (and so to sprint-swim): what the planner prices moves for. */
    private static boolean canSprint(@Nullable LocalPlayer player) {
        return player == null || player.getFoodData().getFoodLevel() > 6 || player.getAbilities().mayfly;
    }

    ExecOptions execOptions() {
        return this.execOptions(false);
    }

    /** {@code seal}: this once, seal lava next to a block before breaking it (the player chose Seal and go on). */
    ExecOptions execOptions(boolean seal) {
        Job job = this.job;
        boolean fortune = job != null && job.spec instanceof JobSpec.Mine m && m.rules().fortune();
        // Dig jobs keep their tunnels dry; a walk only breaks through where the planner chose to.
        boolean sealWater = job != null && (job.spec instanceof JobSpec.Mine || job.spec instanceof JobSpec.Area a && a.seal());
        ExecOptions o = ExecOptions.of(this.settings, this.legit(), fortune, sealWater);
        return seal ? new ExecOptions(o.legit(), o.turning(), o.sprint(), o.doors(), o.toolFloor(), o.fortune(),
                AiSettings.LavaAction.SEAL, o.sealWater()) : o;
    }

    /**
     * Why a walk is refused before it starts: its only way swims a sealed stretch under water longer than one bar of
     * air. A wider goal or another try swims the same water, so this reason is final.
     */
    public static String noAirReason() {
        return JelloText.t("ai.trip.noAir", "No way there with air to breathe");
    }

    /** A line in chat, where the replies to {@code .ai} go. */
    void say(String text) {
        this.chat.accept(text);
    }

    /** A short note for the status line ("Recalculating"). */
    void message(@Nullable String text) {
        this.message = text;
        this.messageUntil = this.ticks + MESSAGE_TICKS;
    }

    void notePlan(long millis, double blocks) {
        this.lastPlanMs = millis;
        this.lastPlanBlocks = (int) Math.round(blocks);
    }

    void stashed(int items, JobSpec.@Nullable Place place) {
        if (place != null) {
            this.listeners.forEach(l -> l.stashed(items, place));
        }
    }

    /** {@code pos} is part of what the running job builds: no dig of it takes that. */
    boolean protects(long pos) {
        return this.job != null && this.job.protects(pos);
    }

    /** The live world's nav entry at a block (doors and water in the route look). */
    int liveEntry(long pos) {
        return this.live.entry(Pos.x(pos), Pos.y(pos), Pos.z(pos));
    }

    String blockId(long pos) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return "minecraft:air";
        }
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(RouteBuild.pos(pos)).getBlock()).toString();
    }

    @Nullable BlockPos blockedPos() {
        long at = this.executor.blockedAt();
        return at == 0 ? null : RouteBuild.pos(at);
    }

    int toolSwaps() {
        return this.toolSwaps;
    }

    int safetyStops() {
        return this.safetyStops;
    }
}
