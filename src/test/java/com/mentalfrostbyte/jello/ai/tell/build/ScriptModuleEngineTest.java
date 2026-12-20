package com.mentalfrostbyte.jello.ai.tell.build;

import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.script.ScriptModules;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Build a module over the script engine's facade: what the stage, the card and the tests get from it. */
class ScriptModuleEngineTest {
    private static final ScriptModules.Safety SANDBOX = new ScriptModules.Safety("sandbox", "Only Jello's hooks",
            ScriptModules.Safety.Status.PASS, "It can't touch your files, the network or other programs.");
    private static final ScriptModules.Safety SERVER = new ScriptModules.Safety("server", "Server rules",
            ScriptModules.Safety.Status.PASS, "Allowed on play.example.net.");
    private static final ScriptModules.Safety LEGIT = new ScriptModules.Safety("legit", "Jello Legit",
            ScriptModules.Safety.Status.PASS, "Within Jello Legit's limits.");

    /** The engine's answers for Auto Apple, as its hand-in gives them; anything else is what the test sets. */
    static class FakeScripts implements ScriptModules {
        @Nullable String notReady;
        @Nullable Problem problem;
        List<Safety> safety = List.of(SANDBOX, SERVER, LEGIT);
        @Nullable Blocked blocked;
        @Nullable String refusal;
        boolean canComeOn = true;
        int checks;
        final List<List<Scenario>> tested = new ArrayList<>();
        final List<Installed> installed = new ArrayList<>();

        @Override
        public Check check(String source) {
            this.checks++;
            if (this.problem != null) {
                return new Check(List.of(this.problem), null, null, null, List.of(), List.of(), List.of(), List.of(),
                        List.of());
            }
            if (this.notReady != null) {
                return new Check(List.of(new Problem(0, 0, this.notReady)), null, null, null, List.of(), List.of(),
                        List.of(), List.of(), List.of());
            }
            Setting below = new Setting("below", "Health below", Setting.Kind.SLIDER, "6", 1, 19, 1, List.of(),
                    "6 · 3 hearts", 3);
            List<Block> blocks = List.of(
                    new Block(Block.Kind.SETTING, "Health below 6 · 3 hearts", 3, 0,
                            List.of(new Block.Value("6", "below", 13, 14))),
                    new Block(Block.Kind.WHEN, "Your health changes", 5, 0),
                    new Block(Block.Kind.IF, "Health is below 6 and no menu is open", 6, 0,
                            List.of(new Block.Value("6", "below", 16, 17)), List.of(new Block.Span(0, 17), new Block.Span(22, 37))),
                    new Block(Block.Kind.DO, "Eat a golden apple from your hotbar or inventory", 8, 0,
                            List.of(new Block.Value("golden apple", null, 6, 18))));
            return new Check(List.of(), "auto_apple", "Auto Apple", "Player",
                    List.of("health.changed", "player.health", "screen.open"), List.of("inventory.eat"), List.of(below),
                    blocks, this.safety, this.blocked);
        }

        @Override
        public TestRun test(String source, List<Scenario> scenarios) {
            this.tested.add(scenarios);
            List<Result> out = new ArrayList<>();
            for (Scenario s : scenarios) {
                boolean acts = Double.valueOf(5.0).equals(s.values().get("player.health"))
                        && !Boolean.TRUE.equals(s.values().get("screen.open"));
                String outcome = acts ? "Ate a golden apple · health 5 → 9" : "Did nothing";
                out.add(new Result(s, outcome, acts ? List.of("inventory.eat") : List.of(),
                        s.expectAction() == null || s.expectAction() == acts, null));
            }
            return new TestRun(out, List.of());
        }

        @Override
        public List<Scenario> defaultScenarios(String source) {
            return List.of(
                    new Scenario("Health drops to 5, no menu open", "health.changed",
                            Map.of("player.health", 5.0, "screen.open", false), true),
                    new Scenario("Health 5, inventory open", "health.changed",
                            Map.of("player.health", 5.0, "screen.open", true), false));
        }

        @Override
        public Install install(String source) {
            if (this.refusal != null) {
                return new Install(null, List.of(), this.refusal);
            }
            this.installed.add(new Installed("auto_apple", "Auto Apple", "Player", false, source,
                    this.canComeOn ? null : "Script modules are off in No Addons"));
            return new Install("auto_apple", List.of(), null);
        }

        @Override
        public boolean remove(String id) {
            return this.installed.removeIf(m -> m.id().equals(id));
        }

        @Override
        public List<Installed> installed() {
            return this.installed;
        }

