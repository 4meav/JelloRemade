package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The models Tell Jello offers, with their prices. Prices are Anthropic's list prices per million tokens as of
 * {@link #PRICES_DATE}; they may change, so every cost on screen says "about".
 */
public final class TellModels {
    public static final String PRICES_DATE = "2026-11-03";

    /**
     * One model.
     *
     * @param id              the API model id
     * @param name            the name shown in Settings and under the cards
     * @param inPerM          input, dollars per million tokens
     * @param outPerM         output
     * @param cacheReadPerM   cached input read
     * @param cacheWritePerM  cached input written (5-minute cache, 1.25 × input)
     * @param refusalFallback true when the request may ask for Anthropic's server-side refusal fallback
     */
    public record Model(String id, String name, double inPerM, double outPerM, double cacheReadPerM,
                        double cacheWritePerM, boolean refusalFallback) {
    }

    public static final Model OPUS = new Model("claude-opus-5-5", "Opus 5.5", 4.00, 20.00, 0.20, 5.00, true);
    public static final Model SONNET = new Model("claude-sonnet-5-5", "Sonnet 5.5", 2.00, 10.00, 0.10, 2.50, true);
    /** Haiku 5.5's cache-read price is not in the cached table; 0.1 × input is used, which errs high. */
    public static final Model HAIKU = new Model("claude-haiku-5-5", "Haiku 5.5", 0.10, 0.50, 0.01, 0.125, false);

    public static final List<Model> ALL = List.of(OPUS, SONNET, HAIKU);

    /** The user's choice (PLAN.md section 15.2). */
    public static final Model DEFAULT = HAIKU;

    private TellModels() {
    }

    /** The model with {@code id}, or null. A served id that carries a suffix still matches its model. */
    public static @Nullable Model byId(@Nullable String id) {
        if (id == null) {
            return null;
        }
        for (Model model : ALL) {
            if (id.equals(model.id()) || id.startsWith(model.id() + "-")) {
                return model;
            }
        }
        return null;
    }

    /** {@link #byId}, or {@link #DEFAULT}. */
    public static Model orDefault(@Nullable String id) {
        Model model = byId(id);
        return model != null ? model : DEFAULT;
    }

    /**
     * What one answer cost.
     *
     * @param dollars at list prices (Anthropic) or the player's prices (OpenAI-compatible); 0 when unknown
     * @param known   false for an OpenAI-compatible service without prices: shown as unknown, counted as $0
     */
    public record Cost(double dollars, boolean known) {
        public static final Cost FREE = new Cost(0, true);
        public static final Cost UNKNOWN = new Cost(0, false);
    }

    /** The cost of one answer from {@code provider} (PLAN.md section 15.4). */
    public static Cost cost(TellProvider provider, String servedModel, String askedModel, ModelReply.Usage usage,
                            TellSettings settings) {
        return switch (provider) {
            case ANTHROPIC -> {
                Model served = byId(servedModel);
                yield new Cost(cost(served != null ? served : orDefault(askedModel), usage), true);
            }
            case OPENAI -> {
                Double in = settings.openaiPriceIn();
                Double out = settings.openaiPriceOut();
                if (in == null || out == null) {
                    yield Cost.UNKNOWN;
                }
                yield new Cost((usage.allInput() * in + usage.outputTokens() * out) / 1_000_000.0, true);
            }
            case OLLAMA, BUILT_IN -> Cost.FREE;
        };
    }

    /** "Haiku 5.5", or the id as typed for other providers. */
    public static String displayName(TellProvider provider, String modelId) {
        if (provider == TellProvider.ANTHROPIC) {
            return orDefault(modelId).name();
        }
        if (provider == TellProvider.BUILT_IN) {
            return JelloText.t("ai.tell.model.builtIn", "Built-in reader");
        }
        return TellText.oneLine(modelId, 40);
    }

    /** Dollars for one answer's usage at {@code model}'s prices. */
    public static double cost(Model model, ModelReply.Usage usage) {
        return (usage.inputTokens() * model.inPerM()
                + usage.outputTokens() * model.outPerM()
                + usage.cacheReadTokens() * model.cacheReadPerM()
                + usage.cacheWriteTokens() * model.cacheWritePerM()) / 1_000_000.0;
    }
}
