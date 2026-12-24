package com.mentalfrostbyte.jello.ai.api;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Jello AI: what screens, the HUD, the Atlas, commands, keys and the Spotlight use to drive Jello's own walking and
 * mining AI (beta 5, plan {@code beta5/ai/PLAN.md} sections 3 to 7). Nothing outside {@code jello/ai/**} and the
 * pathing router reaches into the engine; everything goes through here.
 *
 * <p>Same pattern as {@code PathingService}: the engine installs itself with {@link #install}; until then
 * {@link #get()} returns {@link #IDLE}, which answers idle and empty and refuses every job, so UI built against this
 * facade runs before the engine exists.
 *
 * <p>Rules for every method:
 * <ul>
 *   <li>Client thread only. Nothing blocks: planning runs on the engine's own thread and results show up in
 *       {@link #status()}, {@link #route()} and {@link #previewRoute()} on a later tick.</li>
 *   <li>Nothing throws for "can't": refusals come back as {@link StartResult} or a false.</li>
 *   <li>{@link #status()}, {@link #route()} and {@link #previewRoute()} are cheap snapshots, fine to read every
 *       frame. They are immutable; compare them by reference to see a change.</li>
 *   <li>The current job is covered whichever engine runs it: when the router hands a job to Baritone, the status
 *       says so in {@link AiStatus#engine()} and fills what Baritone reports.</li>
 *   <li>Block and item ids are registry id strings ("minecraft:diamond_ore"), so specs and history survive saving
 *       and version changes.</li>
 * </ul>
 */
public interface JelloAi {
    /** No engine installed: idle, empty, every job refused. */
    JelloAi IDLE = new IdleJelloAi();

    static JelloAi get() {
        JelloAi installed = IdleJelloAi.installed;
        if (installed != null) {
            return installed;
        }
        JelloAi builtIn = IdleJelloAi.builtIn;
        return builtIn != null ? builtIn : IDLE;
    }

    /**
     * Puts another engine in front (dev harness fakes). {@code null} goes back to the built-in engine, or to
     * {@link #IDLE} when there is none.
     */
    static void install(@Nullable JelloAi engine) {
        IdleJelloAi.installed = engine;
    }

    /** The built-in engine, set once at startup (AI-4); {@link #get()} returns it when nothing else is installed. */
    static void installBuiltIn(@Nullable JelloAi engine) {
        IdleJelloAi.builtIn = engine;
    }

    // ---- State -------------------------------------------------------------------------------------------------

    /** True when a world is loaded and Jello AI can take jobs (rules aside; see {@link #permission}). */
    boolean available();

    /** One line for the user when {@link #available()} is false ("Not in a world"); null when available. */
    @Nullable String unavailableReason();

    /** True in Jello Legit: seen blocks only, human turning, hotbar tools, no parkour (plan 4.2). */
    boolean legit();

    /** The current job, phase and numbers; {@link AiStatus#IDLE} when nothing runs. Never null. */
    AiStatus status();

    /**
     * The running job's path for drawing (HUD ribbon, Atlas line): fine part, rough part, blocks to break and place,
     * next dig targets, seen ores, where it got stuck. {@link RouteView#NONE} when nothing runs.
     */
    RouteView route();

    void addListener(AiListener listener);

    void removeListener(AiListener listener);

    // ---- Jobs --------------------------------------------------------------------------------------------------

    /**
     * Starts {@code spec} now, replacing the running job (the queue stays). The engine is picked here, from
     * {@link AiSettings#engine()}; changing the setting applies to the next job. Server rules are checked first:
     * {@link StartResult.Outcome#NEEDS_ANSWER} means ask the player ({@link #permission}) and call again.
     */
    StartResult start(JobSpec spec);

    /** Adds {@code spec} to the end of the queue; starts it at once when nothing runs. */
    StartResult enqueue(JobSpec spec);

    /**
     * {@link #start(JobSpec)} for someone other than the player (Tell Jello, an approved agent); the queue and history
     * keep {@code origin}. {@code start(spec)} is {@code start(spec, Origin.PLAYER)}. The engine overrides this; the
     * default only starts the job.
     */
    default StartResult start(JobSpec spec, Origin origin) {
        return this.start(spec);
    }

    /** {@link #enqueue(JobSpec)} with who asked; see {@link #start(JobSpec, Origin)}. */
    default StartResult enqueue(JobSpec spec, Origin origin) {
        return this.enqueue(spec);
    }

    /** Pauses the running job (owner "user"). */
    void pause();

    void resume();

    /** {@link #pause()} or {@link #resume()} (the N key). */
    void togglePause();

    boolean isPaused();

    /** Ends the running job and clears the queue (Alt N; board 14 "Also ends the queue"). */
    void stop();

    /** Ends the running job and starts the next queued one (key "Next job", {@code .ai queue next}). */
    void skipToNext();

    /**
     * Answers a safety stop or a stuck job with one of {@link AiStatus#choices()} (Hub buttons, toast keys R / H / G
     * / X). Anything not offered is ignored and returns false.
     */
    boolean choose(AiChoice choice);

    /** A mining job goes to its stash place now (Hub "Stash now"). False when the job has none or is not mining. */
    boolean stashNow();

    /** Clears a finished job's {@link AiStatus.Phase#DONE} card; the next start clears it too. */
    void dismiss();

    // ---- Preview (Go to screen, Atlas pin, H key, preview in the world) ------------------------------------------

    /**
     * Plans {@code spec} in the background without moving; replaces any earlier preview. Call again as the Atlas pin
     * moves: only the newest request is planned. Read the result with {@link #previewRoute()}.
     */
    void preview(JobSpec spec);

    /** The preview: {@link RouteView.State#PLANNING} until ready; {@link RouteView#NONE} when there is none. */
    RouteView previewRoute();

    /** The spec being previewed, or null. */
    @Nullable JobSpec previewSpec();

    /** Enter: starts the previewed job. */
    StartResult goPreview();

    /** Shift Enter: queues the previewed job. */
    StartResult queuePreview();

    /** Esc: drops the preview. */
    void cancelPreview();

    /** Quick numbers for a setup screen (Area: time, pickaxe wear, lava seen), without planning a path. */
    Estimate estimate(JobSpec spec);

    /**
     * What {@link #start} would answer for {@code spec} now, with the rules verdict and {@link #estimate}, without
     * starting, planning or asking anything (Tell Jello checks each request before it runs). Cheap; pair with
     * {@link #preview} for the route.
     */
    default JobCheck check(JobSpec spec) {
        return JobCheck.of(this, spec);
    }

    // ---- Queue and history -------------------------------------------------------------------------------------

    /** Jobs waiting after the running one, in order. */
    List<QueuedJob> queue();

    boolean removeQueued(long id);

    /** Moves a queued job to {@code index} (0 = next). */
    boolean moveQueued(long id, int index);

    void clearQueue();

    /** This world's finished jobs, most recent first, at most 100; kept between starts (CR-B5-AI-REPORT). */
    List<JobRecord> history();

    /** Starts a finished job's spec again. */
    StartResult runAgain(long recordId);

    // ---- Seen and known blocks ---------------------------------------------------------------------------------

    /**
     * What Jello AI may target of {@code blockId}: in Jello Legit only blocks the player has seen, in Jello mode any
     * in loaded chunks. Mine setup shows the counts ("3 seen", "nearest 14 m").
     */
    Known known(String blockId);

    /** {@link #known} for several ids at once (Mine setup's block grid). */
    Map<String, Known> known(List<String> blockIds);

    /** The block under the crosshair within {@code maxDistance} blocks (H, Alt H, Go to "What I look at"), or null. */
    @Nullable LookTarget lookTarget(int maxDistance);

    // ---- Engines and rules -------------------------------------------------------------------------------------

    /** Jello AI's own settings (engine choice included). Changes save on their own. */
    AiSettings settings();

    /** Engine cards for the Hub and Settings › Engine: Jello AI first, then Baritone (also when not installed). */
    List<EngineCard> engines();

    /** Who does a kind of job with the current settings, and without Baritone (Settings › Engine table). */
    EngineCard.Assignment assignment(EngineCard.Capability capability);

    /** What this server's rules let Jello AI do here ({@code server-rules.json} groups G21 and G22). */
    Permission permission(Permission.Activity activity);

    /**
     * The player's answer to "Let Jello AI walk and mine on this server?" (Jello Legit, rules unclear; board 15
     * panel 2). Saved per server; {@link AiSettings#serverAnswers()} lists and forgets them.
     */
    void answerServer(boolean allow);

    /** "Start anyway" on a server whose rules ban bots in Jello mode (board 15 panel 3). */
    void acknowledgeRules(boolean dontAskAgain);

    // ---- Chat grammar ------------------------------------------------------------------------------------------

    /**
     * Runs one {@code .ai} command line without the prefix ("mine diamond 32 branch", "goto Village then mine iron
     * 64"). Replies go to chat. False when the line is not understood (a reply says why).
     */
    boolean execute(String line);

    /** Completions for a partial {@code .ai} line. */
    List<String> complete(String partial);
}