        @Override
        public boolean setEnabled(String id, boolean on) {
            return this.canComeOn && this.installed.stream().anyMatch(m -> m.id().equals(id));
        }

        @Override
        public Catalogue catalogue() {
            return new Catalogue("Jello script", List.of("Player"), List.of(), "on health.changed { … }");
        }
    }

    private final FakeScripts scripts = new FakeScripts();
    private final ScriptModuleEngine engine = new ScriptModuleEngine(this.scripts, new ScriptModuleEngine.OnClient() {
        @Override
        public <T> T call(Supplier<T> call) {
            return call.get();
        }
    });

    @Test
    void aProblemsColumnFollowsItsMessage() {
        this.scripts.problem = new ScriptModules.Problem(8, 24, "Expected a number");
        ModuleEngine.Check check = this.engine.check("module \"Auto Apple\" in Player");
        assertEquals(List.of(new ModuleEngine.Problem(8, "Expected a number (column 24)")), check.problems());
    }

    @Test
    void anEngineThatIsntThereSaysSoOnceAndNothingIsBuilt() {
        this.scripts.notReady = "The script engine isn't ready yet";
        assertEquals("The script engine isn't ready yet", this.engine.unavailable());
        assertEquals("The script engine isn't ready yet", this.engine.unavailable());
        assertEquals(1, this.scripts.checks);
        BuildSession session = new BuildSession(new ModuleWriterTest.FakeModel(), this.engine, Runnable::run, Runnable::run,
                () -> 1_000L);
        assertFalse(session.send("make a module that eats when my health is low"));
        assertFalse(session.started());
    }

    @Test
    void aWorkingEngineIsReady() {
        assertNull(this.engine.unavailable());
        assertEquals("on health.changed { … }", this.engine.catalogue());
    }

    @Test
    void theJoinedRuleBecomesOneBlockAConditionWithItsSettingAsAPill() {
        ModuleEngine.Check check = this.engine.check(ScriptModuleEngine.PROBE);
        assertTrue(check.passed());
        ModuleEngine.Summary sum = check.summary();
        assertNotNull(sum);
        assertEquals("Auto Apple", sum.name());
        assertEquals("Player", sum.category());
        assertEquals(9, sum.lines());
        List<ModuleEngine.Block> b = sum.blocks();
        assertEquals(5, b.size());
        assertEquals(ModuleEngine.Kind.SETTING, b.get(0).kind());
        assertEquals(ModuleEngine.Kind.WHEN, b.get(1).kind());
        assertEquals("Health is below 6", b.get(2).text());
        assertEquals(List.of("6"), b.get(2).values());
        assertEquals("No menu is open", b.get(3).text());
        assertEquals(List.of(), b.get(3).values());
        assertEquals(ModuleEngine.Kind.DO, b.get(4).kind());
        assertEquals(List.of("golden apple"), b.get(4).values());
        ModuleEngine.Setting below = sum.settings().get(0);
        assertEquals(ModuleEngine.SettingType.SLIDER, below.type());
        assertEquals(6.0, below.value());
        assertEquals("6 · 3 hearts", below.shown());
        assertEquals(List.of(SANDBOX.reason(), SERVER.reason()), sum.safety());
    }

    @Test
    void anIfRowSplitsWhereTheEngineSaysNotOnTheWord() {
        String text = "Gesundheit ist unter 6 und kein Menü ist offen";
        int six = text.indexOf('6');
        int und = text.indexOf(" und ");
        ScriptModules.Block row = new ScriptModules.Block(ScriptModules.Block.Kind.IF, text, 6, 0,
                List.of(new ScriptModules.Block.Value("6", "below", six, six + 1)),
                List.of(new ScriptModules.Block.Span(0, und), new ScriptModules.Block.Span(und + 5, text.length())));
        List<ModuleEngine.Block> b = blocks(row);
        assertEquals(2, b.size());
        assertEquals("Gesundheit ist unter 6", b.get(0).text());
        assertEquals(List.of("6"), b.get(0).values());
        assertEquals("Kein Menü ist offen", b.get(1).text());
        assertEquals(List.of(), b.get(1).values());
    }

    @Test
    void oneConditionIsOneBlockWhateverItsWords() {
        String text = "The message contains “rock and roll”";
        int song = text.indexOf("rock and roll");
        ScriptModules.Block row = new ScriptModules.Block(ScriptModules.Block.Kind.IF, text, 4, 0,
                List.of(new ScriptModules.Block.Value("rock and roll", null, song, song + 13)),
                List.of(new ScriptModules.Block.Span(0, text.length())));
        List<ModuleEngine.Block> b = blocks(row);
        assertEquals(1, b.size());
        assertEquals(text, b.get(0).text());
        assertEquals(List.of("rock and roll"), b.get(0).values());
    }

