package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.ai.api.Estimate;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.i18n.JelloText;

import java.util.ArrayList;
import java.util.List;

/**
 * Asks Jello AI about every draft (PLAN.md section 6): the server's rules ({@link JelloAi#permission}) and the quick
 * numbers ({@link JelloAi#estimate}). It never changes a Legit limit or a rule; it only says what they are. Client
 * thread only.
 */
public final class TellChecker {
    private TellChecker() {
    }

    public static List<TellCard> check(List<TellParser.Draft> drafts, JelloAi ai) {
        List<TellCard> cards = new ArrayList<>(drafts.size());
        Permission walk = null;
        Permission mine = null;
        for (TellParser.Draft draft : drafts) {
            JobSpec spec = draft.spec();
            if (spec == null) {
                cards.add(new TellCard(draft.tool(), draft.title(), null, draft.refusal(), draft.notes(), null, Estimate.UNKNOWN));
                continue;
            }
            if (spec instanceof JobSpec.Design design && design.action() != JobSpec.Design.Action.BUILD) { // only a preview
                cards.add(new TellCard(draft.tool(), draft.title(), spec, null, draft.notes(), null, Estimate.UNKNOWN));
                continue;
            }
            if (spec instanceof JobSpec.Build b && b.change() != null) { // only the preview changes, no server rule is about it
                cards.add(new TellCard(draft.tool(), draft.title(), spec, null, draft.notes(), Permission.Value.ALLOWED, Estimate.UNKNOWN));
                continue;
            }
            boolean mining = spec instanceof JobSpec.Build || spec instanceof JobSpec.Mine || spec instanceof JobSpec.Area
                    || spec instanceof JobSpec.Design;
            Permission permission;
            if (mining) {
                permission = mine != null ? mine : (mine = ai.permission(Permission.Activity.MINE));
            } else {
                permission = walk != null ? walk : (walk = ai.permission(Permission.Activity.WALK));
            }
            List<String> notes = new ArrayList<>(draft.notes());
            String refusal = null;
            switch (permission.value()) {
                case ALLOWED -> {
                }
                case AGAINST_RULES -> notes.add(JelloText.t("ai.tell.note.againstRules", "Against this server's rules"));
                case WARN -> notes.add(JelloText.t("ai.tell.note.warn", "This server bans bots: Jello asks before it starts"));
                case ASK -> notes.add(JelloText.t("ai.tell.note.ask", "Jello asks once whether it may run here"));
                case GUIDE_ONLY -> notes.add(JelloText.t("ai.tell.note.guideOnly", "Guide line only here"));
                case OFF -> refusal = off(permission, mining);
            }
            Estimate estimate = refusal == null ? ai.estimate(spec) : Estimate.UNKNOWN;
            cards.add(new TellCard(draft.tool(), draft.title(), spec, refusal, notes, permission.value(),
                    estimate == null ? Estimate.UNKNOWN : estimate));
        }
        return cards;
    }

    private static String off(Permission permission, boolean mining) {
        String server = permission.server() != null && !permission.server().isBlank()
                ? permission.server()
                : JelloText.t("ai.tell.thisServer", "this server");
        String line = mining
                ? JelloText.t("ai.tell.refuse.miningOff", "Mining is off on {0}", server)
                : JelloText.t("ai.tell.refuse.walkingOff", "Walking jobs are off on {0}", server);
        String why = permission.why();
        return why == null || why.isBlank() ? line : JelloText.t("ai.tell.refuse.offWhy", "{0}: {1}", line,
                TellText.oneLine(why, 120));
    }
}
