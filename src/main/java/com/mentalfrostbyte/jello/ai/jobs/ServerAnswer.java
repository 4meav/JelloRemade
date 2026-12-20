package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.network.ServerRules;
import org.jspecify.annotations.Nullable;

/** What a server lets Jello AI do: its rules, then the player's answer (board 15, Server rules). Pure. */
final class ServerAnswer {
    private ServerAnswer() {
    }

    /**
     * On a server; singleplayer and LAN don't ask.
     *
     * @param verdict      what its rules say, or null when the server isn't on Jello's list: nobody knows, so Jello Legit
     *                     asks once, as where the rules don't say
     * @param answer       the player's answer there in Jello Legit: allowed, Guide only, or null when not asked yet
     * @param acknowledged Jello mode: the player started anyway on this server
     */
    static Permission of(Permission.Activity activity, boolean legit, ServerRules.@Nullable Verdict verdict, String server,
                         @Nullable Boolean answer, boolean acknowledged) {
        String why = verdict == null ? null : verdict.why();
        if (!legit) {
            return new Permission(verdict == null || verdict.kind() != ServerRules.Kind.BANNED ? Permission.Value.ALLOWED
                    : acknowledged ? Permission.Value.AGAINST_RULES : Permission.Value.WARN, server, why);
        }
        if (verdict != null && verdict.kind() == ServerRules.Kind.ALLOWED) {
            return new Permission(Permission.Value.ALLOWED, server, why);
        }
        if (answer == null && (verdict == null || !verdict.locks())) {
            return new Permission(Permission.Value.ASK, server, why);
        }
        if (Boolean.TRUE.equals(answer) && (verdict == null || !verdict.locks())) {
            return new Permission(Permission.Value.ALLOWED, server, why);
        }
        return new Permission(activity == Permission.Activity.MINE ? Permission.Value.OFF : Permission.Value.GUIDE_ONLY, server, why);
    }
}
