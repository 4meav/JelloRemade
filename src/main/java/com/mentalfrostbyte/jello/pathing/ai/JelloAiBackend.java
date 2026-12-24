package com.mentalfrostbyte.jello.pathing.ai;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiListener;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Origin;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.ai.jobs.AiGrammar;
import com.mentalfrostbyte.jello.ai.jobs.JelloAiEngine;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.pathing.BuildSpec;
import com.mentalfrostbyte.jello.pathing.PathingSettings;
import com.mentalfrostbyte.jello.pathing.impl.GoalSpec;
import com.mentalfrostbyte.jello.pathing.impl.PathingBackend;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * {@link PathingBackend} over Jello AI (plan 5): the pathing service's gotos and processes become Jello AI jobs, and
 * the job's progress comes back as the backend's events. Only jobs this backend started are reported or cancelled; a
 * job started from Jello AI's own screens is left alone. Client thread only.
 */
public final class JelloAiBackend implements PathingBackend {
    private @Nullable Events events;
    private @Nullable JelloAi listening;
    /** The job this backend started; 0 when none. */
    private long own;
    /** {@link #own} is a goto leg (pathTo / pathToBlock), so its end is a goto event. */
    private boolean goto_;
    private boolean blockGoto;
    private boolean startedFired;
    /** Our own start or stop is running: the job it replaces ends quietly. */
    private boolean quiet;
    private String process = "";
    private @Nullable String stopReason;
    /** {@link #stopReason} is Jello AI's refusal before starting (no way there with air to breathe). */
    private boolean stopFinal;
    /** The goal of {@link #own} when it is a goto leg. */
    private @Nullable GoalSpec goal;

    private final AiListener listener = new AiListener() {
        @Override
        public void jobFinished(JobRecord record) {
            JelloAiBackend.this.onFinished(record);
        }
    };

    private JelloAi ai() {
        JelloAi ai = JelloAi.get();
        if (ai != this.listening) {
            if (this.listening != null) {
                this.listening.removeListener(this.listener);
            }
            ai.addListener(this.listener);
            this.listening = ai;
        }
        return ai;
    }

    @Override
    public boolean isAvailable() {
        return this.ai().available();
    }

    @Override
    public String name() {
        return JelloAiEngine.NAME + " " + JelloAiEngine.VERSION;
    }

    @Override
    public @Nullable String unavailableReason() {
        return this.ai().unavailableReason();
    }

    @Override
    public void setEvents(Events events) {
        this.events = events;
    }

    @Override
    public void tick() {
        if (this.own == 0) {
            return;
        }
        AiStatus status = this.ai().status();
        if (status.jobId() != this.own) {
            return;
        }
        if (!this.startedFired && (status.phase() == AiStatus.Phase.RUNNING || status.phase() == AiStatus.Phase.GUIDING)) {
            this.startedFired = true;
            if (this.goto_ && this.events != null) {
                this.events.onPathStarted();
            }
        }
        if (status.phase() == AiStatus.Phase.STUCK && this.goto_ && !this.blockGoto) {
            // The goto has its own retries (wider, any height) and a clear failure; let it drive.
            this.stopReason = status.stuck() != null ? status.stuck().reason() : null;
            if (status.choices().contains(AiChoice.NEXT_JOB)) {
                // Jobs wait in the queue behind it: Jello AI asks the player, so the goto ends and the job stays.
                this.stopFinal = true;
                this.own = 0;
                this.goto_ = false;
            } else {
                this.stopFinal = JelloAiEngine.noAirReason().equals(this.stopReason);
                this.stopOwn();
            }
            if (this.events != null) {
                this.events.onCalcFailed();
            }
        }
    }

