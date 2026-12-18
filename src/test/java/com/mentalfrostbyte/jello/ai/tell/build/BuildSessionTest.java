package com.mentalfrostbyte.jello.ai.tell.build;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;

import static com.mentalfrostbyte.jello.ai.tell.build.ModuleWriterTest.AUTO_APPLE;
import static com.mentalfrostbyte.jello.ai.tell.build.ModuleWriterTest.autoApplePlan;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Build a module's conversation: a request builds, a later one changes it, switching on reaches the engine. */
class BuildSessionTest {
    private final AtomicLong clock = new AtomicLong(1_000L);
    private final StubModuleEngine engine = new StubModuleEngine();

    private BuildSession session(ModuleWriterTest.FakeModel model, Executor worker) {
        return new BuildSession(model, this.engine, worker, Runnable::run, this.clock::get);
    }

    @Test
    void aRequestBuildsTheModuleAndLeavesItOff() {
        BuildSession session = this.session(new ModuleWriterTest.FakeModel().then(autoApplePlan()).then(AUTO_APPLE), Runnable::run);
        assertFalse(session.started());
        assertTrue(session.send("  When my health drops below 6, eat a golden apple.  "));
        assertEquals("When my health drops below 6, eat a golden apple.", session.request());
        assertEquals(1_000L, session.sentAt());
        assertFalse(session.building());
        assertFalse(session.change());
        BuildView done = session.view(Long.MAX_VALUE - 1);
        assertEquals(BuildRun.Outcome.READY, done.outcome);
        assertNotNull(done.installed);
        assertEquals("Auto Apple", done.installed.name());
        assertEquals(AUTO_APPLE, session.script());
        assertFalse(this.engine.isOn("Auto Apple"));
        assertTrue(session.worthReopening());
    }

    @Test
    void switchingOnReachesTheEngineOnce() {
        BuildSession session = this.session(new ModuleWriterTest.FakeModel().then(autoApplePlan()).then(AUTO_APPLE), Runnable::run);
        session.send("eat a golden apple when my health is low");
        this.clock.set(90_000L);
        assertTrue(session.switchOn());
        assertTrue(this.engine.isOn("Auto Apple"));
        assertTrue(session.on());
        assertEquals(90_000L, session.onAt());
        assertFalse(session.switchOn());
        assertFalse(session.worthReopening());
    }

    @Test
    void aSecondRequestChangesTheReadyModule() {
        ModuleWriterTest.FakeModel model = new ModuleWriterTest.FakeModel().then(autoApplePlan()).then(AUTO_APPLE)
                .then(autoApplePlan()).then(AUTO_APPLE.replace("slider(6, 1, 19)", "slider(8, 1, 19)"));
        BuildSession session = this.session(model, Runnable::run);
        session.send("eat a golden apple when my health is low");
        assertTrue(session.send("Make it 4 hearts"));
        assertTrue(session.change());
        assertTrue(model.calls.get(3).turns().get(0).text().contains("Change this script"));
        assertTrue(session.script().contains("slider(8, 1, 19)"));
    }

    @Test
    void aRequestWhileOneBuildsIsIgnored() {
        List<Runnable> queued = new ArrayList<>();
        BuildSession session = this.session(new ModuleWriterTest.FakeModel().then(autoApplePlan()).then(AUTO_APPLE), queued::add);
        assertTrue(session.send("eat a golden apple when my health is low"));
        assertTrue(session.building());
        assertTrue(session.worthReopening());
        assertFalse(session.send("something else"));
        assertFalse(session.send("   "));
        assertEquals(1, queued.size());
        queued.get(0).run();
        assertFalse(session.building());
        assertEquals("eat a golden apple when my health is low", session.request());
    }

    @Test
    void aCancelledBuildShowsNothingMore() {
        List<Runnable> queued = new ArrayList<>();
        BuildSession session = this.session(new ModuleWriterTest.FakeModel().then(autoApplePlan()).then(AUTO_APPLE), queued::add);
        session.send("eat a golden apple when my health is low");
        session.cancel();
        queued.get(0).run();
        assertNull(this.engine.installed("Auto Apple"));
        assertFalse(session.worthReopening());
    }

    @Test
    void notNowKeepsItSavedButStartsAfresh() {
        BuildSession session = this.session(new ModuleWriterTest.FakeModel().then(autoApplePlan()).then(AUTO_APPLE), Runnable::run);
        session.send("eat a golden apple when my health is low");
        session.dismiss();
        assertNotNull(this.engine.installed("Auto Apple"));
        assertFalse(this.engine.isOn("Auto Apple"));
        assertFalse(session.worthReopening());
    }
}
