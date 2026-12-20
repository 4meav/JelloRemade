package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.ModelCall;
import com.mentalfrostbyte.jello.ai.tell.TellKey;
import com.mentalfrostbyte.jello.ai.tell.build.BuildRun;
import com.mentalfrostbyte.jello.ai.tell.build.BuildView;
import com.mentalfrostbyte.jello.ai.tell.build.StepPacer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "What was sent": the text keeps every character on the page and in Copy, and never holds a key. */
class BuildSentTest {
    /** Every character 10 px wide. */
    private static List<String> lines(String text, int characters) {
        return BuildSent.lines(text, characters * 10.0F, s -> s.codePointCount(0, s.length()) * 10.0);
    }

    @Test
    void aShortLineStaysAsItIsWithTheSpacesItStartsWith() {
        assertEquals(List.of("on tick {", "  if a  b: stop", "", "}"), lines("on tick {\n  if a  b: stop\n\n}", 20));
    }

    @Test
    void aLongLineBreaksAfterASpaceOrInsideAWordThatHasNone() {
        assertEquals(List.of("eat a ", "golden ", "apple"), lines("eat a golden apple", 8));
        assertEquals(List.of("aaaaa", "aaaaa", "aa"), lines("a".repeat(12), 5));
        assertEquals(List.of("  aaa", "aaaa"), lines("  aaaaaaa", 5));
        assertEquals(List.of("\uD83C\uDF4E\uD83C\uDF4E", "\uD83C\uDF4E"), lines("\uD83C\uDF4E".repeat(3), 2), "never half a character");
    }

    @Test
    void noCharacterIsLostAtAnyWidth() {
        String text = "Plan this module.\n<request>When  my health drops below 6,\teat a golden apple: \u5728\u83DC\u5355\u6253\u5F00\u65F6\u4E0D\u8981</request>"
                + "   \n  if player.health >= below: stop\n\n```";
        for (int width = 1; width < 90; width++) {
            StringBuilder joined = new StringBuilder();
            for (String line : text.split("\n", -1)) {
                joined.append(String.join("", lines(line, width))).append('\n');
            }
            assertEquals(text + "\n", joined.toString(), "at " + width);
        }
    }

    private static BuildView view(String request) {
        long[] now = {0};
        BuildRun run = new BuildRun(() -> now[0] += 10);
        run.start(BuildRun.Step.UNDERSTAND, "");
        run.sent(BuildRun.Ask.PLAN, List.of(ModelCall.Turn.user(request)), "Anthropic", "Opus 5.5");
        run.spent(0.002, true);
        run.sent(BuildRun.Ask.SCRIPT, List.of(ModelCall.Turn.user("Write it.")), "Anthropic", "Opus 5.5");
        run.sent(BuildRun.Ask.FIX, List.of(ModelCall.Turn.user("Write it."), ModelCall.Turn.model("  a\n}"), ModelCall.Turn.user("Fix it.")),
                "Anthropic", "Opus 5.5");
        return BuildView.at(run.events(), StepPacer.schedule(run.events()), Long.MAX_VALUE - 1);
    }

    @Test
    void theViewCountsWhatWentOutApartFromWhatWasAnswered() {
        BuildView v = view("Plan it.");
        assertEquals(3, v.sent.size());
        assertEquals(1, v.requests);
    }

    @Test
    void copyHasEachRequestsTextAndNothingElse() {
        assertEquals("""
                Request 1 · Plan
                Plan it.

                Request 2 · Script
                Write it.

                Request 3 · Fix
                Write it.

                  a
                }

                Fix it.""", new BuildSent(view("Plan it."), text -> text).copied());
    }

    @Test
    void aKeyThePlayerTypedThemselvesIsHidden() {
        String key = "sk-ant-api03-" + "k".repeat(60);
        String plain = "0123456789abcdef";
        String copied = new BuildSent(view("Use " + key + " and " + plain + "."), text -> TellKey.redact(text, plain)).copied();
        assertFalse(copied.contains("kkk") || copied.contains(plain), copied);
        assertTrue(copied.contains("Use sk-ant-… and …."), copied);
    }

    @Test
    void linksGoOnAfterTheWordsAndWrapWhenTheyRunOut() {
        assertPlaces(List.of(new float[]{100, 0}, new float[]{160, 0}), BuildKit.flow(100, new float[]{50, 60}, 10, 480));
        assertPlaces(List.of(new float[]{0, 1}, new float[]{60, 1}), BuildKit.flow(440, new float[]{50, 60}, 10, 480));
        assertPlaces(List.of(new float[]{300, 0}, new float[]{0, 1}), BuildKit.flow(300, new float[]{100, 80}, 10, 480));
        assertPlaces(List.of(), BuildKit.flow(300, new float[0], 10, 480));
    }

    private static void assertPlaces(List<float[]> expected, List<float[]> got) {
        assertEquals(expected.size(), got.size());
        for (int i = 0; i < expected.size(); i++) {
            assertArrayEquals(expected.get(i), got.get(i), 0.01F);
        }
    }
}
