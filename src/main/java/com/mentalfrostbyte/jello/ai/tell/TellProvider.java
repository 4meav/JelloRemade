package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

/** Where Tell Jello's requests go (PLAN.md section 15.1). */
public enum TellProvider {
    /** Anthropic's Messages API with the player's key. */
    ANTHROPIC("anthropic"),
    /** Any Chat Completions service: OpenAI, OpenRouter, Groq, LM Studio. Key optional, prices entered by the player. */
    OPENAI("openai"),
    /** A model on this computer through Ollama: no key, no cost. */
    OLLAMA("ollama");

    private final String id;

    TellProvider(String id) {
        this.id = id;
    }

    /** The id in {@code tell.json}. */
    public String id() {
        return this.id;
    }

    /** The name in Settings. */
    public String displayName() {
        return switch (this) {
            case ANTHROPIC -> "Anthropic";
            case OPENAI -> JelloText.t("ai.tell.provider.openai", "OpenAI-compatible");
            case OLLAMA -> JelloText.t("ai.tell.provider.ollama", "Ollama (on this computer)");
        };
    }

    /** True when requests cost money, so the spending cap applies. */
    public boolean paid() {
        return this != OLLAMA;
    }

    /** True when a key must be saved before anything is sent. */
    public boolean needsKey() {
        return this == ANTHROPIC;
    }

    public static TellProvider byId(@Nullable String id) {
        for (TellProvider provider : values()) {
            if (provider.id.equals(id)) {
                return provider;
            }
        }
        return ANTHROPIC;
    }
}
