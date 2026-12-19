package com.mentalfrostbyte.jello.script;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The script engine away from the game: parser, checker, card words, interpreter, budget, sandbox, safety. */
class ScriptEngineTest {
    static final String AUTO_APPLE = """
            module "Auto Apple" in Player

            setting below = slider(6, 1, 19)

            on health.changed {
              if player.health >= below: stop
              if screen.open: stop
              inventory.eat("golden_apple")
            }
            """;

    private final ScriptEngine engine = new ScriptEngine(() -> ScriptSafety.OFFLINE, null);

    private static String rows(List<ScriptModules.Block> blocks) {
        StringBuilder s = new StringBuilder();
        for (ScriptModules.Block b : blocks) {
            s.append("  ".repeat(b.depth())).append(b.kind()).append(' ').append(b.text()).append('\n');
        }
        return s.toString();
    }

    /** Each row's chips, one a line ("IF 6 = below"), after checking each sits in the row's text where it says. */
    private static String chips(List<ScriptModules.Block> blocks) {
        StringBuilder s = new StringBuilder();
        for (ScriptModules.Block b : blocks) {
            for (ScriptModules.Block.Value v : b.values()) {
                assertEquals(v.text(), b.text().substring(v.start(), v.end()), b.text());
                s.append(b.kind()).append(' ').append(v.text()).append(v.setting() == null ? "" : " = " + v.setting()).append('\n');
            }
        }
        return s.toString();
    }

    private ScriptModules.Problem onlyProblem(String source) {
        ScriptModules.Check check = this.engine.check(source);
        assertFalse(check.ok(), "expected a problem in:\n" + source);
        return check.problems().get(0);
    }

    // ---- the mockup's script -----------------------------------------------------------------------------------------

    @Test
    void autoAppleChecksAndReadsAsTheMockupShowsIt() {
        ScriptModules.Check check = this.engine.check(AUTO_APPLE);
        assertTrue(check.ok(), check.problems().toString());
        assertEquals("auto_apple", check.id());
        assertEquals("Auto Apple", check.name());
        assertEquals("Player", check.category());
        assertEquals(List.of("health.changed", "player.health", "screen.open"), check.hooks());
        assertEquals(List.of("inventory.eat"), check.actions());

        ScriptModules.Setting below = check.settings().get(0);
        assertEquals("Health below", below.label());
        assertEquals(ScriptModules.Setting.Kind.SLIDER, below.kind());
        assertEquals("6 · 3 hearts", below.shown());
        assertEquals(1, below.min());
        assertEquals(19, below.max());
        assertEquals(1, below.step());

        assertEquals("""
                SETTING Health below 6 · 3 hearts
                WHEN Your health changes
                IF Health is below 6 and no menu is open
                DO Eat a golden apple from your hotbar or inventory
                """, rows(check.blocks()));

        // The card's chips: "Health below [6] · 3 hearts", "Health is below [6] and no menu is open", "Eat a [golden apple]".
        assertEquals(List.of(new ScriptModules.Block.Value("6", "below", 13, 14)), check.blocks().get(0).values());
        assertEquals(List.of(), check.blocks().get(1).values());
        assertEquals(List.of(new ScriptModules.Block.Value("6", "below", 16, 17)), check.blocks().get(2).values());
        assertEquals(List.of(new ScriptModules.Block.Value("golden apple", null, 6, 18)), check.blocks().get(3).values());
    }

    @Test
    void valuesAreTheChipsTheCardShows() {
        ScriptModules.Check check = this.engine.check("""
                module "Chips" in Misc
                setting near = slider(8, 1, 32)
                on key.pressed("r") {
                  if player.hunger < 10 {
                    inventory.eat("bread")
                  }
                  hotbar.select(3)
                  module.on("Sprint")
                }
                on chat.received {
                  if contains(event.message, "home"): stop
                  chat.local("Hello " + event.message)
                }
                every 100 ticks {
                  if players.nearby(near) > 0 {
                    toast("Someone is near")
                  }
                }
                """);
        assertTrue(check.ok(), check.problems().toString());
        // Messages the script shows are not chips; numbers, items, keys, module names and settings' values are.
        assertEquals("""
                SETTING 8 = near
                WHEN R
                IF 10
                DO bread
                DO 3
                DO Sprint
                IF home
                WHEN 5
                IF 8 = near
                IF 0
                """, chips(check.blocks()));
        // The rows read as before: the marks never show.
        for (ScriptModules.Block b : check.blocks()) {
            assertTrue(b.text().chars().noneMatch(c -> c >= 0xE000 && c <= 0xE002), b.text());
        }
    }

