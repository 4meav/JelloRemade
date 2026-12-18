package com.mentalfrostbyte.jello.ai.api;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JelloAiFacadeTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    @Test
    void idleUntilInstalled() {
        JelloAi.install(null);
        JelloAi ai = JelloAi.get();
        assertSame(JelloAi.IDLE, ai);
        assertSame(AiStatus.IDLE, ai.status());
        assertSame(RouteView.NONE, ai.route());
        assertFalse(ai.available());
        assertNotNull(ai.unavailableReason());
        StartResult result = ai.start(JobSpec.GoTo.near(BlockPos.ZERO, Level.OVERWORLD, "Spawn"));
        assertEquals(StartResult.Outcome.REFUSED, result.outcome());
        assertFalse(result.accepted());
        assertTrue(ai.queue().isEmpty());
        assertTrue(ai.history().isEmpty());
        assertEquals(2, ai.engines().size());
        assertEquals(1, ai.known(List.of("minecraft:diamond_ore")).size());
    }

    @Test
    void installSwapsTheEngine() {
        JelloAi fake = new IdleJelloAi();
        JelloAi.install(fake);
        try {
            assertSame(fake, JelloAi.get());
        } finally {
            JelloAi.install(null);
        }
        assertSame(JelloAi.IDLE, JelloAi.get());
    }

    @Test
    void settingsClampAndSave() {
        AiSettings settings = new AiSettings();
        int[] saves = {0};
        settings.setOnChange(() -> saves[0]++);
        settings.setMaxDrop(9);
        assertEquals(5, settings.maxDrop());
        settings.setParkour(true);
        assertTrue(settings.effectiveParkour(false));
        assertFalse(settings.effectiveParkour(true));
        settings.setTurning(AiSettings.Turning.QUICK);
        assertEquals(AiSettings.Turning.HUMAN, settings.effectiveTurning(true));
        settings.setServerAnswer("smp.example.net", true);
        assertEquals(Boolean.TRUE, settings.serverAnswers().get("smp.example.net"));
        assertEquals(4, saves[0]);
    }

    @Test
    void lavaDefaultsToSeal() {
        assertEquals(AiSettings.LavaAction.SEAL, new AiSettings().lava());
    }

    @Test
    void checkWithoutStarting() {
        JobSpec walk = JobSpec.GoTo.near(BlockPos.ZERO, Level.OVERWORLD, "Spawn");
        JobSpec mine = new JobSpec.Mine(List.of("minecraft:diamond_ore"), 8, JobSpec.Pattern.BRANCH, -58, 3, 16, 1, 2,
                null, true, MineRules.DEFAULTS, "8 diamonds");
        assertEquals(Permission.Activity.WALK, walk.activity());
        assertEquals(Permission.Activity.WALK, new JobSpec.Follow("Steve", false, 3, "Steve").activity());
        assertEquals(Permission.Activity.MINE, mine.activity());

        JobCheck idle = JelloAi.IDLE.check(walk);
        assertEquals(StartResult.Outcome.REFUSED, idle.verdict().outcome());
        assertFalse(idle.runs());
        assertSame(Estimate.UNKNOWN, idle.estimate());

        Permission[] rules = {Permission.ALLOWED};
        JelloAi ai = new JelloAi() {
            // Only what check reads; the rest is the idle engine.
            private final JelloAi idleEngine = new IdleJelloAi();

            @Override
            public boolean available() {
                return true;
            }

            @Override
            public Permission permission(Permission.Activity activity) {
                return activity == Permission.Activity.MINE ? rules[0] : Permission.ALLOWED;
            }

            // Delegates below.
            @Override public String unavailableReason() { return null; }
            @Override public boolean legit() { return true; }
            @Override public AiStatus status() { return this.idleEngine.status(); }
            @Override public RouteView route() { return this.idleEngine.route(); }
            @Override public void addListener(AiListener listener) { }
            @Override public void removeListener(AiListener listener) { }
            @Override public StartResult start(JobSpec spec) { return this.idleEngine.start(spec); }
            @Override public StartResult enqueue(JobSpec spec) { return this.idleEngine.enqueue(spec); }
            @Override public void pause() { }
            @Override public void resume() { }
            @Override public void togglePause() { }
            @Override public boolean isPaused() { return false; }
            @Override public void stop() { }
            @Override public void skipToNext() { }
            @Override public boolean choose(AiChoice choice) { return false; }
            @Override public boolean stashNow() { return false; }
            @Override public void dismiss() { }
            @Override public void preview(JobSpec spec) { }
            @Override public RouteView previewRoute() { return RouteView.NONE; }
            @Override public JobSpec previewSpec() { return null; }
            @Override public StartResult goPreview() { return this.idleEngine.goPreview(); }
            @Override public StartResult queuePreview() { return this.idleEngine.queuePreview(); }
            @Override public void cancelPreview() { }
            @Override public Estimate estimate(JobSpec spec) { return new Estimate(40, 900, 40, 1, 0, true); }
            @Override public List<QueuedJob> queue() { return List.of(); }
            @Override public boolean removeQueued(long id) { return false; }
            @Override public boolean moveQueued(long id, int index) { return false; }
            @Override public void clearQueue() { }
            @Override public List<JobRecord> history() { return List.of(); }
            @Override public StartResult runAgain(long recordId) { return this.idleEngine.runAgain(recordId); }
            @Override public Known known(String blockId) { return this.idleEngine.known(blockId); }
            @Override public java.util.Map<String, Known> known(List<String> blockIds) { return this.idleEngine.known(blockIds); }
            @Override public LookTarget lookTarget(int maxDistance) { return null; }
            @Override public AiSettings settings() { return this.idleEngine.settings(); }
            @Override public List<EngineCard> engines() { return this.idleEngine.engines(); }
            @Override public EngineCard.Assignment assignment(EngineCard.Capability capability) { return this.idleEngine.assignment(capability); }
            @Override public void answerServer(boolean allow) { }
            @Override public void acknowledgeRules(boolean dontAskAgain) { }
            @Override public boolean execute(String line) { return false; }
            @Override public List<String> complete(String partial) { return List.of(); }
        };

        JobCheck ok = ai.check(mine);
        assertTrue(ok.runs());
        assertEquals(StartResult.Outcome.STARTED, ok.verdict().outcome());
        assertEquals(40, ok.estimate().blocks());

        rules[0] = new Permission(Permission.Value.ASK, "smp.example.net", null);
        JobCheck ask = ai.check(mine);
        assertEquals(StartResult.Outcome.NEEDS_ANSWER, ask.verdict().outcome());
        assertEquals(Permission.Value.ASK, ask.verdict().ask());
        assertTrue(ai.check(walk).runs());

        rules[0] = new Permission(Permission.Value.OFF, "smp.example.net", "No auto mining");
        assertEquals(StartResult.Outcome.REFUSED, ai.check(mine).verdict().outcome());
        rules[0] = new Permission(Permission.Value.AGAINST_RULES, "smp.example.net", null);
        assertTrue(ai.check(mine).runs());
    }

    @Test
    void routeDetailPartsAndTimes() {
        RouteDetail.Move W = RouteDetail.Move.WALK;
        RouteDetail.Move J = RouteDetail.Move.JUMP;
        RouteDetail.Move P = RouteDetail.Move.PLACE;
        RouteDetail.Move[] moves = {null, W, W, J, P, P, W};
        float[] ticks = {5, 4, 8, 14, 30, 50, 54};
        RouteDetail.Hazard lava = new RouteDetail.Hazard(RouteDetail.Hazard.Kind.LAVA, new BlockPos(1, 2, 3), 4, 0);
        RouteDetail.DigBox box = new RouteDetail.DigBox(RouteDetail.DigBox.Kind.TUNNEL, new BlockPos(5, 11, 0),
                new BlockPos(1, 10, 0));
        RouteDetail detail = RouteDetail.of(moves, ticks, List.of(lava), List.of(box));
        moves[2] = J;
        ticks[3] = 0;

        assertEquals(7, detail.size());
        assertEquals(W, detail.move(0));
        assertEquals(W, detail.move(2));
        assertEquals(0f, detail.ticksAt(0));
        assertEquals(8f, detail.ticksAt(2));
        assertEquals(14f, detail.ticksAt(3));
        assertEquals(40f, detail.ticksBetween(3, 6));
        assertEquals(54f, detail.totalTicks());
        assertEquals(List.of(new RouteDetail.Part(W, 0, 2), new RouteDetail.Part(J, 2, 3),
                new RouteDetail.Part(P, 3, 5), new RouteDetail.Part(W, 5, 6)), detail.parts());
        assertEquals(0, detail.partOf(0));
        assertEquals(0, detail.partOf(2));
        assertEquals(1, detail.partOf(3));
        assertEquals(2, detail.partOf(5));
        assertEquals(3, detail.partOf(6));
        assertEquals(-1, detail.partOf(7));
        assertEquals(new BlockPos(1, 10, 0), detail.digBoxes().get(0).min());
        assertEquals(10, detail.digBoxes().get(0).volume());
        assertThrows(UnsupportedOperationException.class, () -> detail.hazards().clear());
        assertEquals(0, detail.withHazards(List.of()).hazards().size());
        assertSame(detail.parts(), detail.withHazards(List.of()).parts());

        assertTrue(RouteDetail.NONE.isEmpty());
        assertTrue(RouteDetail.NONE.parts().isEmpty());
        assertEquals(-1, RouteDetail.NONE.partOf(0));
        assertSame(RouteDetail.NONE, RouteView.NONE.detail());
        assertTrue(RouteDetail.of(new RouteDetail.Move[] {W}, new float[] {0}, List.of(), List.of()).parts().isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> RouteDetail.of(new RouteDetail.Move[] {W, W}, new float[] {0}, List.of(), List.of()));
    }

    @Test
    void originsForQueueAndHistory() {
        JobSpec walk = JobSpec.GoTo.near(BlockPos.ZERO, Level.OVERWORLD, "Spawn");
        assertSame(Origin.PLAYER, new QueuedJob(1, walk, 0).origin());
        Origin agent = Origin.agent("Planner bot");
        assertEquals("Planner bot", new QueuedJob(2, walk, 0, agent).origin().displayName());
        JobRecord record = new JobRecord(3, walk, JobRecord.Outcome.DONE, null, "Jello AI", 0, 10, null, 4,
                java.util.Map.of(), null, List.of());
        assertSame(Origin.PLAYER, record.origin());
        assertEquals("Tell Jello", Origin.TELL_JELLO.displayName());
        assertNull(new Origin(Origin.Kind.PLAYER, "ignored").name());
        assertThrows(IllegalArgumentException.class, () -> Origin.agent(" "));
        assertEquals(StartResult.Outcome.REFUSED, JelloAi.IDLE.start(walk, agent).outcome());
        assertEquals(StartResult.Outcome.REFUSED, JelloAi.IDLE.enqueue(walk, Origin.TELL_JELLO).outcome());
    }

    @Test
    void areaSize() {
        JobSpec.Area area = new JobSpec.Area(new BlockPos(100, 60, -200), new BlockPos(112, 49, -188),
                JobSpec.AreaOrder.LAYERS, JobSpec.Keep.ORES, true, true, MineRules.DEFAULTS, "Box");
        assertEquals(13, area.sizeX());
        assertEquals(12, area.sizeY());
        assertEquals(13, area.sizeZ());
        assertEquals(2028, area.volume());
    }
}
