package com.mentalfrostbyte.jello.ai.dev;

import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiListener;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.EngineCard;
import com.mentalfrostbyte.jello.ai.api.Estimate;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Known;
import com.mentalfrostbyte.jello.ai.api.LookTarget;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A stand-in Jello AI for screen work and captures (AI-10): it plays the states of the approved boards with their
 * numbers, and answers buttons just enough for a click to show the next state. It never moves the player.
 */
public final class AiFakeEngine implements JelloAi {
    static final ResourceKey<Level> OVERWORLD = Level.OVERWORLD;
    private static final long MIN = 60_000L;

    final AiSettings settings = new AiSettings();

    {
        // the same stash place the fake jobs use
        this.settings.setMineRules(rules());
    }

    AiStatus status = AiStatus.IDLE;
    RouteView route = RouteView.NONE;
    RouteView preview = RouteView.NONE;
    @Nullable JobSpec previewSpec;
    final List<QueuedJob> queue = new ArrayList<>();
    final List<JobRecord> history = new ArrayList<>();
    Permission walk = Permission.ALLOWED;
    Permission mine = Permission.ALLOWED;
    Permission farm = Permission.ALLOWED;
    boolean legit;
    /** What the next start answers with, for the rules dialogs. */
    Permission.@Nullable Value askNext;
    /** How previews come out (Go to's states, r2-g3): "" as board 16, ready, planning, fail. */
    String previewMode = "";
    private final List<AiListener> listeners = new ArrayList<>();
    private long nextId = 100;
    BlockPos origin = BlockPos.ZERO;

    // ------------------------------------------------------------------------------------------------ board data

    static MineRules rules() {
        return MineRules.DEFAULTS.withStash(new JobSpec.Place("Storage", new BlockPos(96, 64, -40), OVERWORLD));
    }

    static JobSpec.Mine diamonds() {
        return new JobSpec.Mine(List.of("minecraft:deepslate_diamond_ore", "minecraft:diamond_ore"), 32, JobSpec.Pattern.BRANCH,
                -58, 3, 24, 2, 3, null, true, rules(), "32 diamonds");
    }

    static JobSpec.Mine iron() {
        return new JobSpec.Mine(List.of("minecraft:iron_ore", "minecraft:deepslate_iron_ore"), 64, JobSpec.Pattern.STRIP,
                16, 3, 24, 1, 2, null, true, rules(), "64 iron");
    }

    static JobSpec.GoTo place(String name, int x, int y, int z) {
        return JobSpec.GoTo.near(new BlockPos(x, y, z), OVERWORLD, name);
    }

    static Map<String, Integer> kept() {
        Map<String, Integer> kept = new LinkedHashMap<>();
        kept.put("minecraft:raw_iron", 23);
        kept.put("minecraft:raw_gold", 6);
        kept.put("minecraft:redstone", 41);
        kept.put("minecraft:lapis_lazuli", 18);
        kept.put("minecraft:coal", 12);
        return kept;
    }

    static AiStatus.Supplies supplies() {
        return new AiStatus.Supplies(27, 36, "minecraft:diamond_pickaxe", 812, 1561, "minecraft:iron_pickaxe", 41,
                "minecraft:bread", 9, "minecraft:cobblestone", 61);
    }

    /** A wandering line of feet blocks from {@code a} to {@code b}. */
    static List<BlockPos> line(BlockPos a, BlockPos b, float wobble, int seed) {
        List<BlockPos> out = new ArrayList<>();
        int n = Math.max(2, (int) Math.ceil(Math.sqrt(a.distSqr(b))));
        double dx = b.getX() - a.getX();
        double dz = b.getZ() - a.getZ();
        double len = Math.max(1.0, Math.hypot(dx, dz));
        double nx = -dz / len;
        double nz = dx / len;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            double off = wobble * (Math.sin(t * Math.PI * 2.3 + seed) * 0.6 + Math.sin(t * Math.PI * 5.1 + seed * 2) * 0.25)
                    * Math.sin(t * Math.PI);
            int x = (int) Math.round(a.getX() + dx * t + nx * off);
            int z = (int) Math.round(a.getZ() + dz * t + nz * off);
            int y = (int) Math.round(a.getY() + (b.getY() - a.getY()) * t);
            BlockPos p = new BlockPos(x, y, z);
            if (out.isEmpty() || !out.getLast().equals(p)) {
                out.add(p);
            }
        }