    private static List<ModuleEngine.Block> blocks(ScriptModules.Block row) {
        return ScriptModuleEngine.blocks(new ScriptModules.Check(List.of(), "test", "Test", "Misc", List.of(), List.of(),
                List.of(), List.of(row), List.of()));
    }

    @Test
    void aServersBanNamesTheRuleAndTheBlocksItIsAbout() {
        this.scripts.blocked = new ScriptModules.Blocked("MCC Island", "MCC Island's rules ban automation",
                "MCC Island's rules ban automation. Modules you build can't act for you here.",
                "It can run where automation is allowed.", List.of(3));
        ModuleEngine.Check check = this.engine.check(ScriptModuleEngine.PROBE);
        assertFalse(check.passed());
        assertTrue(check.problems().isEmpty());
        assertEquals("MCC Island", check.blocked().server());
        assertEquals("MCC Island's rules ban automation", check.blocked().rule());
        assertEquals("It can run where automation is allowed.", check.blocked().elsewhere());
        // The engine's fourth row is the stage's fifth block: the IF row before it has two conditions.
        assertEquals(List.of(4), check.blocked().blocks());
        assertEquals(ModuleEngine.Kind.DO, check.summary().blocks().get(4).kind());
    }

    @Test
    void theEnginesTestsAndTheModelsRunnableOnesRunTogether() {
        List<ModuleEngine.Scenario> scenarios = new ArrayList<>(this.engine.defaultScenarios(ScriptModuleEngine.PROBE));
        assertEquals(2, scenarios.size());
        assertEquals("health.changed", scenarios.get(0).event());
        assertEquals(Boolean.TRUE, scenarios.get(0).acts());
        assertEquals("acts", scenarios.get(0).expect());
        scenarios.add(new ModuleEngine.Scenario("Health 3", "Health 3", "Eats", "health.changed",
                Map.of("player.health", 3.0), true));
        scenarios.add(new ModuleEngine.Scenario("No event", "No event", "Waits"));
        scenarios.add(new ModuleEngine.Scenario("Joins", "Joins", "Waits", "world.joined", Map.of(), false));
        ModuleEngine.TestRun run = this.engine.test(ScriptModuleEngine.PROBE, scenarios);
        assertEquals(3, this.scripts.tested.get(0).size());
        assertEquals(3, run.outcomes().size());
        assertEquals("Ate a golden apple · health 5 → 9", run.outcomes().get(0).result());
        assertTrue(run.outcomes().get(1).passed());
        assertFalse(run.outcomes().get(2).passed());
        assertEquals("Health 3", run.outcomes().get(2).scenario().given());
    }

    @Test
    void installingSwitchesOnByTheModulesName() throws ModuleEngine.EngineException {
        ModuleEngine.Installed installed = this.engine.install(ScriptModuleEngine.PROBE);
        assertEquals("Auto Apple", installed.name());
        assertEquals("Player", installed.category());
        assertNull(this.engine.setOn("Auto Apple", true));
        assertEquals("No module called Fly", this.engine.setOn("Fly", true));
        this.engine.remove("Auto Apple");
        assertTrue(this.scripts.installed.isEmpty());
    }

    @Test
    void whyItCantComeOnComesFromTheEngine() throws ModuleEngine.EngineException {
        this.scripts.canComeOn = false;
        this.engine.install(ScriptModuleEngine.PROBE);
        assertEquals("Script modules are off in No Addons", this.engine.setOn("Auto Apple", true));
    }

    @Test
    void aRefusedInstallSaysWhy() {
        this.scripts.refusal = "Jello already has a module called Auto Apple";
        ModuleEngine.EngineException e = assertThrows(ModuleEngine.EngineException.class,
                () -> this.engine.install(ScriptModuleEngine.PROBE));
        assertEquals("Jello already has a module called Auto Apple", e.getMessage());
    }

    @Test
    void theModelsTestValuesKeepOnlyPlainOnes() {
        Map<String, Object> values = ModulePlan.values(JsonParser.parseString(
                "{\"player.health\": 5, \"screen.open\": true, \"item\": \"golden_apple\", \"bad\": {\"x\": 1}, \"list\": [1]}"));
        assertEquals(Map.of("player.health", 5.0, "screen.open", true, "item", "golden_apple"), values);
        assertTrue(ModulePlan.values(null).isEmpty());
    }
}
