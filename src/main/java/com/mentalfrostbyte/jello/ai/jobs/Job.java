package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.exec.Executor;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.ai.plan.Goal;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** One running job (plan 4.1, 5): what it does each tick and what the status and route show of it. Client thread. */
abstract class Job {
    enum Kind {
        RUNNING, DONE, FAILED, STUCK, SAFETY, ASK,
        /** The player took over (a flight they ended themselves): stopped, and the queue waits. */
        STOPPED
    }

    /**
     * What a tick came to: {@code reason} for DONE (why it ended early) and FAILED; {@code ask} for ASK (a safety stop
     * the job itself found, such as a full bag with nowhere to put it). SAFETY: the executor's lava verdict.
     */
    record Tick(Kind kind, @Nullable String reason, AiStatus.SafetyStop.@Nullable Reason ask) {
        static final Tick RUNNING = new Tick(Kind.RUNNING, null, null);
        static final Tick DONE = new Tick(Kind.DONE, null, null);
        static final Tick STUCK = new Tick(Kind.STUCK, null, null);
        static final Tick SAFETY = new Tick(Kind.SAFETY, null, null);

        static Tick done(@Nullable String reason) {
            return new Tick(Kind.DONE, reason, null);
        }

        static Tick failed(String reason) {
            return new Tick(Kind.FAILED, reason, null);
        }

        static Tick stopped(String reason) {
            return new Tick(Kind.STOPPED, reason, null);
        }

        static Tick ask(AiStatus.SafetyStop.Reason reason) {
            return new Tick(Kind.ASK, null, reason);
        }
    }

    final JelloAiEngine ai;
    final JobSpec spec;

    Job(JelloAiEngine ai, JobSpec spec) {
        this.ai = ai;
        this.spec = spec;
    }

    abstract Tick tick();

    /** The route for drawing; {@link RouteView#NONE} when there is none. */
    abstract RouteView route();

    /** Nothing to walk yet (the status says PLANNING). */
    boolean planning() {
        return false;
    }

    /** The trip being walked, for status numbers, choices and pauses; null between trips. */
    @Nullable Trip trip() {
        return null;
    }

    AiStatus.StepKind stepKind() {
        return AiStatus.StepKind.NONE;
    }

    int step() {
        return 0;
    }

    int steps() {
        return 0;
    }

    AiStatus.@Nullable Mining mining() {
        return null;
    }

    /** Farm counts for the status (CR-B5-AI-FARM); null for every other job. */
    AiStatus.@Nullable Farming farming() {
        return null;
    }

    /** How far a schematic is, for the status (CR-B5-AI-BUILD); null for every other job. */
    AiStatus.@Nullable Building building() {
        return null;
    }

    /** It asked for blocks, and the bag has got some of them since. Looked at while it waits. */
    boolean materialsBack() {
        return false;
    }

    /** {@code pos} isn't to be dug for its block: it is part of what the job builds. */
    boolean protects(long pos) {
        return false;
    }

    /** Items gained, for history. */
    java.util.Map<String, Integer> loot() {
        return java.util.Map.of();
    }

    /** Needs {@link KnownBlocks} scanning (target blocks in the loaded chunks). */
    boolean usesKnown() {
        return false;
    }

    /** Uses inventory, tools and food: the status shows supplies. */
    boolean usesSupplies() {
        return false;
    }

    /** The job's goal block for the beam, or null. */
    @Nullable Long goal() {
        return null;
    }

    /** Something else keeps the player safe (the elytra autopilot): only death and a dimension change still count. */
    boolean ownSafety() {
        return false;
    }

    /** False while pausing would do harm (mid-air). */
    boolean canPause() {
        return true;
    }

    /** {@link #etaTicks()}: nobody can say, and the route's time isn't it either. */
    static final int NO_ETA = -2;

    /** Ticks to go when the job knows better than its route (a flight), else -1. */
    int etaTicks() {
        return -1;
    }

    /** Lets go of the keys; {@link #resume()} carries on from where the player is. */
    void pause() {
        this.ai.executor().stop();
    }

    void resume() {
        Trip trip = this.trip();
        if (trip != null) {
            trip.replan();
        }
    }

    /** A job-specific answer (stuck or safety stop); false when not handled here. */
    boolean choose(AiChoice choice) {
        Trip trip = this.trip();
        if (trip == null) {
            return false;
        }
        switch (choice) {
            case SEAL_AND_GO -> {
                trip.sealNext();
                trip.replan();
            }
            case RETRY -> trip.retry();
            case ALLOW_BREAKING -> trip.allowBreaking();
            case GUIDE_ME -> trip.guide(true);
            default -> {
                return false;
            }
        }
        return true;
    }

    /** The job breaks a block with its own hands (not the executor's). */
    boolean breaking() {
        return false;
    }

