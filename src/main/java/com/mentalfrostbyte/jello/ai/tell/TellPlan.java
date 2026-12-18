package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.ai.api.StartResult;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What one request came to: the cards, when they start, the model's reason when it made no job, and what it cost.
 * The cards don't change; what became of each click is kept in {@link #result}. Client thread only.
 */
public final class TellPlan {
    private final String text;
    private final List<TellCard> cards;
    private final TellParser.StartMode mode;
    private final @Nullable String notUnderstood;
    private final int leftOut;
    private final TellModels.Model model;
    private final ModelReply.Usage usage;
    private final double cost;
    private final StartResult[] results;

    TellPlan(String text, List<TellCard> cards, TellParser.StartMode mode, @Nullable String notUnderstood, int leftOut,
             TellModels.Model model, ModelReply.Usage usage, double cost) {
        this.text = text;
        this.cards = List.copyOf(cards);
        this.mode = mode;
        this.notUnderstood = notUnderstood;
        this.leftOut = leftOut;
        this.model = model;
        this.usage = usage;
        this.cost = cost;
        this.results = new StartResult[this.cards.size()];
    }

    /** What was sent, as sent (one line, cut to 200). */
    public String text() {
        return this.text;
    }

    public List<TellCard> cards() {
        return this.cards;
    }

    public TellParser.StartMode mode() {
        return this.mode;
    }

    /** True when the model made at least one job (refused ones count). */
    public boolean understood() {
        return !this.cards.isEmpty();
    }

    /** The model's one-line reason when it made no job ("" when it gave none); null when it made jobs. */
    public @Nullable String notUnderstood() {
        return this.notUnderstood;
    }

    /** Jobs past the first 8 that were left out. */
    public int leftOut() {
        return this.leftOut;
    }

    public boolean anyReady() {
        return this.cards.stream().anyMatch(TellCard::ready);
    }

    /** The model that answered (prices come from it). */
    public TellModels.Model model() {
        return this.model;
    }

    public ModelReply.Usage usage() {
        return this.usage;
    }

    /** Dollars, from the answer's usage at {@link TellModels}' list prices; "about" on screen. */
    public double cost() {
        return this.cost;
    }

    /** What the last Run or Add to queue on card {@code index} answered, or null before a click. */
    public @Nullable StartResult result(int index) {
        return this.results[index];
    }

    /** True once card {@code index} was started or queued. */
    public boolean done(int index) {
        StartResult result = this.results[index];
        return result != null && result.accepted();
    }

    void setResult(int index, StartResult result) {
        this.results[index] = result;
    }
}
