package com.mentalfrostbyte.jello.ai.design;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mentalfrostbyte.jello.ai.design.Design.Problem;
import com.mentalfrostbyte.jello.ai.tell.ModelCall;
import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellText;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Asks a model for a design and checks it. What doesn't check out goes back once with the problems; after that it ends
 * with a plain error. Blocks: worker thread only.
 */
public final class DesignWriter {
    /** Sends one call and counts its cost ({@link TellJello#call}). */
    @FunctionalInterface
    public interface Model {
        TellJello.Called call(ModelCall call) throws TellFailure, InterruptedException;
    }

    /**
     * @param design    the design, or null with {@code error}
     * @param built     it as blocks, or null with {@code error}
     * @param error     for the player
     * @param model     who answered, or ""
     * @param costKnown false when any answer's price isn't known
     */
    public record Result(@Nullable Design design, DesignExpander.@Nullable Result built, @Nullable String error, String model, int calls,
                         double dollars, boolean costKnown) {
    }

    private final Model model;
    private String answered = "";
    private int calls;
    private double dollars;
    private boolean costKnown = true;

    public DesignWriter(Model model) {
        this.model = model;
    }

    /**
     * @param before the design to change, or null for a new one
     * @param fixing runs before the second try
     */
    public Result write(String words, @Nullable Design before, Runnable fixing) throws InterruptedException {
        List<ModelCall.Turn> turns = new ArrayList<>(List.of(DesignPrompt.ask(words, before)));
        Design loose = null; // checks out but for a few torches or ladders with nothing to hold them
        for (int round = 0; ; round++) {
            boolean last = round == 1;
            String answer;
            try {
                answer = this.call(turns);
            } catch (TellFailure failure) {
                if (loose != null) {
                    return this.done(loose, DesignExpander.expand(loose, true));
                }
                if (failure.kind() != TellFailure.Kind.CUT_OFF || last) {
                    return this.failed(failure.getMessage());
                }
                fixing.run();
                turns.set(0, ModelCall.Turn.user(turns.getFirst().text() + "\n\n" + DesignPrompt.shorter().text()));
                continue;
            }
            String cannot = cannot(answer);
            if (cannot != null) {
                return loose != null ? this.done(loose, DesignExpander.expand(loose, true)) : this.failed(cannot);
            }
            DesignParser.Result read = DesignParser.parse(answer);
            List<Problem> problems = read.problems();
            if (read.design() != null) {
                DesignExpander.Result built = DesignExpander.expand(read.design(), last);
                if (built.schematic() != null) {
                    return this.done(read.design(), built);
                }
                problems = built.problems();
                if (problems.stream().allMatch(p -> p.kind() == Problem.Kind.LOOSE)) {
                    loose = read.design();
                }
            }
            if (last) {
                return loose != null ? this.done(loose, DesignExpander.expand(loose, true)) : this.failed(error(problems));
            }
            fixing.run();
            turns.add(ModelCall.Turn.model(answer.isBlank() ? "{}" : answer));
            turns.add(DesignPrompt.repair(problems));
        }
    }

    private String call(List<ModelCall.Turn> turns) throws TellFailure, InterruptedException {
        // Streamed, though nobody shows the words: a whole design takes longer than an answer in one piece may.
        TellJello.Called called = this.model.call(new ModelCall(DesignPrompt.SYSTEM, List.of(), turns, DesignPrompt.MAX_TOKENS, text -> {
        }));
        this.calls++;
        this.dollars += called.cost().dollars();
        this.costKnown &= called.cost().known();
        this.answered = called.model();
        return called.reply().text();
    }

    /** The model's own "I can't build that", or null when it answered with a design. */
    private static @Nullable String cannot(String answer) {
        int start = answer.indexOf('{');
        int end = answer.lastIndexOf('}');
        try {
            if (start >= 0 && end > start && JsonParser.parseString(answer.substring(start, end + 1)) instanceof JsonObject json
                    && json.get("cannot") instanceof JsonPrimitive why && why.isString()) {
                return TellText.oneLine(why.getAsString(), 200);
            }
        } catch (JsonParseException e) {
            // Not JSON: the parser says what is wrong.
        }
        return null;
    }

    static String error(List<Problem> problems) {
        return JelloText.t("ai.design.error.badAnswer", "The model's design doesn't work. {0} Try again, or say it more simply.",
                problems.isEmpty() ? "" : problems.getFirst().shown());
    }

    private Result done(Design design, DesignExpander.Result built) {
        return new Result(design, built, null, this.answered, this.calls, this.dollars, this.costKnown);
    }

    private Result failed(String error) {
        return new Result(null, null, error, this.answered, this.calls, this.dollars, this.costKnown);
    }
}
