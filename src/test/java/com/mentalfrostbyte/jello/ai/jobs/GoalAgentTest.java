package com.mentalfrostbyte.jello.ai.jobs;

import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.ai.tell.ModelReply;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The agent's answer: an optional plan plus one action (CR-B5-AI-AGENT). */
class GoalAgentTest {
    private static ModelReply.ToolCall call(String name, String json) {
        return new ModelReply.ToolCall("id-" + name, name, JsonParser.parseString(json).getAsJsonObject());
    }

    private static ModelReply reply(ModelReply.ToolCall... calls) {
        return new ModelReply("tool_use", List.of(calls), "", null, "claude-haiku-5-5");
    }

    @Test
    void planAndAction() {
        GoalAgent.Decision d = GoalAgent.parse(reply(
                call("plan", "{\"steps\":[{\"label\":\"Go to the Nether\",\"detail\":\"portal at 10 64 20\",\"icon\":\"minecraft:obsidian\"},"
                        + "{\"label\":\"Mine 8 ancient debris\",\"detail\":null,\"icon\":null}],\"current\":0}"),
                call("use_portal", "{\"why\":\"Ancient debris is only in the Nether\"}")));
        assertNull(d.error());
        assertEquals("use_portal", d.action());
        assertEquals(2, d.plan().size());
        assertEquals("Go to the Nether", d.plan().get(0).label());
        assertEquals(0, d.current());
        assertEquals("Ancient debris is only in the Nether", d.why());
    }

    @Test
    void theStepThatBuildsSaysWhichSchematicAndWhere() {
        GoalAgent.PlanStep wood = new GoalAgent.PlanStep("Get wood", null, "minecraft:oak_log");
        GoalAgent.PlanStep build = new GoalAgent.PlanStep("Build “Starter house”", "The loaded schematic at 15 140 14 · 121 blocks",
                "minecraft:writable_book");
        GoalSight.Loaded loaded = new GoalSight.Loaded("Starter house", build);
        List<GoalAgent.PlanStep> steps = List.of(wood, new GoalAgent.PlanStep("Build it", null, "minecraft:writable_book"));
        assertEquals(List.of(wood, build), GoalAgent.named(steps, loaded));
        assertEquals(List.of(build), GoalAgent.named(List.of(new GoalAgent.PlanStep("Build the Starter house", "x", "minecraft:chest")), loaded));
        GoalAgent.PlanStep table = new GoalAgent.PlanStep("Build a portal", null, "minecraft:obsidian");
        assertEquals(List.of(table), GoalAgent.named(List.of(table), loaded));
        assertEquals(steps, GoalAgent.named(steps, null));
    }

    @Test
    void planOnlyIsAnError() {
        GoalAgent.Decision d = GoalAgent.parse(reply(call("plan", "{\"steps\":[],\"current\":0}")));
        assertNotNull(d.error());
        assertNull(d.action());
    }

    @Test
    void firstActionWins() {
        GoalAgent.Decision d = GoalAgent.parse(reply(call("look_around", "{\"radius\":16,\"why\":\"a\"}"),
                call("mine", "{\"blocks\":[\"minecraft:ancient_debris\"],\"count\":8,\"why\":\"b\"}")));
        assertEquals("look_around", d.action());
    }

    @Test
    void historyArgsLeaveOutWhy() {
        assertEquals(" x=1 place=home", GoalActs.args(JsonParser.parseString("{\"x\":1,\"why\":\"w\",\"place\":\"home\"}").getAsJsonObject()));
    }
}
