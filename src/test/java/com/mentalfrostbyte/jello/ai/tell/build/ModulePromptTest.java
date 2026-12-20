package com.mentalfrostbyte.jello.ai.tell.build;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.ai.tell.ModelCall;
import com.mentalfrostbyte.jello.ai.tell.TellModels;
import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What Build a module sends: the prompt from the catalogue, the plan tool, the write and fix turns, and both bodies. */
class ModulePromptTest {
    private final String catalogue = new StubModuleEngine().catalogue();

    @Test
    void theSystemPromptEndsWithTheEnginesCatalogue() {
        String system = ModulePrompt.system(this.catalogue);
        assertTrue(system.contains("<catalogue>\n" + this.catalogue.strip() + "\n</catalogue>"));
        assertTrue(system.endsWith("</catalogue>"), "the catalogue last, so the whole prompt caches");
        assertTrue(system.contains("put only that part in \"missing\""));
        assertTrue(this.catalogue.contains("health.changed"));
        assertTrue(this.catalogue.contains("inventory.eat"));
    }

    @Test
    void planSendsOnlyTheRequestWithThePlanTool() {
        ModelCall call = ModulePrompt.plan("sys", "eat a golden apple\nwhen low", null, null, JelloLanguage.ENGLISH);
        assertEquals(1, call.turns().size());
        assertEquals("Plan this module.\n<request>eat a golden apple when low</request>", call.turns().get(0).text());
        assertEquals(List.of(ModulePrompt.PLAN_TOOL), call.tools().stream().map(ModelCall.Tool::name).toList());
        JsonObject schema = call.tools().get(0).schema();
        JsonArray required = schema.getAsJsonArray("required");
        for (String field : List.of("name", "category", "words", "hooks", "when", "if", "do")) {
            assertTrue(required.contains(new com.google.gson.JsonPrimitive(field)), field);
        }
        assertFalse(required.contains(new com.google.gson.JsonPrimitive("missing")));
        JsonObject missing = schema.getAsJsonObject("properties").getAsJsonObject("missing");
        for (String field : List.of("part", "kind", "reason", "gap", "rest", "answer")) {
            assertTrue(missing.getAsJsonArray("required").contains(new com.google.gson.JsonPrimitive(field)), field);
        }
        assertTrue(missing.toString().contains("Jello can't aim yet"));
        assertEquals(ModulePlan.CATEGORIES.size(), schema.getAsJsonObject("properties").getAsJsonObject("category").getAsJsonArray("enum").size());
    }

    @Test
    void outsideEnglishThePlanAsksForThePlayersLanguageButAnEnglishName() {
        ModelCall call = ModulePrompt.plan("sys", "iss einen goldenen Apfel", null, null, JelloLanguage.GERMAN);
        assertEquals("Plan this module.\n<request>iss einen goldenen Apfel</request>\n"
                + "Answer in German, except the name (English) and words (as typed).", call.turns().get(0).text());
    }

    @Test
    void aLongRequestIsCut() {
        String request = ModulePrompt.clean("a".repeat(1000));
        assertTrue(request.length() <= ModulePrompt.MAX_REQUEST);
    }

    @Test
    void theWriteTurnCarriesTheRequestAndThePlansBlocks() {
        ModulePlan plan = ModuleWriter.plan(ModuleWriterTest.autoApplePlan());
        String turn = ModulePrompt.writeTurn(ModuleWriterTest.REQUEST, plan, null);
        assertTrue(turn.startsWith("Write the script.\n<request>When my health drops below 6"));
        assertTrue(turn.contains("Name: Auto Apple\nCategory: Player\nWHEN Health changes\nIF Health below 6\nIF No menu open\nDO Eat a golden apple"));
        assertFalse(turn.contains("Change this script"));
    }

    @Test
    void aFixTurnListsProblemsByLineAndFailedTests() {
        ModuleEngine.Scenario s = new ModuleEngine.Scenario("x", "Health 5, inventory open", "Waits");
        String turn = ModulePrompt.fixTurn(List.of(new ModuleEngine.Problem(8, "eat needs an item in quotes"), new ModuleEngine.Problem(0, "a module needs an on block")),
                List.of(new ModuleEngine.Outcome(s, false, "Ate a golden apple")));
        assertEquals("""
                The check found these problems:
                Line 8: eat needs an item in quotes
                a module needs an on block
                These tests failed:
                - Health 5, inventory open: expected Waits, got Ate a golden apple
                Fix them and send the whole script again.""", turn);
    }