    private void onFinished(JobRecord record) {
        if (record.id() != this.own || this.quiet) {
            return;
        }
        boolean wasGoto = this.goto_;
        boolean wasBlock = this.blockGoto;
        this.own = 0;
        this.goto_ = false;
        this.blockGoto = false;
        this.goal = null;
        this.process = "";
        this.stopReason = record.reason();
        // A walk it gave up in the place's own dimension ended above or below it, any height being its last try: the
        // same try from here would only say "Arrived" there.
        this.stopFinal = JelloAiEngine.noAirReason().equals(this.stopReason) || record.outcome() == JobRecord.Outcome.FAILED
                && record.spec() instanceof JobSpec.GoTo go && go.dimension().equals(record.dimension());
        if (!wasGoto || this.events == null) {
            return;
        }
        switch (record.outcome()) {
            case DONE -> this.events.onAtGoal();
            case FAILED -> {
                if (wasBlock) {
                    this.events.onCancelledExternally();
                } else {
                    this.events.onCalcFailed();
                }
            }
            default -> this.events.onCancelledExternally();
        }
    }

    /** Starts {@code spec} as this backend's job, replacing what ran. False when Jello AI did not take it. */
    private boolean begin(JobSpec spec, boolean isGoto, boolean isBlock, String processName) {
        JelloAi ai = this.ai();
        this.quiet = true;
        StartResult result;
        try {
            result = ai.start(spec, Origin.PLAYER);
        } finally {
            this.quiet = false;
        }
        if (!result.accepted()) {
            this.own = 0;
            this.stopReason = result.reason() != null ? result.reason()
                    : JelloText.t("ai.backend.needsAnswer", "Jello AI needs your answer about this server's rules first");
            return false;
        }
        this.own = result.jobId();
        this.goal = null;
        this.goto_ = isGoto;
        this.blockGoto = isBlock;
        this.startedFired = false;
        this.stopReason = null;
        this.stopFinal = false;
        this.process = processName;
        return true;
    }

    private boolean ours() {
        if (this.own == 0) {
            return false;
        }
        AiStatus status = this.ai().status();
        return status.jobId() == this.own && status.finished() == null && status.phase() != AiStatus.Phase.IDLE;
    }

    private void stopOwn() {
        if (this.ours()) {
            this.quiet = true;
            try {
                // Only the job: Jello AI's own queue is the player's, not the goto's.
                if (this.ai() instanceof JelloAiEngine engine) {
                    LocalPlayer player = Minecraft.getInstance().player;
                    engine.stopJob(this.goal != null && player != null && this.goal.isReached(player.blockPosition()));
                } else {
                    this.ai().stop();
                }
            } finally {
                this.quiet = false;
            }
        }
        this.own = 0;
        this.goto_ = false;
        this.blockGoto = false;
        this.goal = null;
        this.process = "";
    }

    // ---- gotos ----