    /** The answer the engine gives by itself once stuck for {@link JelloAiEngine#AUTO_ANSWER_TICKS}, or null to wait. */
    @Nullable AiChoice autoAnswer() {
        return null;
    }

    /** What the toast and status say when {@link #autoAnswer} answered. */
    String autoAnswerWhy() {
        return com.mentalfrostbyte.jello.i18n.JelloText.t("ai.farm.autoSkipped",
                "Stuck for 30 s, so it skips the crops it can't reach until the next round");
    }

    /** Nobody watches (a goal, CR-B5-AI-GOAL): safety stops answer themselves too. */
    boolean unattended() {
        return false;
    }

    /** A goal's steps and night log for the status; null for every other job. */
    AiStatus.@Nullable GoalRun goalRun() {
        return null;
    }

    /** Offered on a no-seeds stop before STOP, suggested first. */
    List<AiChoice> seedChoices() {
        return List.of(AiChoice.LEAVE_BARE);
    }

    /** Offered on a no-materials stop before STOP, suggested first. */
    List<AiChoice> materialChoices() {
        return List.of(AiChoice.RESUME);
    }

    /** What the job's own stop ({@link Tick#ask}) is about ("46 Oak Planks"), or null. */
    @Nullable String stopDetail() {
        return null;
    }

    /** Offered when stuck, suggested first. */
    List<AiChoice> stuckChoices() {
        Trip trip = this.trip();
        List<AiChoice> out = new ArrayList<>();
        if (trip != null && trip.walkOnly()) {
            out.add(AiChoice.ALLOW_BREAKING);
        }
        out.add(AiChoice.RETRY);
        if (trip != null && !trip.guiding()) {
            out.add(AiChoice.GUIDE_ME);
        }
        out.add(AiChoice.STOP);
        return out;
    }

    /** Lava next to a block it was about to break, and the player chose to dig around it. */
    void digAround() {
        Trip trip = this.trip();
        if (trip != null) {
            trip.avoid(this.ai.executor().blockedAt());
            trip.replan();
        }
    }

    boolean stashNow() {
        return false;
    }

    /** The job ends: stop everything it runs. */
    void end() {
        Trip trip = this.trip();
        if (trip != null) {
            trip.stop();
        }
        this.ai.executor().stop();
    }

    /** What {@link #askTool} was after; an errand looks for it in a chest. */
    private @Nullable Predicate<ItemStack> wantedTool;
    /** It asked for a tool and has not held one since: the player said to go on, so it does. */
    private boolean askedTool;

    @Nullable Predicate<ItemStack> wantedTool() {
        return this.wantedTool;
    }

    /** {@code tick}, or a stop when it digs bare-handed where only a pickaxe gets the block. */
    final Tick checkTool(Tick tick) {
        Executor hands = this.ai.executor();
        if (hands.tooled()) {
            this.askedTool = false;
        }
        BlockState by = hands.bareHands();
        if (by == null || tick.kind() != Kind.RUNNING) {
            return tick;
        }
        Tick ask = this.askTool(stack -> stack.isCorrectToolForDrops(by));
        return ask != null ? ask : tick;
    }

    /** Stops for a tool {@code fits} matches, once: null after that, until it held one again. */
    final @Nullable Tick askTool(Predicate<ItemStack> fits) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (this.askedTool || player == null) {
            return null;
        }
        this.askedTool = true;
        this.wantedTool = fits;
        for (int i = 0; i < ToolPicker.slots(this.ai.legit()); i++) {
            if (fits.test(player.getInventory().getItem(i))) {
                return Tick.ask(AiStatus.SafetyStop.Reason.TOOL_WORN); // it has one, but it would break
            }
        }
        return Tick.ask(AiStatus.SafetyStop.Reason.NO_TOOL);
    }

    /** Straight-line blocks to the goal, -1 when there is none. */
    double remaining() {
        Long goal = this.goal();
        return goal == null ? -1 : Pos.dist(this.ai.feet(), goal);
    }

    // ---- helpers ----

    /**
     * Where to stand to work on {@code block}: beside it with the block at the feet or at the head, on top of it, or
     * under it. Any of them; the planner digs its way there.
     */
    static Goal standFor(long block) {
        List<Goal> goals = new ArrayList<>(10);
        int x = Pos.x(block);
        int y = Pos.y(block);
        int z = Pos.z(block);
        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] s : sides) {
            goals.add(Goals.block(x + s[0], y, z + s[1]));
            goals.add(Goals.block(x + s[0], y - 1, z + s[1]));
        }
        goals.add(Goals.block(x, y + 1, z));
        goals.add(Goals.block(x, y - 2, z));
        return Goals.anyOf(goals);
    }
}