        return out;
    }

    /** Board 11's history, newest first. */
    void baseHistory() {
        this.history.clear();
        long now = System.currentTimeMillis();
        long day = 24 * 60 * MIN;
        JobSpec.Mine iron = new JobSpec.Mine(List.of("minecraft:iron_ore", "minecraft:deepslate_iron_ore"), 64, JobSpec.Pattern.STRIP,
                16, 3, 64, 1, 2, null, true, rules(), "64 iron");
        JobSpec.Mine dia16 = new JobSpec.Mine(List.of("minecraft:deepslate_diamond_ore"), 16, JobSpec.Pattern.BRANCH, -58, 3, 24, 1, 2,
                null, true, rules(), "16 diamonds");
        JobSpec.Mine debris = new JobSpec.Mine(List.of("minecraft:ancient_debris"), 8, JobSpec.Pattern.BRANCH, 15, 3, 24, 1, 2, null,
                false, rules(), "8 ancient debris");
        JobSpec.GoTo oldMine = new JobSpec.GoTo(new BlockPos(-640, 23, 410), OVERWORLD, true, "Old Mine", JobSpec.Precision.NEAR, 2, true, false);
        this.history.add(this.record(place("Village", 412, 64, -180), JobRecord.Outcome.DONE, null, now - 14 * MIN - 192_000L, now - 14 * MIN, 412, Map.of(), null));
        this.history.add(this.record(iron, JobRecord.Outcome.DONE, null, now - 56 * MIN - 668_000L, now - 56 * MIN, 230, Map.of("minecraft:raw_iron", 64),
                new AiStatus.Mining("minecraft:raw_iron", 64, 64, Map.of(), 380, 9, 0, 0, 0, 16)));
        this.history.add(this.record(dia16, JobRecord.Outcome.DONE, null, now - 91 * MIN - 591_000L, now - 91 * MIN, 120, Map.of("minecraft:diamond", 16),
                new AiStatus.Mining("minecraft:diamond", 16, 16, Map.of(), 410, 12, 0, 1, 0, -58)));
        this.history.set(2, withReason(this.history.get(2), "Lava ahead · sealed, went on"));
        this.history.add(this.record(oldMine, JobRecord.Outcome.FAILED, "Walk only · no way in", now - 105 * MIN - 40_000L, now - 105 * MIN, 60, Map.of(), null));
        this.history.add(this.record(new JobSpec.Follow("KaitoDev", false, 3, "KaitoDev"), JobRecord.Outcome.STOPPED, "Left the server",
                now - day - 1_336_000L, now - day, 900, Map.of(), null));
        this.history.add(this.record(new JobSpec.Area(new BlockPos(100, 60, -200), new BlockPos(112, 49, -188), JobSpec.AreaOrder.LAYERS,
                JobSpec.Keep.ORES, true, true, rules(), "13 × 12 × 13"), JobRecord.Outcome.DONE, null, now - day - 3 * 60 * MIN - 580_000L,
                now - day - 3 * 60 * MIN, 80, Map.of(), null));
        this.history.add(this.record(new JobSpec.Explore(Direction.NORTH, 2000, "north"), JobRecord.Outcome.STOPPED,
                "You moved: paused, then stopped", now - day - 5 * 60 * MIN - 242_000L, now - day - 5 * 60 * MIN, 600, Map.of(), null));
        JobRecord nether = this.record(debris, JobRecord.Outcome.DONE, null, now - 4 * day - 1_590_000L, now - 4 * day, 300,
                Map.of("minecraft:ancient_debris", 8), new AiStatus.Mining("minecraft:ancient_debris", 8, 8, Map.of(), 900, 0, 1, 0, 0, 15));
        this.history.add(new JobRecord(nether.id(), nether.spec(), nether.outcome(), nether.reason(), nether.engine(), nether.startedAtMs(),
                nether.endedAtMs(), Level.NETHER, nether.walked(), nether.loot(), nether.mining(), nether.route()));
    }

    private static JobRecord withReason(JobRecord r, String reason) {
        return new JobRecord(r.id(), r.spec(), r.outcome(), reason, r.engine(), r.startedAtMs(), r.endedAtMs(), r.dimension(), r.walked(),
                r.loot(), r.mining(), r.route());
    }

    JobRecord record(JobSpec spec, JobRecord.Outcome outcome, @Nullable String reason, long start, long end, double walked,
                     Map<String, Integer> loot, AiStatus.@Nullable Mining mining) {
        return new JobRecord(this.nextId++, spec, outcome, reason, "Jello AI 1.0", start, end, OVERWORLD, walked, loot, mining, List.of());
    }

    void reset() {
        this.status = AiStatus.IDLE;
        this.route = RouteView.NONE;
        this.preview = RouteView.NONE;
        this.previewSpec = null;
        this.queue.clear();
        this.walk = Permission.ALLOWED;
        this.mine = Permission.ALLOWED;
        this.farm = Permission.ALLOWED;
        this.legit = false;
        this.askNext = null;
        this.previewMode = "";
        this.baseHistory();
    }

    long id() {
        return this.nextId++;
    }

    // ------------------------------------------------------------------------------------------------ JelloAi

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public @Nullable String unavailableReason() {
        return null;
    }

    @Override
    public boolean legit() {
        return this.legit;
    }

    @Override
    public AiStatus status() {
        return this.status;
    }

    @Override
    public RouteView route() {
        return this.route;
    }

    @Override
    public void addListener(AiListener listener) {
        this.listeners.add(listener);
    }

    @Override
    public void removeListener(AiListener listener) {
        this.listeners.remove(listener);
    }

    /** For the harness: a stash trip's event, as an engine sends it (board 24's toasts). */
    void fireStashed(int items, JobSpec.Place place) {
        for (AiListener l : List.copyOf(this.listeners)) {
            l.stashed(items, place);
        }
    }

    /** For the harness: a choice the engine made by itself. */
    void fireAutoAnswered(AiChoice choice, String why) {
        for (AiListener l : List.copyOf(this.listeners)) {
            l.autoAnswered(this.nextId, choice, why);
        }
    }

    /** For the harness: a job that ended, into history and to the listeners. */
    void fireFinished(JobRecord record) {
        this.history.addFirst(record);
        for (AiListener l : List.copyOf(this.listeners)) {
            l.jobFinished(record);
        }
    }

    private void set(AiStatus next) {
        AiStatus previous = this.status;
        this.status = next;
        for (AiListener l : List.copyOf(this.listeners)) {
            l.statusChanged(previous, next);
        }
    }

    @Override
    public StartResult start(JobSpec spec) {
        if (this.askNext != null) {
            Permission.Value ask = this.askNext;
            this.askNext = null;
            return StartResult.needsAnswer(ask);
        }

        long id = this.id();
        this.set(new AiStatus(AiStatus.Phase.RUNNING, id, spec, "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, 1200, 240, 0, 0,
                System.currentTimeMillis(), null, null, null, null, null, null, false, List.of()));
        return new StartResult(this.walk.value() == Permission.Value.GUIDE_ONLY ? StartResult.Outcome.GUIDING : StartResult.Outcome.STARTED,
                id, null, null);
    }

    @Override
    public StartResult enqueue(JobSpec spec) {
        if (!this.status.active()) {
            return this.start(spec);
        }

        long id = this.id();
        this.queue.add(new QueuedJob(id, spec, System.currentTimeMillis()));
        this.listeners.forEach(AiListener::queueChanged);
        return new StartResult(StartResult.Outcome.QUEUED, id, null, null);
    }

    private AiStatus with(AiStatus.Phase phase) {
        AiStatus s = this.status;
        return new AiStatus(phase, s.jobId(), s.job(), s.engine(), s.stepKind(), s.step(), s.steps(), s.etaTicks(), s.distanceLeft(),
                s.toBreak(), s.toPlace(), s.startedAtMs(), s.message(), s.mining(), s.supplies(), null, null, s.finished(),
                s.againstRules(), List.of(), s.farming());
    }

    @Override
    public void pause() {
        if (this.status.phase() == AiStatus.Phase.RUNNING) {
            this.set(this.with(AiStatus.Phase.PAUSED));
        }
    }

    @Override
    public void resume() {
        if (this.status.phase() == AiStatus.Phase.PAUSED) {
            this.set(this.with(AiStatus.Phase.RUNNING));
        }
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
        return this.status.phase() == AiStatus.Phase.PAUSED;
    }

    @Override
    public void stop() {
        this.queue.clear();
        this.route = RouteView.NONE;
        this.set(AiStatus.IDLE);
    }

    @Override
    public void skipToNext() {
        if (!this.queue.isEmpty()) {
            this.start(this.queue.removeFirst().spec());
        } else {
            this.stop();
        }
    }

    @Override
    public boolean choose(AiChoice choice) {
        if (!this.status.choices().contains(choice)) {
            return false;
        }

        switch (choice) {
            case STOP -> this.stop();
            case GUIDE_ME -> this.set(this.with(AiStatus.Phase.GUIDING));
            case NEXT_JOB -> this.skipToNext();
            default -> this.set(this.with(AiStatus.Phase.RUNNING));
        }

        return true;
    }

    @Override
    public boolean stashNow() {
        return this.status.job() instanceof JobSpec.Mine && this.status.active();
    }

    @Override
    public void dismiss() {
        if (this.status.phase() == AiStatus.Phase.DONE) {
            this.set(AiStatus.IDLE);
        }
    }

    @Override
    public void preview(JobSpec spec) {
        this.previewSpec = spec;
        if (spec instanceof JobSpec.GoTo g) {
            this.preview = this.previewTo(g);
        } else {
            // a farm's preview is its nearest ripe crops, as the engine gives it
            this.preview = spec instanceof JobSpec.Farm f && net.minecraft.client.Minecraft.getInstance().player != null
                    ? new RouteView(RouteView.State.READY, OVERWORLD, List.of(), List.of(), 0,
                    com.mentalfrostbyte.jello.ai.farm.FarmScan.ripe(f, net.minecraft.client.Minecraft.getInstance().player.blockPosition(), 32),
                    List.of(), null, List.of(), List.of(), null, List.of(), -1, -1, 0, 0, false, false, 0, null, null) : RouteView.NONE;
        }

        this.listeners.forEach(l -> l.previewChanged(this.preview));
    }

    /**
     * A plan like board 16's: from the player, planned block by block inside the loaded chunks and rough past them, three
     * blocks to break and a short bridge on the planned part.
     */
    private RouteView previewTo(JobSpec.GoTo g) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        BlockPos from = mc.player != null ? mc.player.blockPosition() : this.origin;
        List<BlockPos> all = AiDevHarness.ground(mc, line(from, g.pos(), 30.0F, 3));
        // planned block by block inside the loaded chunks, rough past them (the Atlas draws that edge)
        int r = mc.options.getEffectiveRenderDistance();
        List<BlockPos> path = new ArrayList<>();
        List<BlockPos> rough = new ArrayList<>();
        for (BlockPos p : all) {
            boolean loaded = Math.abs((p.getX() >> 4) - (from.getX() >> 4)) <= r && Math.abs((p.getZ() >> 4) - (from.getZ() >> 4)) <= r;
            if (loaded && rough.isEmpty()) {
                path.add(p);
            } else {
                rough.add(p);
            }
        }

        if (this.previewMode.equals("ready")) {
            path = all;
            rough = List.of();
        } else if (this.previewMode.equals("planning")) {
            return new RouteView(RouteView.State.PLANNING, g.dimension(), List.of(), List.of(), 0, List.of(), List.of(), g.pos(), List.of(),
                    List.of(), null, List.of(), -1, -1, 0, 0, false, false, 0, null, null);
        } else if (this.previewMode.equals("fail")) {
            return new RouteView(RouteView.State.FAILED, g.dimension(), List.of(), List.of(), 0, List.of(), List.of(), g.pos(), List.of(),
                    List.of(), null, List.of(), -1, -1, 0, 0, false, false, 220, null,
                    "It is inside a cave with no opening Jello knows. Go to the nearest point it can reach (12 m above), or let it dig in.");
        }

        int n = path.size();
        List<BlockPos> toBreak = n < 12 ? List.of() : List.of(path.get(n * 55 / 100).above(), path.get(n * 74 / 100).above(),
                path.get(n * 9 / 10).above());
        List<BlockPos> toPlace = n < 20 ? List.of() : path.subList(n * 36 / 100, n * 46 / 100).stream().map(BlockPos::below).toList();
        double distance = all.size() * 1.08;
        return new RouteView(RouteView.State.READY, g.dimension(), path, rough, 0, toBreak, toPlace, g.pos(), List.of(), List.of(), null,
                List.of(), distance, distance * 5.6, 18, 3, false, false, 30,
                "Crosses the river at the ford; no drops over 3 blocks, no lava within 4.", null);
    }

    @Override
    public RouteView previewRoute() {
        return this.preview;
    }

    @Override
    public @Nullable JobSpec previewSpec() {
        return this.previewSpec;
    }

    @Override
    public StartResult goPreview() {
        JobSpec spec = this.previewSpec;
        this.cancelPreview();
        return spec == null ? StartResult.refused("Nothing to start") : this.start(spec);
    }

    @Override
    public StartResult queuePreview() {
        JobSpec spec = this.previewSpec;
        this.cancelPreview();
        return spec == null ? StartResult.refused("Nothing to queue") : this.enqueue(spec);
    }

    @Override
    public void cancelPreview() {
        this.previewSpec = null;
        this.preview = RouteView.NONE;
    }

    @Override
    public Estimate estimate(JobSpec spec) {
        if (spec instanceof JobSpec.Area a) {
            long blocks = a.volume();
            return new Estimate(blocks, blocks * 5.3, Math.round(blocks * 0.838), 0, 12, true);
        }

        return Estimate.UNKNOWN;
    }

    @Override
    public List<QueuedJob> queue() {
        return List.copyOf(this.queue);
    }

    @Override
    public boolean removeQueued(long id) {
        return this.queue.removeIf(q -> q.id() == id);
    }

    @Override
    public boolean moveQueued(long id, int index) {
        for (int i = 0; i < this.queue.size(); i++) {
            if (this.queue.get(i).id() == id) {
                QueuedJob job = this.queue.remove(i);
                this.queue.add(Math.max(0, Math.min(index, this.queue.size())), job);
                this.listeners.forEach(AiListener::queueChanged);
                return true;
            }
        }

        return false;
    }

    @Override
    public void clearQueue() {
        this.queue.clear();
    }

    @Override
    public List<JobRecord> history() {
        return List.copyOf(this.history);
    }

    @Override
    public StartResult runAgain(long recordId) {
        for (JobRecord r : this.history) {
            if (r.id() == recordId) {
                return this.start(r.spec());
            }
        }

        if (this.status.finished() != null && this.status.finished().id() == recordId) {
            return this.start(this.status.finished().spec());
        }

        return StartResult.refused("Not in the history");
    }

    @Override
    public Known known(String blockId) {
        int h = Math.floorMod(blockId.hashCode(), 7);
        if (this.legit) {
            return h == 0 ? Known.NONE : new Known(h, this.origin.offset(4 * h, -20, 3 * h), 9.0 + h * 5, true);
        }

        return new Known(3 + h * 6, this.origin.offset(4 * h, -20, 3 * h), 9.0 + h * 5, false);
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
        BlockPos block = this.origin.offset(38, -1, -12);
        return new LookTarget(block, block.above(), "minecraft:stone", OVERWORLD, 40.0);
    }

    @Override
    public AiSettings settings() {
        return this.settings;
    }

    @Override
    public List<EngineCard> engines() {
        boolean running = this.status.active();
        return List.of(
                new EngineCard(AiSettings.Engine.JELLO_AI, "Jello AI", "1.0", true, running ? EngineCard.State.IN_USE : EngineCard.State.READY,
                        14_200_000L, 1240, 40, 412),
                new EngineCard(AiSettings.Engine.BARITONE, "Baritone", W2Services.hasBaritone() ? "1.20.0" : null, false,
                        !W2Services.hasBaritone() ? EngineCard.State.NOT_INSTALLED : this.legit ? EngineCard.State.OFF_HERE : EngineCard.State.STANDBY,
                        0, 0, -1, 0));
    }

    @Override
    public EngineCard.Assignment assignment(EngineCard.Capability capability) {
        return switch (capability) {
            case GOTO, MINE, AREA, FARM -> new EngineCard.Assignment(EngineCard.Doer.JELLO_AI, EngineCard.Doer.JELLO_AI);
            case ELYTRA, CONSOLE -> new EngineCard.Assignment(W2Services.hasBaritone() ? EngineCard.Doer.BARITONE : EngineCard.Doer.NOBODY,
                    EngineCard.Doer.NOBODY);
            case BUILD -> new EngineCard.Assignment(W2Services.hasBaritone() ? EngineCard.Doer.BARITONE : EngineCard.Doer.PRINTER,
                    EngineCard.Doer.PRINTER);
        };
    }

    @Override
    public Permission permission(Permission.Activity activity) {
        return switch (activity) {
            case WALK -> this.walk;
            case MINE -> this.mine;
            case FARM -> this.farm;
        };
    }

    @Override
    public void answerServer(boolean allow) {
        this.walk = allow ? Permission.ALLOWED : new Permission(Permission.Value.GUIDE_ONLY, "smp.example.net", null);
        this.mine = allow ? Permission.ALLOWED : new Permission(Permission.Value.OFF, "smp.example.net", null);
        this.farm = this.mine;
    }

    @Override
    public void acknowledgeRules(boolean dontAskAgain) {
    }

    @Override
    public boolean execute(String line) {
        return false;
    }

    /** A little of the engine's grammar for board 27's suggestions: whole lines, as the engine answers. */
    @Override
    public List<String> complete(String partial) {
        String[] words = partial.split(" ", -1);
        String head = partial.substring(0, partial.lastIndexOf(' ') + 1);
        List<String> next = switch (words.length) {
            case 1 -> List.of("goto", "mine", "area", "follow", "explore", "queue", "stop", "pause");
            case 2 -> words[0].equals("mine") ? List.of("diamond", "iron", "gold", "redstone", "coal")
                    : words[0].equals("goto") ? List.of("Home", "Village", "Old Mine", "Storage") : List.of();
            case 4 -> words[0].equals("mine") ? List.of("branch", "strip", "nearest", "tunnel") : List.of();
            default -> List.of();
        };
        return next.stream().map(word -> head + word).toList();
    }
}