    private static List<String> conditionTexts(ScriptModules.Block b) {
        return b.conditions().stream().map(c -> b.text().substring(c.start(), c.end())).toList();
    }

    /** An IF row says where each condition is, from the script's own and/or/not: never from the words. */
    @Test
    void ifRowsSayWhereEachConditionIs() throws Exception {
        ScriptModules.Check apple = this.engine.check(AUTO_APPLE);
        assertEquals(List.of(new ScriptModules.Block.Span(0, 17), new ScriptModules.Block.Span(22, 37)), apple.blocks().get(2).conditions());
        assertEquals(List.of(), apple.blocks().get(1).conditions());
        assertEquals(List.of(), apple.blocks().get(3).conditions());

        ScriptModules.Check check = this.engine.check("""
                module "Splits" in Misc
                on chat.received {
                  if contains(event.message, "rock and roll"): stop
                  if screen.open or player.sneaking: stop
                  if player.health < 5 and player.hunger < 5 or player.armor > 10 {
                    toast("Low")
                  } else if not (player.health > 2 or player.hunger > 2) {
                    toast("Very low")
                  }
                }
                """);
        assertTrue(check.ok(), check.problems().toString());
        List<ScriptModules.Block> rows = check.blocks();
        // "and" inside text is a value, not a join; "or" keeps one condition; not (a or b) is two.
        assertEquals(List.of("The message doesn't contain “rock and roll”", "no menu is open", "you're not sneaking"), conditionTexts(rows.get(1)));
        assertEquals(List.of("Health is below 5 and hunger is below 5 or armour is above 10"), conditionTexts(rows.get(2)));
        assertEquals(List.of("Otherwise, if health is 2 or less", "hunger is 2 or less"), conditionTexts(rows.get(4)));

        // The same in German: the join is German's "and", and the split is still where the script's conditions are.
        java.lang.reflect.Method language = com.mentalfrostbyte.jello.i18n.JelloText.class.getDeclaredMethod("reset", String.class);
        language.setAccessible(true);
        try {
            language.invoke(null, "de");
            ScriptModules.Block row = this.engine.check(AUTO_APPLE).blocks().get(2);
            assertEquals(2, row.conditions().size());
            assertEquals(com.mentalfrostbyte.jello.i18n.JelloText.t("script.words.and", " and "),
                    row.text().substring(row.conditions().get(0).end(), row.conditions().get(1).start()));
            assertFalse(row.text().contains(" and "), row.text());
        } finally {
            language.invoke(null, (Object) null);
        }
    }

    /** Words and numbers follow Jello's language: English picks a or an; others get the item alone, and their decimals. */
    @Test
    void wordsAndNumbersFollowTheLanguage() throws Exception {
        String source = """
                module "Pearls" in Item
                setting high = slider(0.5, 0, 2)
                on key.pressed("p") {
                  if player.y > high: stop
                  inventory.use("ender_pearl")
                }
                """;
        List<ScriptModules.Block> english = this.engine.check(source).blocks();
        assertEquals("Use an ender pearl from your hotbar or inventory", english.get(3).text());
        assertTrue(rows(english).contains("0.5"), rows(english));
        java.lang.reflect.Method language = com.mentalfrostbyte.jello.i18n.JelloText.class.getDeclaredMethod("reset", String.class);
        language.setAccessible(true);
        try {
            language.invoke(null, "de");
            List<ScriptModules.Block> german = this.engine.check(source).blocks();
            // The item as Minecraft names it (no German file in tests: the game's words), with no English article.
            String pearl = ScriptValues.itemName("ender_pearl");
            assertEquals(com.mentalfrostbyte.jello.i18n.JelloText.t("script.do.use", "Use a {0} from your hotbar or inventory", pearl),
                    german.get(3).text());
            assertFalse(rows(german).contains("0.5"), rows(german));
            assertTrue(rows(german).contains("0,5"), rows(german));
            assertEquals("""
                    SETTING 0,5 = high
                    WHEN P
                    IF 0,5 = high
                    DO %s
                    """.formatted(pearl), chips(german));
        } finally {
            language.invoke(null, (Object) null);
        }
    }