    @Override
    public void pathTo(GoalSpec goal, boolean walkOnly) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        JobSpec.Precision precision = switch (goal.kind()) {
            case BLOCK, PORTAL -> JobSpec.Precision.EXACT;
            case NEAR -> JobSpec.Precision.NEAR;
            case XZ -> JobSpec.Precision.COLUMN;
        };
        BlockPos pos = goal.pos();
        String label = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        JobSpec.GoTo spec = new JobSpec.GoTo(pos, player.level().dimension(), goal.kind() != GoalSpec.Kind.XZ, label, precision,
                goal.kind() == GoalSpec.Kind.NEAR ? goal.radius() : 0, walkOnly, false);
        if (!this.begin(spec, true, false, JelloAiEngine.NAME)) {
            if (this.events != null) {
                this.events.onCalcFailed();
            }
            return;
        }
        this.goal = goal;
    }

    @Override
    public boolean pathToBlock(Block block) {
        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
        return this.begin(new JobSpec.GoToBlock(id, block.getName().getString(), false), true, true, JelloAiEngine.NAME);
    }

    @Override
    public boolean isBusy() {
        return this.ours();
    }

    /** Planning, or held by a safety stop or a pause: the goto must not count it as stuck. */
    @Override
    public boolean isCalculating() {
        if (!this.ours()) {
            return false;
        }
        AiStatus.Phase phase = this.ai().status().phase();
        return phase == AiStatus.Phase.PLANNING || phase == AiStatus.Phase.SAFETY_STOP || phase == AiStatus.Phase.PAUSED;
    }

    @Override
    public void cancel() {
        this.stopOwn();
    }

    @Override
    public void forceCancel() {
        this.stopOwn();
    }

    @Override
    public void setPaused(boolean paused) {
        if (!this.ours()) {
            return;
        }
        if (paused) {
            this.ai().pause();
        } else {
            this.ai().resume();
        }
    }

    @Override
    public String processName() {
        return this.ours() ? this.process : "";
    }

    @Override
    public double etaTicks() {
        return this.ours() ? this.ai().status().etaTicks() : -1;
    }

    @Override
    public double segmentTicks() {
        return this.ours() ? this.ai().route().etaTicks() : -1;
    }

    @Override
    public int pathLength() {
        return this.ours() ? this.ai().route().path().size() : 0;
    }

    @Override
    public int pathIndex() {
        return this.ours() ? this.ai().route().index() : 0;
    }

    @Override
    public List<BlockPos> currentPath() {
        // Only our job's path: Jello AI draws its own jobs' routes itself (ai/render).
        return this.ours() ? this.ai().route().path() : List.of();
    }

    @Override
    public List<BlockPos> knownPortals(BlockPos center, int radius) {
        return List.of();
    }

    /** Why the last job ended without arriving; null when it did not. */
    @Override
    public @Nullable String stopReason() {
        return this.stopReason;
    }

    @Override
    public boolean stopIsFinal() {
        return this.stopFinal;
    }

    /** "Safety stop: …" while our job is held by one; null otherwise (plan 3.6: PAUSED, no new states). */
    public @Nullable String safetyStop() {
        if (!this.ours()) {
            return null;
        }
        AiStatus status = this.ai().status();
        if (status.phase() != AiStatus.Phase.SAFETY_STOP || status.safetyStop() == null) {
            return null;
        }
        AiStatus.SafetyStop stop = status.safetyStop();
        String why = stop.detail() != null ? stop.detail() : stop.reason().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return JelloText.t("ai.backend.safetyStop", "Safety stop: {0}", why);
    }

    // ---- processes ----

    @Override
    public boolean mine(List<Block> blocks, int quantity) {
        if (blocks.isEmpty()) {
            return false;
        }
        List<String> ids = new ArrayList<>();
        for (Block block : blocks) {
            ids.add(BuiltInRegistries.BLOCK.getKey(block).toString());
        }
        String what = blocks.getFirst().getName().getString();
        String label = quantity > 0 ? quantity + " " + what : what;
        JobSpec.Mine spec = new JobSpec.Mine(ids, quantity, JobSpec.Pattern.NEAREST_KNOWN, Integer.MIN_VALUE, 3, 32, 1, 2, null,
                true, this.ai().settings().mineRules(), label);
        return this.begin(spec, false, false, JelloText.t("ai.backend.mining", "{0} · Mining", JelloAiEngine.NAME));
    }

    @Override
    public boolean follow(Predicate<Entity> target) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return false;
        }
        Entity nearest = null;
        double best = Double.MAX_VALUE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity == mc.player || !target.test(entity)) {
                continue;
            }
            double d = entity.distanceToSqr(mc.player);
            if (d < best) {
                best = d;
                nearest = entity;
            }
        }
        if (nearest == null) {
            return false;
        }
        JobSpec.Follow spec;
        if (nearest instanceof Player player) {
            String name = player.getGameProfile().name();
            spec = new JobSpec.Follow(name, false, 3, name);
        } else {
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(nearest.getType()).toString();
            spec = new JobSpec.Follow(id, true, 3, nearest.getName().getString());
        }
        return this.begin(spec, false, false, JelloText.t("ai.backend.following", "{0} · Following", JelloAiEngine.NAME));
    }

    @Override
    public boolean explore() {
        return this.begin(new JobSpec.Explore(null, 0, JelloText.t("ai.cmd.explore.outward", "outward")), false, false,
                JelloText.t("ai.backend.exploring", "{0} · Exploring", JelloAiEngine.NAME));
    }

    /**
     * Without Baritone, its farm runs as Jello AI's (CR-B5-AI-FARM): keep farming every crop around the player,
     * {@code range} blocks each way (the command's 20 when 0 or less, at most 64), the harvest into the farm's chest when
     * the bag is full.
     */
    @Override
    public boolean farm(int range) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        int radius = range > 0 ? Math.min(range, 64) : AiGrammar.FARM_RADIUS;
        JobSpec.Farm spec = JobSpec.Farm.around(player.blockPosition(), radius, List.of(), true, null, false, true,
                JelloText.t("ai.cmd.farm.around", "around you"));
        return this.begin(spec, false, false, JelloText.t("ai.backend.farming", "{0} · Farming", JelloAiEngine.NAME));
    }

    @Override
    public boolean clearArea(BlockPos a, BlockPos b) {
        JobSpec.Area draft = new JobSpec.Area(a, b, JobSpec.AreaOrder.LAYERS, JobSpec.Keep.ORES, false, true,
                this.ai().settings().mineRules(), "");
        String label = draft.sizeX() + "×" + draft.sizeY() + "×" + draft.sizeZ();
        return this.begin(new JobSpec.Area(a, b, draft.order(), draft.keep(), false, true, draft.rules(), label), false, false,
                JelloText.t("ai.backend.clearing", "{0} · Clearing", JelloAiEngine.NAME));
    }

    /** The schematic that is loaded and placed, which is the only one there is ({@code SchematicManager}). */
    @Override
    public boolean buildSchematic(String name, BuildSpec spec, boolean clearAir) {
        return this.begin(new JobSpec.Build(clearAir, name), false, false,
                JelloText.t("ai.backend.building", "{0} · Building", JelloAiEngine.NAME));
    }

    /** CR-B6-SCHEM-HELPER. */
    @Override
    public boolean gatherAndBuild(String name) {
        return this.begin(new JobSpec.Build(false, name, true, null), false, false,
                JelloText.t("ai.backend.building", "{0} · Building", JelloAiEngine.NAME));
    }

    @Override
    public boolean isBuilding() {
        AiStatus status = this.ai().status();
        return this.own != 0 && status.jobId() == this.own && status.job() instanceof JobSpec.Build;
    }

    /**
     * The {@code .ai} grammar. A job it starts counts as this backend's, so the pathing service reports it and its
     * {@code stop()} ends it (Tunneler's {@code tunnel}).
     */
    @Override
    public boolean executeCommand(String command) {
        JelloAi ai = this.ai();
        long before = ai.status().jobId();
        boolean ok;
        this.quiet = true;
        try {
            ok = ai.execute(command);
        } finally {
            this.quiet = false;
        }
        AiStatus after = ai.status();
        if (ok && after.jobId() != 0 && after.jobId() != before && after.finished() == null) {
            this.own = after.jobId();
            this.goto_ = false;
            this.blockGoto = false;
            this.startedFired = false;
            this.stopReason = null;
            this.stopFinal = false;
            this.process = JelloAiEngine.NAME;
        }
        return ok;
    }

    @Override
    public List<String> tabComplete(String partialCommand) {
        return this.ai().complete(partialCommand);
    }

    /** True when {@code command} starts with one of the grammar's words, so it is Jello AI's. */
    public static boolean understands(String command) {
        String first = command.trim().split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        return AiGrammar.VERBS.contains(first) || first.equals("go");
    }

    /** Jello AI's settings are reached through {@link JelloAi#settings()}, not Baritone's groups. */
    @Override
    public @Nullable PathingSettings settings() {
        return null;
    }

    @Override
    public void setOwnRendering(boolean ownRendering) {
    }
}