    @Test
    void theScriptIsTheFencedBlockEvenWhileItStreams() {
        assertEquals("module \"A\" in Player\non tick {\n}", ModulePrompt.script("Here:\n```jello\nmodule \"A\" in Player\non tick {\n}\n```\nDone."));
        assertEquals("module \"A\" in Player\non ti", ModulePrompt.script("```jello\nmodule \"A\" in Player\non ti"));
        assertEquals("", ModulePrompt.script("```jel"));
        assertEquals("module \"A\" in Player", ModulePrompt.script("\n\nmodule \"A\" in Player\r\n\n"));
        assertEquals(ModulePrompt.MAX_LINES, ModulePrompt.script("x\n".repeat(500)).lines().count());
    }

    @Test
    void aCallStartsAndEndsWithThePlayersTurn() {
        assertThrows(IllegalArgumentException.class, () -> new ModelCall("s", List.of(), List.of(), 10, null));
        assertThrows(IllegalArgumentException.class, () -> new ModelCall("s", List.of(),
                List.of(ModelCall.Turn.user("a"), ModelCall.Turn.model("b")), 10, null));
    }

    @Test
    void theAnthropicBodyCachesTheInstructionsAndKeepsTheTurns() {
        ModelCall call = new ModelCall("sys", List.of(ModulePrompt.planTool()),
                List.of(ModelCall.Turn.user("a"), ModelCall.Turn.model("b"), ModelCall.Turn.user("c")), 4096, null);
        JsonObject body = call.anthropicBody(TellModels.OPUS, true);
        assertEquals("claude-opus-5-5", body.get("model").getAsString());
        assertEquals(4096, body.get("max_tokens").getAsInt());
        JsonObject system = body.getAsJsonArray("system").get(0).getAsJsonObject();
        assertEquals("sys", system.get("text").getAsString());
        assertEquals("ephemeral", system.getAsJsonObject("cache_control").get("type").getAsString());
        assertEquals("auto", body.getAsJsonObject("tool_choice").get("type").getAsString(), "never forced");
        assertEquals("plan_module", body.getAsJsonArray("tools").get(0).getAsJsonObject().get("name").getAsString());
        JsonArray messages = body.getAsJsonArray("messages");
        assertEquals(List.of("user", "assistant", "user"), messages.asList().stream().map(m -> m.getAsJsonObject().get("role").getAsString()).toList());
        assertEquals("default", body.get("fallbacks").getAsString());
        assertNull(call.anthropicBody(TellModels.HAIKU, true).get("fallbacks"), "Haiku has no server-side fallback");
        assertNull(new ModelCall("s", List.of(), List.of(ModelCall.Turn.user("a")), 10, null).anthropicBody(TellModels.OPUS, false).get("tools"));
    }

    @Test
    void theChatBodyPutsTheInstructionsFirstAndWrapsTools() {
        ModelCall call = new ModelCall("sys", List.of(ModulePrompt.planTool()), List.of(ModelCall.Turn.user("a")), 1024, null);
        JsonObject body = call.chatBody("llama3.1:8b");
        JsonArray messages = body.getAsJsonArray("messages");
        assertEquals("system", messages.get(0).getAsJsonObject().get("role").getAsString());
        assertEquals("sys", messages.get(0).getAsJsonObject().get("content").getAsString());
        JsonObject tool = body.getAsJsonArray("tools").get(0).getAsJsonObject();
        assertEquals("function", tool.get("type").getAsString());
        assertEquals("plan_module", tool.getAsJsonObject("function").get("name").getAsString());
        assertFalse(body.get("stream").getAsBoolean());
    }

    @Test
    void onlyTheFirstLinesCategoryIsRewritten() {
        assertEquals("module \"Put in Player\" in World\n\non tick {\n  toast(\"module in Player\")\n}",
                ModulePrompt.inCategory("module \"Put in Player\" in Player\n\non tick {\n  toast(\"module in Player\")\n}", "World"));
        assertEquals("module \"Auto App", ModulePrompt.inCategory("module \"Auto App", "World"), "still streaming");
    }

    @Test
    void aPlanWithoutANameIsNoPlanAndAnUnknownCategoryIsMisc() {
        JsonObject input = new JsonObject();
        input.addProperty("category", "Player");
        assertNull(ModulePlan.read(input));
        input.addProperty("name", "Auto Apple");
        input.addProperty("category", "Hacks");
        ModulePlan plan = ModulePlan.read(input);
        assertEquals("Misc", plan.category());
        assertTrue(plan.when().isEmpty());
        assertNull(plan.missing());
    }
}
