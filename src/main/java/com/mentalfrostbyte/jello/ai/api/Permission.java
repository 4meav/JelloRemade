package com.mentalfrostbyte.jello.ai.api;

import org.jspecify.annotations.Nullable;

/**
 * What this server's rules let Jello AI do (plan 4.3, board 15). Groups in {@code server-rules.json}: G21 "Bots and
 * auto walking" (name {@code JelloAiWalk}), G22 "Auto mining" ({@code JelloAiMine}) and G25 "Auto farming" ({@code
 * JelloAiFarm}). Singleplayer and LAN allow everything in both modes.
 *
 * @param value  see {@link Value}
 * @param server the server's name from the rules file ("Hypixel"), or its host, or null in singleplayer
 * @param why    the rules file's reason, or null
 */
public record Permission(Value value, @Nullable String server, @Nullable String why) {

    public static final Permission ALLOWED = new Permission(Value.ALLOWED, null, null);

    public enum Activity {
        /** Go to, follow, explore (G21). */
        WALK,
        /** Mine and area (G22). */
        MINE,
        /** Farm (G25). */
        FARM
    }

    public enum Value {
        /** Go ahead. */
        ALLOWED,
        /** Jello Legit, rules unclear, not answered yet: ask once ({@link JelloAi#answerServer}). */
        ASK,
        /** Jello Legit, banned (or answered "Guide only"): walking jobs become a guide line, a farm marks what is ripe. */
        GUIDE_ONLY,
        /** Jello Legit, banned (or answered "Guide only"): mining and area are off here. */
        OFF,
        /** Jello mode, banned, not acknowledged yet: warn and confirm ({@link JelloAi#acknowledgeRules}). */
        WARN,
        /** Jello mode, banned, acknowledged: runs, and the HUD says "against this server's rules". */
        AGAINST_RULES
    }

    public boolean runs() {
        return this.value == Value.ALLOWED || this.value == Value.AGAINST_RULES;
    }
}
