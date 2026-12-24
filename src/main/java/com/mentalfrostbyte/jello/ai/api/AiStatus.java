package com.mentalfrostbyte.jello.ai.api;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * What Jello AI is doing now: one immutable snapshot, cheap to read every frame (Hub boards 01 to 06, HUD boards 20
 * to 26).
 *
 * @param phase        see {@link Phase}
 * @param jobId        id of the running or just-finished job, 0 when idle
 * @param job          the running (or, in {@link Phase#DONE}, finished) job; null when idle
 * @param engine       engine of this job ("Jello AI 1.0", "Baritone 1.20.0", "Guide"); "" when idle
 * @param stepKind     what {@code step} counts
 * @param step         1-based: segment 2 of 4, branch 6 of 12, layer 5 of 12; 0 when unknown
 * @param steps        total steps, 0 when unknown
 * @param etaTicks     ticks to the goal or to the end of the job, -1 when unknown (mine until stopped, follow)
 * @param distanceLeft blocks still to walk along the path, -1 when unknown
 * @param toBreak      blocks the planned path still breaks
 * @param toPlace      blocks the planned path still places
 * @param startedAtMs  wall clock when the job started, 0 when idle
 * @param message      last notable event ("Recalculating", "Planned 412 m in 0.04 s"), or null
 * @param mining       counts while mining or clearing an area, else null
 * @param supplies     inventory, tool, torches and food while a job runs that uses them, else null
 * @param safetyStop   set in {@link Phase#SAFETY_STOP}
 * @param stuck        set in {@link Phase#STUCK}
 * @param finished     set in {@link Phase#DONE}: the record that went into history
 * @param againstRules true while this job runs against this server's rules (Jello mode, after "Start anyway")
 * @param choices      what the player can answer now ({@link JelloAi#choose}), the suggested one first (the Hub's
 *                     primary button, the toast's first key); empty unless SAFETY_STOP or STUCK
 * @param farming      farm counts while a Farm job runs, and its last counts in {@link Phase#DONE}; else null
 *                     (CR-B5-AI-FARM)
 * @param goal         the steps and the night's log while a Goal runs, and its last state in {@link Phase#DONE}; else
 *                     null (CR-B5-AI-GOAL)
 * @param building     how far a Build job is and what it places while one runs, else null (CR-B5-AI-BUILD)
 */
public record AiStatus(
        Phase phase,
        long jobId,
        @Nullable JobSpec job,
        String engine,
        StepKind stepKind,
        int step,
        int steps,
        double etaTicks,
        double distanceLeft,
        int toBreak,
        int toPlace,
        long startedAtMs,
        @Nullable String message,
        @Nullable Mining mining,
        @Nullable Supplies supplies,
        @Nullable SafetyStop safetyStop,
        @Nullable Stuck stuck,
        @Nullable JobRecord finished,
        boolean againstRules,
        List<AiChoice> choices,
        @Nullable Farming farming,
        @Nullable GoalRun goal,
        @Nullable Building building
) {
    public static final AiStatus IDLE = new AiStatus(Phase.IDLE, 0, null, "", StepKind.NONE, 0, 0, -1, -1, 0, 0, 0,
            null, null, null, null, null, null, false, List.of(), null, null, null);

    /** The form from before schematics: no building counts. */
    public AiStatus(Phase phase, long jobId, @Nullable JobSpec job, String engine, StepKind stepKind, int step, int steps,
                    double etaTicks, double distanceLeft, int toBreak, int toPlace, long startedAtMs, @Nullable String message,
                    @Nullable Mining mining, @Nullable Supplies supplies, @Nullable SafetyStop safetyStop, @Nullable Stuck stuck,
                    @Nullable JobRecord finished, boolean againstRules, List<AiChoice> choices, @Nullable Farming farming,
                    @Nullable GoalRun goal) {
        this(phase, jobId, job, engine, stepKind, step, steps, etaTicks, distanceLeft, toBreak, toPlace, startedAtMs, message,
                mining, supplies, safetyStop, stuck, finished, againstRules, choices, farming, goal, null);
    }

    /** The form from before goals: no goal steps. */
    public AiStatus(Phase phase, long jobId, @Nullable JobSpec job, String engine, StepKind stepKind, int step, int steps,
                    double etaTicks, double distanceLeft, int toBreak, int toPlace, long startedAtMs, @Nullable String message,
                    @Nullable Mining mining, @Nullable Supplies supplies, @Nullable SafetyStop safetyStop, @Nullable Stuck stuck,
                    @Nullable JobRecord finished, boolean againstRules, List<AiChoice> choices, @Nullable Farming farming) {
        this(phase, jobId, job, engine, stepKind, step, steps, etaTicks, distanceLeft, toBreak, toPlace, startedAtMs, message,
                mining, supplies, safetyStop, stuck, finished, againstRules, choices, farming, null);
    }

    /** The form from before farming: no farm counts. */
    public AiStatus(Phase phase, long jobId, @Nullable JobSpec job, String engine, StepKind stepKind, int step, int steps,
                    double etaTicks, double distanceLeft, int toBreak, int toPlace, long startedAtMs, @Nullable String message,
                    @Nullable Mining mining, @Nullable Supplies supplies, @Nullable SafetyStop safetyStop, @Nullable Stuck stuck,
                    @Nullable JobRecord finished, boolean againstRules, List<AiChoice> choices) {
        this(phase, jobId, job, engine, stepKind, step, steps, etaTicks, distanceLeft, toBreak, toPlace, startedAtMs, message,
                mining, supplies, safetyStop, stuck, finished, againstRules, choices, null, null);
    }

    public enum Phase {
        IDLE,
        /** First plan of a job, nothing to walk yet. */
        PLANNING,
        /** Walking, mining, following or exploring. */
        RUNNING,
        /** Paused by the player (N), by moving, or by taking damage. */
        PAUSED,
        /** Paused by the safety monitor; {@link #safetyStop()} says why and {@link #choices()} what to do. */
        SAFETY_STOP,
        /** Gave up after the retry ladder; {@link #stuck()} says why and {@link #choices()} what to do. */
        STUCK,
        /** Guide only: Jello AI plans and draws, the player walks (Jello Legit where rules ban bots). */
        GUIDING,
        /** Ended; {@link #finished()} holds the record until the next start or {@link JelloAi#dismiss()}. */
        DONE
    }

    public enum StepKind {
        NONE, SEGMENT, BRANCH, LAYER, TRIP,
        /** A goal's own steps (CR-B5-AI-GOAL). */
        GOAL
    }

    /**
     * A schematic while it is built (board P7).
     *
     * @param stage   what it does now
     * @param item    item id of what it places (or places next), null before the first
     * @param inBag   how many of {@code item} the bag holds, -1 in creative
     * @param toPlace how many of {@code item} are still to place
     * @param layer   the layer it is on, from 1 at the bottom
     * @param layers  how many there are
     * @param placed  blocks that are right already
     * @param total   blocks in all
     * @param next    the block it places next, or null
     * @param missing what is in neither the bag nor a chest it knows, the most wanted first; empty unless it asks for it
     */
    public record Building(Stage stage, @Nullable String item, int inBag, int toPlace, int layer, int layers, long placed,
                           long total, net.minecraft.core.@Nullable BlockPos next, List<Missing> missing) {
        public enum Stage {
            /** Taking away what is in the way. */
            CLEARING,
            PLACING,
            /** Getting blocks from a chest. */
            FETCHING,
            /** Taking away what it climbed on. */
            TIDYING
        }

        public record Missing(String item, int count) {
        }

        public Building {
            missing = List.copyOf(missing);
        }
    }

    /**
     * A goal while it runs (board G2): the steps it worked out, how far it is, and what happened in the night.
     *
     * @param item        item id the goal is for
     * @param have        how many it has so far: in the bag, plus what it put in the chest
     * @param wanted      the goal's count
     * @param steps       every step, done ones first; worked out again from the bag after each one
     * @param current     index into {@code steps} of the one it is on, -1 when none (done)
     * @param log         the night so far, oldest first (at most {@link #LOG_MAX} lines)
     * @param whenDone    what it does at the end
     * @param stopByMs    wall clock it stops at, 0 for none
     * @param leavingInMs the log off is counting down: milliseconds left; -1 when it isn't
     * @param deaths      times it died and went back for its things
     * @param planner     the model that plans and drives it (CR-B5-AI-AGENT), or null for Jello's own plan
     */
    public record GoalRun(String item, int have, int wanted, List<GoalStep> steps, int current, List<GoalLog> log,
                          JobSpec.Away.WhenDone whenDone, long stopByMs, long leavingInMs, int deaths,
                          @Nullable Planner planner) {
        public static final int LOG_MAX = 200;

        public GoalRun {
            steps = List.copyOf(steps);
            log = List.copyOf(log);
        }

        public GoalRun(String item, int have, int wanted, List<GoalStep> steps, int current, List<GoalLog> log,
                       JobSpec.Away.WhenDone whenDone, long stopByMs, long leavingInMs, int deaths) {
            this(item, have, wanted, steps, current, log, whenDone, stopByMs, leavingInMs, deaths, null);
        }
    }

    /**
     * The model planning a goal (board G5's Planner row): its name ("Haiku 5.5"), how often it was asked, what that cost
     * in dollars ({@code costKnown} false when the service gives no prices), and whether it is thinking now.
     */
    public record Planner(String model, int calls, double dollars, boolean costKnown, boolean thinking) {
    }

    /** One step of a goal; {@code detail} is what it is doing in it now ("Smelting 3 iron"), or null. */
    public record GoalStep(String label, State state, @Nullable String detail, String icon) {
        public enum State {
            DONE, NOW, NEXT
        }
    }

    /** One line of a goal's night log. */
    public record GoalLog(long atMs, Kind kind, String text, @Nullable String why) {
        public GoalLog(long atMs, Kind kind, String text) {
            this(atMs, kind, text, null);
        }

        public enum Kind {
            /** A step began or ended. */
            STEP,
            /** Something went wrong and it dealt with it. */
            PROBLEM,
            /** It died. */
            DEATH,
            /** A trip to the chest, cooking, eating: things it did on the way. */
            NOTE
        }
    }

    public boolean active() {
        return this.phase != Phase.IDLE && this.phase != Phase.DONE;
    }

    /** Waiting for the player's answer. */
    public boolean asking() {
        return this.phase == Phase.SAFETY_STOP || this.phase == Phase.STUCK;
    }

    /**
     * Mining or area counts.
     *
     * @param target        id of what the job counts ("minecraft:diamond"), or null for an area
     * @param gained        items of {@code target} gained so far (area: blocks cleared)
     * @param wanted        items wanted, 0 = until stopped (area: blocks in the box)
     * @param alsoKept      other items kept on the way, by item id, in the order first found
     * @param blocksBroken  every block broken in this job
     * @param torchesPlaced torches placed
     * @param toolSwaps     tool swaps
     * @param safetyStops   safety stops so far in this job
     * @param trips         stash trips
     * @param y             Y level being worked, or Integer.MIN_VALUE when not fixed
     */
    public record Mining(@Nullable String target, int gained, int wanted, Map<String, Integer> alsoKept,
                         int blocksBroken, int torchesPlaced, int toolSwaps, int safetyStops, int trips, int y) {
    }

    /**
     * Farm counts (CR-B5-AI-FARM).
     *
     * @param stage         what it is doing now
     * @param harvested     crops harvested so far in this job
     * @param replanted     crops planted back so far
     * @param ripeFound     grown crops found this round (every look in it)
     * @param replantsLeft  spots harvested and not planted back yet
     * @param crop          the crop it is on now, or null
     * @param round         1-based; keep farming counts up after each wait for regrowth
     * @param waitTicks     about how many ticks until the next crop is grown (a guess from growth stages and the
     *                      farmland, at the normal random tick speed), -1 when unknown or none is growing
     * @param waitCrop      which crop that is, or null
     * @param chest         {@link Stage#STORING}: the chest it is taking the harvest to, else null
     * @param chestDistance {@link Stage#STORING}: blocks from the player to that chest, else -1
     * @param byCrop        crops harvested so far, by crop
     * @param seedsOut      the crop it has no seeds left to plant back, while it asks what to do about that (a
     *                      {@link SafetyStop.Reason#NO_SEEDS} stop); else null
     * @param skipped       crops and spots it gave up on this round: out of reach, or the crosshair couldn't get on
     *                      them (Jello Legit)
     */
    public record Farming(Stage stage, int harvested, int replanted, int ripeFound, int replantsLeft,
                          JobSpec.@Nullable Crop crop, int round, double waitTicks, JobSpec.@Nullable Crop waitCrop,
                          @Nullable BlockPos chest, double chestDistance, Map<JobSpec.Crop, Integer> byCrop,
                          JobSpec.@Nullable Crop seedsOut, int skipped) {
        public enum Stage {
            /** Cutting or picking grown crops, picking up drops, or using bone meal. */
            HARVESTING,
            /** Planting back. */
            REPLANTING,
            /** Taking the harvest to a chest. */
            STORING,
            /** Keep farming: nothing grown, waiting for regrowth. */
            WAITING
        }
    }

    /**
     * Supplies the job relies on.
     *
     * @param usedSlots        main inventory slots in use (of 36)
     * @param totalSlots       36
     * @param tool             item id of the tool in use, or null
     * @param toolUsesLeft     durability left, -1 when unbreakable or none
     * @param toolMaxUses      max durability, -1 when none
     * @param nextTool         item id of the tool it swaps to at the floor, or null
     * @param torches          torches carried
     * @param food             item id of the food it eats, or null
     * @param foodCount        how many of that food
     * @param throwaway        item id of the block it bridges and seals with, or null
     * @param throwawayCount   how many of those
     */
    public record Supplies(int usedSlots, int totalSlots, @Nullable String tool, int toolUsesLeft, int toolMaxUses,
                           @Nullable String nextTool, int torches, @Nullable String food, int foodCount,
                           @Nullable String throwaway, int throwawayCount) {
    }

    /**
     * Why the safety monitor stopped (plan 3.6). The job is paused, never ended.
     *
     * @param reason what happened
     * @param at     the block it is about (lava, the mob's position), or null
     * @param detail one engine sentence ("Lava is flowing into the tunnel 2 blocks ahead."), or null; UI words the
     *               rest from {@code reason}
     */
    public record SafetyStop(Reason reason, @Nullable BlockPos at, @Nullable String detail) {
        public enum Reason {
            LAVA, WATER, LOW_HEALTH, HOSTILE, CREEPER, FALL, DAMAGE, TOOL_WORN, INVENTORY_FULL, NO_FOOD,
            /** Farm: the round is over and a crop has no seeds left to plant back ({@link Farming#seedsOut()}). */
            NO_SEEDS,
            /** Build: blocks are neither in the bag nor in a chest it knows; the detail lists them. */
            NO_MATERIALS,
            /** Nothing carried can mine the next block (or not without breaking), nor does a chest Jello AI knows hold it. */
            NO_TOOL
        }
    }

    /**
     * A job that gave up after the retry ladder.
     *
     * @param reason    the last failure, for the Hub line ("There is no way in without breaking blocks")
     * @param walkOnly  the trip forbade breaking and placing (offer {@link AiChoice#ALLOW_BREAKING})
     * @param tried     the ladder steps tried, in order
     * @param at        where it gave up (drawn red), or null
     * @param remaining straight-line blocks to the goal, -1 when unknown
     */
    public record Stuck(String reason, boolean walkOnly, List<Attempt> tried, @Nullable BlockPos at, double remaining) {
        /** One retry: {@code value} is the radius for WIDER, the wait in seconds for AGAIN, else 0. */
        public record Attempt(Kind kind, int value) {
            public enum Kind {
                AGAIN, WIDER, COLUMN, BREAKING, OTHER_WAY
            }
        }
    }
}