    /** Items read as Minecraft names them in Jello's language; the script keeps the id, and an item Minecraft doesn't name keeps its words. */
    @Test
    void itemsUseMinecraftsNameInJellosLanguage() throws Exception {
        com.mentalfrostbyte.jello.testutil.MinecraftBootstrap.init();
        String source = """
                module "Snacks" in Player
                on key.pressed("g") {
                  if player.held_item == "golden_apple": stop
                  inventory.eat("golden_apple")
                  inventory.use("modded_gem")
                }
                """;
        // English: Minecraft's English name, in the card's lower case, as before.
        List<ScriptModules.Block> english = this.engine.check(source).blocks();
        assertEquals("Eat a golden apple from your hotbar or inventory", english.get(2).text());
        assertEquals("Use a modded gem from your hotbar or inventory", english.get(3).text());

        net.minecraft.locale.Language before = net.minecraft.locale.Language.getInstance();
        Map<String, String> german = Map.of("item.minecraft.golden_apple", "Goldener Apfel");
        java.lang.reflect.Method language = com.mentalfrostbyte.jello.i18n.JelloText.class.getDeclaredMethod("reset", String.class);
        language.setAccessible(true);
        try {
            // Minecraft's words for German (in the game, its de_de file; here, a stand-in).
            net.minecraft.locale.Language.inject(new net.minecraft.locale.Language() {
                @Override
                public String getOrDefault(String key, String fallback) {
                    return german.getOrDefault(key, fallback);
                }

                @Override
                public boolean has(String key) {
                    return german.containsKey(key);
                }

                @Override
                public boolean isDefaultRightToLeft() {
                    return false;
                }

                @Override
                public net.minecraft.util.FormattedCharSequence getVisualOrder(net.minecraft.network.chat.FormattedText text) {
                    return before.getVisualOrder(text);
                }
            });
            language.invoke(null, "de");
            List<ScriptModules.Block> rows = this.engine.check(source).blocks();
            assertEquals(com.mentalfrostbyte.jello.i18n.JelloText.t("script.do.eat", "Eat a {0} from your hotbar or inventory", "Goldener Apfel"),
                    rows.get(2).text());
            assertEquals("Goldener Apfel", rows.get(2).values().get(0).text());
            assertEquals(com.mentalfrostbyte.jello.i18n.JelloText.t("script.do.use", "Use a {0} from your hotbar or inventory", "modded gem"),
                    rows.get(3).text());

            ScriptModules.TestRun run = this.engine.test(AUTO_APPLE, this.engine.defaultScenarios(AUTO_APPLE));
            assertEquals(com.mentalfrostbyte.jello.i18n.JelloText.t("script.test.ateHealth", "Ate a {0} · health {1} → {2}", "Goldener Apfel", "5", "9"),
                    run.results().get(0).outcome());
            List<String> scenarios = this.engine.defaultScenarios(source).stream().map(ScriptModules.Scenario::text).toList();
            String holding = com.mentalfrostbyte.jello.i18n.JelloText.t("script.scn.holding", "holding a {0}", "Goldener Apfel");
            assertTrue(scenarios.stream().anyMatch(t -> t.toLowerCase(java.util.Locale.ROOT).contains(holding.toLowerCase(java.util.Locale.ROOT))), scenarios.toString());

            // The script itself stays as written: the item is its id.
            assertTrue(this.engine.check(source).ok());
            assertEquals(List.of("inventory.eat", "inventory.use"), this.engine.check(source).actions());
        } finally {
            net.minecraft.locale.Language.inject(before);
            language.invoke(null, (Object) null);
        }
    }

    @Test
    void autoAppleTestsAsTheMockupShowsIt() {
        List<ScriptModules.Scenario> scenarios = this.engine.defaultScenarios(AUTO_APPLE);
        assertEquals(List.of("Health drops to 5, no menu open", "Health 5, inventory open", "Health 6"),
                scenarios.stream().map(ScriptModules.Scenario::text).toList());

        ScriptModules.TestRun run = this.engine.test(AUTO_APPLE, scenarios);
        assertEquals(List.of("Ate a golden apple · health 5 → 9", "Waited · a menu is open", "Did nothing · health is 6 or more"),
                run.results().stream().map(ScriptModules.Result::outcome).toList());
        assertEquals(3, run.passed());
        assertEquals(3, run.total());
    }

