package com.mentalfrostbyte.jello.ai.api;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Who asked for a job, for the queue and history ("by Tell Jello", "by &lt;agent&gt;").
 *
 * @param kind see {@link Kind}
 * @param name the agent's own name for {@link Kind#AGENT}, else null
 */
public record Origin(Kind kind, @Nullable String name) {

    public enum Kind {
        /** The player: screens, keys, the Atlas, {@code .ai} commands. */
        PLAYER,
        /** Tell Jello, from what the player typed. */
        TELL_JELLO,
        /** An outside agent the player approved (agent control server). */
        AGENT
    }

    public static final Origin PLAYER = new Origin(Kind.PLAYER, null);
    public static final Origin TELL_JELLO = new Origin(Kind.TELL_JELLO, null);

    public Origin {
        Objects.requireNonNull(kind);
        if (kind == Kind.AGENT && (name == null || name.isBlank())) {
            throw new IllegalArgumentException("An agent origin needs the agent's name");
        }
        if (kind != Kind.AGENT) {
            name = null;
        }
    }

    public static Origin agent(String name) {
        return new Origin(Kind.AGENT, name);
    }

    /** Who, for "by …": "You", "Tell Jello" or the agent's name. */
    public String displayName() {
        return switch (this.kind) {
            case PLAYER -> JelloText.t("ai.origin.player", "You");
            case TELL_JELLO -> JelloText.t("ai.origin.tellJello", "Tell Jello");
            case AGENT -> Objects.requireNonNull(this.name);
        };
    }
}
