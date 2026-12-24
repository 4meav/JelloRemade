package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.ai.tell.ModelCall;
import com.mentalfrostbyte.jello.ai.tell.ModelReply;
import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellModels;
import com.mentalfrostbyte.jello.ai.tell.TellProvider;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Asking a (fake) model: one repair, then a plain error; changes start from the design before. */
class DesignWriterTest {
    private static final String GOOD = "```json\n{\"name\":\"Stone hut\",\"ops\":[{\"op\":\"hollow\",\"from\":[0,0,0],\"to\":[4,4,4],\"block\":\"stone\"}]}\n```";
    private static final String BAD = GOOD.replace("\"stone\"", "\"stoone\"");
    private static final String LOOSE = GOOD.replace("]}\n", ",{\"op\":\"block\",\"at\":[9,5,9],\"block\":\"torch\"}]}\n");

    private final Deque<Object> answers = new ArrayDeque<>();
    private final List<ModelCall> calls = new ArrayList<>();
    private int fixes;

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    private DesignWriter.Result write(String words, Design before, Object... answers) throws InterruptedException {
        this.answers.addAll(List.of(answers));
        return new DesignWriter(call -> {
            this.calls.add(call);
            Object answer = this.answers.pop();
            if (answer instanceof TellFailure failure) {
                throw failure;
            }
            return new TellJello.Called(new ModelReply("end_turn", List.of(), (String) answer, ModelReply.Usage.NONE, "fake"),
                    new TellModels.Cost(0.01, true), TellProvider.OLLAMA, "fake");
        }).write(words, before, () -> this.fixes++);
    }

    @Test
    void aGoodAnswerTakesOneCall() throws Exception {
        DesignWriter.Result r = this.write("a stone hut", null, GOOD);
        assertEquals("Stone hut", r.design().name());
        assertEquals(98, r.built().schematic().blockCount());
        assertEquals(1, r.calls());
        assertEquals(0.01, r.dollars(), 1e-9);
        assertEquals(0, this.fixes);
        assertTrue(this.calls.getFirst().tools().isEmpty());
        assertNotNull(this.calls.getFirst().onText(), "streamed: a design takes longer than one piece may");
    }

    @Test
    void oneRepairNamesTheProblem() throws Exception {
        DesignWriter.Result r = this.write("a stone hut", null, BAD, GOOD);
        assertNotNull(r.design());
        assertEquals(2, r.calls());
        assertEquals(0.02, r.dollars(), 1e-9);
        assertEquals(1, this.fixes);
        assertEquals(3, this.calls.get(1).turns().size());
        assertTrue(this.calls.get(1).turns().getLast().text().contains("ops[0]: there is no block called \"stoone\""));
    }

    @Test
    void twoBadAnswersAreAPlainError() throws Exception {
        DesignWriter.Result r = this.write("a stone hut", null, BAD, BAD);
        assertNull(r.design());
        assertEquals(2, r.calls());
        assertTrue(r.error().contains("stoone"), r.error());
    }

    @Test
    void theModelMaySayNo() throws Exception {
        DesignWriter.Result r = this.write("tell me a joke", null, "{\"cannot\":\"That is not something to build.\"}");
        assertEquals("That is not something to build.", r.error());
        assertEquals(1, r.calls());
    }

    @Test
    void aFailedRequestIsTheError() throws Exception {
        assertEquals(TellFailure.unreadable().getMessage(), this.write("a hut", null, TellFailure.unreadable()).error());
    }

    @Test
    void aCutOffAnswerIsAskedForShorter() throws Exception {
        DesignWriter.Result r = this.write("a hut", null, new TellFailure(TellFailure.Kind.CUT_OFF, "Cut off", ""), GOOD);
        assertNotNull(r.design());
        assertEquals(1, this.calls.get(1).turns().size());
        assertTrue(this.calls.get(1).turns().getFirst().text().contains("cut off"));
    }

    @Test
    void aFloatingTorchIsLeftOutInTheEnd() throws Exception {
        DesignWriter.Result r = this.write("a hut", null, LOOSE, LOOSE);
        assertNotNull(r.design());
        assertEquals(1, r.built().leftOut().size());
        // Also when the repair makes it worse.
        DesignWriter.Result worse = this.write("a hut", null, LOOSE, BAD);
        assertNotNull(worse.design());
        assertEquals(1, worse.built().leftOut().size());
    }

    @Test
    void aChangeSendsTheDesignBefore() throws Exception {
        Design before = DesignParser.parse(GOOD).design();
        this.write("make it taller", before, GOOD);
        String sent = this.calls.getFirst().turns().getFirst().text();
        assertTrue(sent.contains("\"name\":\"Stone hut\"") && sent.contains("Change it: make it taller"), sent);
    }

    @Test
    void thePromptsExampleBlocksAreReal() {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"(?:block|under|top|gable)\": \"([a-z_]+)\"").matcher(DesignPrompt.SYSTEM);
        while (m.find()) {
            assertNotNull(DesignBlocks.read(m.group(1)).state(), m.group(1));
        }
    }
}