    @Test
    void theMockupsOwnScenarioWordsRunToo() {
        ScriptModules.TestRun run = this.engine.test(AUTO_APPLE, List.of(
                new ScriptModules.Scenario("Health 14", "health.changed", Map.of("player.health", 14.0), false),
                new ScriptModules.Scenario("No apples", "health.changed", Map.of("player.health", 4.0, "inventory.count(golden_apple)", 0.0), null)));
        assertEquals("Did nothing · health is 6 or more", run.results().get(0).outcome());
        assertTrue(run.results().get(0).passed());
        assertEquals("Had no golden apple to eat", run.results().get(1).outcome());
    }

    // ---- problems ----------------------------------------------------------------------------------------------------

    @Test
    void problemsSayWhereAndWhatInPlainWords() {
        ScriptModules.Problem p = this.onlyProblem("""
                module "X" in Player
                on health.changed {
                  if player.helth < 6: stop
                  toast("hi")
                }
                """);
        assertEquals(3, p.line());
        assertEquals(6, p.column());
        assertEquals("Nothing is called player.helth: did you mean player.health?", p.message());

        assertEquals("A condition must be true or false, like player.health < 6", this.onlyProblem("""
                module "X" in Player
                on tick {
                  if player.health: stop
                  toast("hi")
                }
                """).message());

        assertEquals("To compare, use == (= only gives a setting or let its value)", this.onlyProblem("""
                module "X" in Player
                on tick {
                  if player.health = 6: stop
                }
                """).message());

        assertEquals("inventory.eat is an action: use it as its own line, not as a value", this.onlyProblem("""
                module "X" in Player
                on tick {
                  let a = inventory.eat("apple")
                }
                """).message());

        assertTrue(this.onlyProblem("""
                module "X" in Weapons
                on tick {
                  toast("hi")
                }
                """).message().startsWith("Weapons isn't a category for script modules"));

        assertEquals("every takes a whole number of ticks from 1 to 1200", this.onlyProblem("""
                module "X" in Player
                every 0 ticks {
                  toast("hi")
                }
                """).message());

        assertEquals("chat.send sends chat, not commands: it can't start with /", this.onlyProblem("""
                module "X" in Misc
                on tick {
                  chat.send("/kill")
                }
                """).message());

        assertEquals("Start with the module line: module \"Name\" in Category", this.onlyProblem("""
                on tick {
                  toast("hi")
                }
                """).message());
    }

    @Test
    void theParserReportsSeveralProblemsAndKeepsGoing() {
        ScriptModules.Check check = this.engine.check("""
                module "X" in Player
                on tick {
                  toast("hi"
                  if : stop
                  toast(@)
                }
                """);
        assertTrue(check.problems().size() >= 3, check.problems().toString());
        assertEquals(3, check.problems().get(0).line());
        assertEquals(4, check.problems().get(1).line());
    }

    @Test
    void anExpressionTooLongToFollowIsAProblemNotACrash() {
        StringBuilder sum = new StringBuilder("0");
        for (int i = 0; i < 5000; i++) {
            sum.append(" + 1");
        }
        assertEquals("This is too long to follow in one go: split it up with let",
                this.onlyProblem("module \"X\" in Misc\non tick {\n  let x = " + sum + "\n}\n").message());
        StringBuilder deep = new StringBuilder();
        deep.append("(".repeat(5000)).append('1').append(")".repeat(5000));
        assertEquals("This is too long to follow in one go: split it up with let",
                this.onlyProblem("module \"X\" in Misc\non tick {\n  let x = " + deep + "\n}\n").message());
    }

    @Test
    void settingsCheckTheirValues() {
        assertEquals("The lowest must be below the highest, with the start value between them", this.onlyProblem("""
                module "X" in Player
                setting a = slider(30, 1, 19)
                on tick {
                  toast("hi")
                }
                """).message());
        assertEquals("There is already a setting called a", this.onlyProblem("""
                module "X" in Player
                setting a = toggle(true)
                setting a = toggle(false)
                on tick {
                  toast("hi")
                }
                """).message());
        ScriptModules.Check ok = this.engine.check("""
                module "X" in Render
                setting size = slider(1.5, 0.5, 3)
                setting mode = choice("Small", "Big")
                setting loud = toggle(false) as "Say it"
                on tick {
                  if loud and mode == "Big": toast("big " + size)
                }
                """);
        assertTrue(ok.ok(), ok.problems().toString());
        assertEquals(0.1, ok.settings().get(0).step());
        assertEquals(List.of("Small", "Big"), ok.settings().get(1).choices());
        assertEquals("Say it", ok.settings().get(2).label());
    }

    // ---- the card ----------------------------------------------------------------------------------------------------

    @Test
    void theCardSaysEveryBlockPlainly() {
        ScriptModules.Check check = this.engine.check("""
                module "Ping Corner" in Render
                every 20 ticks {
                  hud.text("Ping: " + server.ping)
                }
                on key.pressed("r") {
                  if player.hunger < 10 {
                    inventory.eat("bread")
                  } else if player.health <= 4 {
                    toast("Low!")
                  } else {
                    chat.local("Fine")
                  }
                }
                """);
        assertTrue(check.ok(), check.problems().toString());
        assertEquals("""
                WHEN Every second
                DO Show “Ping: [ping]” on your HUD
                WHEN You press R
                IF Hunger is below 10
                  DO Eat a bread from your hotbar or inventory
                IF Otherwise, if health is 4 or less
                  DO Show a notification: “Low!”
                ELSE Otherwise
                  DO Show “Fine” in your chat, just for you
                """, rows(check.blocks()));
    }

    // ---- running -----------------------------------------------------------------------------------------------------

    @Test
    void theInterpreterWorksOutValuesAndText() {
        String source = """
                module "Sums" in Misc
                every 5 ticks {
                  let half = round(server.ping / 2)
                  if contains("Hello There", "there") and max(3, half) % 2 == 0 {
                    hud.text("Half ping " + half)
                  }
                }
                """;
        ScriptModules.TestRun run = this.engine.test(source, List.of(
                new ScriptModules.Scenario("ping 84", "every", Map.of("server.ping", 84.0), true),
                new ScriptModules.Scenario("ping 10", "every", Map.of("server.ping", 10.0), false)));
        assertEquals("Showed “Half ping 42” on your HUD", run.results().get(0).outcome());
        assertTrue(run.results().get(0).passed());
        assertEquals("Did nothing", run.results().get(1).outcome());
    }

    @Test
    void dividingByZeroEndsTheRunWithAPlainProblem() {
        ScriptModules.TestRun run = this.engine.test("""
                module "Div" in Misc
                on tick {
                  let x = 1 / player.armor
                  toast("x")
                }
                """, List.of(new ScriptModules.Scenario("no armour", "tick", Map.of(), null)));
        assertEquals("It divided by zero", run.results().get(0).problem());
        assertFalse(run.results().get(0).passed());
    }

    @Test
    void aRunOverItsBudgetStopsAtOnce() {
        // No loops, but many long lines: 100 lets of 40 terms each is about 8000 steps.
        StringBuilder body = new StringBuilder();
        for (int line = 0; line < 100; line++) {
            body.append("  let x").append(line).append(" = 0");
            for (int i = 0; i < 40; i++) {
                body.append(" + 1");
            }
            body.append('\n');
        }
        String source = "module \"Busy\" in Misc\non tick {\n" + body + "  toast(\"done\")\n}\n";
        ScriptModules.TestRun run = this.engine.test(source, List.of(new ScriptModules.Scenario("tick", "tick", Map.of(), null)));
        assertTrue(run.problems().isEmpty(), run.problems().toString());
        assertEquals("It took over 5000 steps in one go", run.results().get(0).problem());
        assertTrue(run.results().get(0).actions().isEmpty());
    }

    @Test
    void scenariosOnlyRunTheBlocksTheirEventStarts() {
        ScriptModules.TestRun run = this.engine.test("""
                module "Near" in World
                on player.near(8) {
                  toast(event.player + " is " + event.distance + " away")
                }
                """, List.of(
                new ScriptModules.Scenario("close", "player.near", Map.of("event.player", "Alex", "event.distance", 5.0), true),
                new ScriptModules.Scenario("far", "player.near", Map.of("event.player", "Alex", "event.distance", 20.0), false),
                new ScriptModules.Scenario("ticks", "tick", Map.of(), false)));
        assertEquals("Showed a notification: “Alex is 5 away”", run.results().get(0).outcome());
        assertEquals(3, run.passed());
        assertEquals("Nothing in the script runs on this", run.results().get(2).outcome());
    }

    // ---- safety ------------------------------------------------------------------------------------------------------

    private record Server(boolean legit, ScriptSafety.Rule chat, ScriptSafety.Rule walk) implements ScriptSafety.Context {
        @Override
        public boolean onServer() {
            return true;
        }

        @Override
        public String server() {
            return "Example";
        }

        @Override
        public boolean rulesOnFile() {
            return true;
        }

        @Override
        public ScriptSafety.Rule rule(String group) {
            return group.equals(ScriptSafety.CHAT_GROUP) ? this.chat : group.equals(ScriptSafety.ACT_GROUP) ? this.walk : null;
        }
    }

    private static ScriptModules.Safety find(List<ScriptModules.Safety> checks, String id) {
        return checks.stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void safetyChecksTheLanguageTheServerAndJelloLegit() {
        List<ScriptModules.Safety> offline = this.engine.check(AUTO_APPLE).safety();
        assertEquals(ScriptModules.Safety.Status.PASS, find(offline, "sandbox").status());
        assertEquals("It can't touch your files, the network or other programs.", find(offline, "sandbox").reason());
        assertEquals(ScriptModules.Safety.Status.PASS, find(offline, "server").status());
        assertEquals(ScriptModules.Safety.Status.PASS, find(offline, "legit").status());
        assertNull(ScriptSafety.failing(offline));

        ScriptSafety.Rule banned = new ScriptSafety.Rule(true, false, "No automatic messages");
        ScriptSafety.Rule unclear = new ScriptSafety.Rule(false, true, "Its rules don't say");
        List<ScriptModules.Safety> chat = ScriptSafety.check(List.of("chat.send"), new Server(false, banned, null));
        assertEquals(ScriptModules.Safety.Status.FAIL, find(chat, "server").status());
        assertEquals(ScriptModules.Safety.Status.FLAG, find(chat, "chat").status());
        assertNotNull(ScriptSafety.failing(chat));

        List<ScriptModules.Safety> walk = ScriptSafety.check(List.of("ai.go_to"), new Server(false, null, unclear));
        assertEquals(ScriptModules.Safety.Status.FLAG, find(walk, "server").status());

        List<ScriptModules.Safety> allowed = ScriptSafety.check(List.of("inventory.eat"), new Server(true, banned, null));
        assertEquals("Allowed on Example.", find(allowed, "server").reason());
        assertTrue(find(allowed, "legit").reason().contains("hotbar"));
        assertFalse(allowed.stream().anyMatch(s -> s.id().equals("chat")));

        // As an action runs: a ban stops what acts, and the rules are only looked up for that.
        assertTrue(ScriptSafety.bannedHere("chat.send", () -> new Server(false, banned, null)));
        assertFalse(ScriptSafety.bannedHere("chat.send", () -> new Server(false, unclear, null)));
        assertTrue(ScriptSafety.bannedHere("chat.send", () -> new Server(false, unclear, banned)));
        assertTrue(ScriptSafety.bannedHere("inventory.eat", () -> new Server(false, null, banned)));
        assertFalse(ScriptSafety.bannedHere("toast", () -> {
            throw new AssertionError("no rules to look up for toast");
        }));
    }

    private static final String HEALTH_NOTE = """
            module "Health Note" in Player
            on health.changed {
              hud.text("Health " + player.health)
              toast("Ouch")
              chat.local("Ouch")
            }
            """;

    /** A check of {@code source} on {@code host}, by the rules Jello ships, the day they were checked. */
    private static ScriptModules.Check checkOn(String host, boolean legit, String source) {
        com.mentalfrostbyte.jello.network.ServerRules.Server rules = com.mentalfrostbyte.jello.network.ServerRules.book().server(host);
        ScriptSafety.Context here = ScriptSafety.on(rules == null ? host : rules.name(), rules, legit, java.time.LocalDate.of(2026, 12, 18));
        return new ScriptEngine(() -> here, null).check(source);
    }

    /** Every action either acts for the player or only shows something, so a new one can't slip past the server's rules. */
    @Test
    void everyActionActsOrOnlyShows() {
        java.util.Set<String> all = new java.util.TreeSet<>(ScriptSafety.ACTING);
        all.addAll(ScriptSafety.SHOWING);
        assertEquals(ScriptSafety.ACTING.size() + ScriptSafety.SHOWING.size(), all.size());
        assertEquals(new java.util.TreeSet<>(ScriptCatalogue.catalogue().hooks().stream()
                .filter(h -> h.kind() == ScriptModules.Hook.Kind.ACTION).map(ScriptModules.Hook::name).toList()), all);
    }

    /** "Yes on ban on servers": what acts stays off where the rules ban automation; what only shows runs everywhere. */
    @Test
    void actingModulesStayOffWhereAutomationIsBanned() {
        com.mentalfrostbyte.jello.testutil.MinecraftBootstrap.init();
        for (boolean legit : new boolean[]{false, true}) {
            for (String host : List.of("mc.hypixel.net", "play.mccisland.net", "mc-complex.com")) {
                ScriptModules.Check apple = checkOn(host, legit, AUTO_APPLE);
                assertTrue(apple.ok());
                assertEquals(ScriptModules.Safety.Status.FAIL, find(apple.safety(), "server").status(), host);
                assertEquals(List.of(3), apple.blocked().rows(), host);
                assertEquals(ScriptModules.Block.Kind.DO, apple.blocks().get(3).kind());

                ScriptModules.Check note = checkOn(host, legit, HEALTH_NOTE);
                assertNull(ScriptSafety.failing(note.safety()), host);
                assertEquals(ScriptModules.Safety.Status.PASS, find(note.safety(), "server").status(), host);
                assertNull(note.blocked(), host);
            }
            // No rules on file, or rules that don't say: both run, the second with a word of warning.
            for (String host : List.of("play.example.net", "wynncraft.com")) {
                for (String source : List.of(AUTO_APPLE, HEALTH_NOTE)) {
                    assertNull(ScriptSafety.failing(checkOn(host, legit, source).safety()), host);
                    assertNull(checkOn(host, legit, source).blocked(), host);
                }
            }
            assertEquals("Jello has no rules on file for play.example.net.", find(checkOn("play.example.net", legit, AUTO_APPLE).safety(), "server").reason());
            assertEquals(ScriptModules.Safety.Status.FLAG, find(checkOn("wynncraft.com", legit, AUTO_APPLE).safety(), "server").status());
            assertEquals("Allowed on Hypixel.", find(checkOn("hypixel.net", legit, HEALTH_NOTE).safety(), "server").reason());
        }
        for (String action : ScriptSafety.ACTING) {
            assertTrue(ScriptSafety.bannedHere(action, () -> ScriptSafety.on("Hypixel",
                    com.mentalfrostbyte.jello.network.ServerRules.book().server("hypixel.net"), false, java.time.LocalDate.of(2026, 12, 18))), action);
        }
    }

    /** What the blocked card says (board mb02, "Not allowed on MCC Island"), and which rows get the lock. */
    @Test
    void theBlockedCardSaysWhatIsBannedAndWhere() {
        com.mentalfrostbyte.jello.testutil.MinecraftBootstrap.init();
        String gg = """
                module "Say GG" in Misc
                on chat.received {
                  if contains(event.message, "you won") {
                    toast("Won")
                    chat.send("gg")
                  }
                }
                """;
        ScriptModules.Blocked chat = checkOn("mccisland.net", false, gg).blocked();
        assertEquals(new ScriptModules.Blocked("MCC Island", "MCC Island's rules ban automatic chat",
                "MCC Island's rules ban automatic chat. Modules you build can't send chat for you here.",
                "It can run where automatic chat is allowed.", List.of(3)), chat);

        // Hypixel's rules don't say about automatic chat, but ban automation: chat is off there too.
        ScriptModules.Blocked hypixel = checkOn("hypixel.net", false, gg).blocked();
        assertEquals("Hypixel's rules ban automation", hypixel.ban());
        assertEquals("It can run where automation is allowed.", hypixel.elsewhere());

        // PvP Legacy bans automatic chat only: a module that also eats is blocked for its chat.
        ScriptModules.Check both = checkOn("pvplegacy.net", false, """
                module "Both" in Misc
                on health.changed {
                  inventory.eat("golden_apple")
                  chat.send("ouch")
                }
                """);
        assertEquals("PvP Legacy's rules ban automatic chat", both.blocked().ban());
        assertEquals(List.of(2), both.blocked().rows());
        // MCC Island bans both: the words cover both.
        assertEquals("MCC Island's rules ban automation, so it stays off there.", find(checkOn("mccisland.net", false, """
                module "Both" in Misc
                on health.changed {
                  inventory.eat("golden_apple")
                  chat.send("ouch")
                }
                """).safety(), "server").reason());
    }

    @Test
    void theLexerSaysWhatItCantRead() {
        assertEquals("This text has no closing \" on its line", this.onlyProblem("""
                module "X in Player
                """).message());
        assertEquals("Jello script has no ; character", this.onlyProblem("""
                module "X" in Player
                on tick {
                  toast("a");
                }
                """).message());
    }

    private static ScriptChecker.Program program(String source) {
        List<ScriptModules.Problem> problems = new java.util.ArrayList<>();
        ScriptChecker.Program program = ScriptChecker.check(source, problems);
        assertNotNull(program, problems.toString());
        return program;
    }

    private static float value(ScriptModule module, String id) {
        return ((Number) module.settingsById.get(id).getCurrentValue()).floatValue();
    }

    /** Configs keep a script's settings by id: switching Jello's language renames them, and their values stay. */
    @Test
    void settingValuesSurviveALanguageChange() throws Exception {
        java.lang.reflect.Method language = com.mentalfrostbyte.jello.i18n.JelloText.class.getDeclaredMethod("reset", String.class);
        language.setAccessible(true);
        try {
            language.invoke(null, "en");
            ScriptModule english = ScriptSlots.create(0, program(AUTO_APPLE));
            assertEquals("Health below", english.settingsById.get("below").getName());
            @SuppressWarnings("unchecked")
            com.mentalfrostbyte.jello.module.settings.impl.NumberSetting<Float> below =
                    (com.mentalfrostbyte.jello.module.settings.impl.NumberSetting<Float>) english.settingsById.get("below");
            below.setCurrentValue(8f);
            com.google.gson.JsonObject saved = english.buildUpModuleData(new com.google.gson.JsonObject());
            assertEquals("below", saved.getAsJsonArray("options").get(0).getAsJsonObject().get("name").getAsString());

            language.invoke(null, "de");
            ScriptModule german = ScriptSlots.create(0, program(AUTO_APPLE));
            assertEquals("Gesundheit unter", german.settingsById.get("below").getName());
            german.initialize(saved);
            assertEquals(8f, value(german, "below"));

            // Saved before settings were kept by id: under the English label, read once.
            ScriptModule old = ScriptSlots.create(0, program(AUTO_APPLE));
            old.initialize(com.google.gson.JsonParser.parseString(
                    "{\"name\":\"Auto Apple\",\"options\":[{\"name\":\"Health below\",\"value\":9.0}]}").getAsJsonObject());
            assertEquals(9f, value(old, "below"));
            // ...unless the config has it by id as well: the id wins.
            ScriptModule both = ScriptSlots.create(0, program(AUTO_APPLE));
            both.initialize(com.google.gson.JsonParser.parseString(
                    "{\"name\":\"Auto Apple\",\"options\":[{\"name\":\"Health below\",\"value\":9.0},{\"name\":\"below\",\"value\":4.0}]}")
                    .getAsJsonObject());
            assertEquals(4f, value(both, "below"));
        } finally {
            language.invoke(null, (Object) null);
        }
    }

    /** "module" is a keyword, but module.on and module.off are actions: a statement may start with them. */
    @Test
    void moduleOnAndOffAreStatements() {
        ScriptModules.Check check = this.engine.check("""
                module "Sprint In Water" in Movement
                on tick {
                  if player.in_water {
                    module.off("Sprint")
                  } else {
                    module.on("Sprint")
                  }
                }
                """);
        assertTrue(check.ok(), check.problems().toString());
        assertEquals(List.of("module.off", "module.on"), check.actions());
    }

    /** The event bus reads only a class's own methods: every slot class must declare the module's three handlers. */
    @Test
    void everySlotClassDeclaresTheHandlersTheEventBusLooksFor() {
        int classes = 0;
        for (Class<?> c : ScriptSlots.class.getDeclaredClasses()) {
            if (!ScriptModule.class.isAssignableFrom(c)) {
                continue;
            }
            classes++;
            long handlers = java.util.Arrays.stream(c.getDeclaredMethods())
                    .filter(m -> m.isAnnotationPresent(team.sdhq.eventBus.annotations.EventTarget.class)).count();
            assertEquals(3, handlers, c.getSimpleName());
        }
        assertEquals(ScriptSlots.COUNT, classes);
    }

    @Test
    void namesBecomeIdsAndKeysAreChecked() {
        assertEquals("auto_apple", ScriptChecker.id("  Auto Apple "));
        assertEquals("ping_2", ScriptChecker.id("Ping #2"));
        assertTrue(ScriptChecker.validKey("r"));
        assertTrue(ScriptChecker.validKey("F6"));
        assertTrue(ScriptChecker.validKey("left_shift"));
        assertFalse(ScriptChecker.validKey("hyper"));
        assertEquals("key.keyboard.left.shift", ScriptModule.keyName("left_shift"));
    }
}
