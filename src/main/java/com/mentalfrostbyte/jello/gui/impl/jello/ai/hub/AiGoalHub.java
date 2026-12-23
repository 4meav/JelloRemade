package com.mentalfrostbyte.jello.gui.impl.jello.ai.hub;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiGoalWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;

import java.util.List;

/** A goal on the Hub (board G2): its steps in the middle column, the night's log on the right. */
final class AiGoalHub {
    private static final float ROW_H = 43.0F;

    private AiGoalHub() {
    }

    /** The middle column: every step, done ones ticked, the one running marked Now. */
    static void steps(Ui6Context ui, AiStatus.GoalRun run, float x, float y, float w, float h) {
        AiKit.sect(ui, AiWords.t("ai.goal.steps", "Steps"), x + 34.0F, y + 34.0F);
        List<AiStatus.GoalStep> steps = run.steps();
        int fit = (int) ((h - 80.0F) / ROW_H);
        int from = 0;
        if (steps.size() > fit) {
            int current = run.current() >= 0 ? run.current() : steps.size() - 1;
            from = Math.max(0, Math.min(current - 2, steps.size() - fit));
        }
        Ui6Canvas c = ui.canvas();
        float ry = y + 62.0F;
        for (int k = from; k < steps.size() && k < from + fit; k++) {
            AiStatus.GoalStep step = steps.get(k);
            boolean now = step.state() == AiStatus.GoalStep.State.NOW;
            boolean done = step.state() == AiStatus.GoalStep.State.DONE;
            if (now) {
                c.roundRect(x + 20.0F, ry - 2.0F, w - 40.0F, ROW_H, AiLook.rRow(), AiLook.selected());
            }
            int ink = done ? AiLook.muted() : AiLook.ink();
            ui.textMiddle(AiLook.ui(), String.valueOf(k + 1), x + 48.0F, ry + ROW_H * 0.5F - 2.0F, 13.0F, AiLook.faint(), Ui6Canvas.Align.CENTER);
            AiKit.item(ui, step.icon(), x + 64.0F, ry + 5.0F, 28.0F);
            float tw = w - 104.0F - (now || done ? 70.0F : 20.0F);
            AiKit.textFit(ui, AiLook.ui(), step.label(), x + 104.0F, ry + 3.0F, 15.0F, ink, tw);
            if (step.detail() != null) {
                AiKit.textFit(ui, AiLook.ui(), step.detail(), x + 104.0F, ry + 22.0F, 12.0F, done ? AiLook.faint() : AiLook.muted(), tw);
            }
            if (now) {
                String label = AiWords.t("ai.goal.now", "Now");
                float cw = AiKit.chipWidth(ui, label, true, 12.0F);
                AiKit.chipSmall(ui, label, AiKit.Chip.NEU, true, x + w - 34.0F - cw, ry + 9.0F);
            } else if (done) {
                AiIcon.CHECK.draw(c, x + w - 54.0F, ry + 11.0F, 16.0F, AiLook.success());
            }
            ry += ROW_H;
        }
    }

    /** The right column: what happened while the player was away, newest at the bottom, cut from the top. */
    static void log(Ui6Context ui, AiStatus.GoalRun run, float x, float y, float w, float h) {
        AiKit.sect(ui, AiWords.t("ai.goal.night", "The night so far"), x + 34.0F, y + 34.0F);
        List<AiStatus.GoalLog> log = run.log();
        float textX = x + 92.0F;
        float textW = w - 92.0F - 34.0F;
        float top = y + 62.0F;
        float bottom = y + h - 30.0F;
        // Newest entries that fit, then drawn oldest first.
        int first = log.size();
        float used = 0.0F;
        while (first > 0) {
            AiStatus.GoalLog entry = log.get(first - 1);
            float rowH = AiKit.paraHeight(ui, entry.text(), textW, 14.0F, 20.0F, 3, AiLook.ui()) + 22.0F
                    + (entry.why() != null ? AiKit.paraHeight(ui, entry.why(), textW, 13.0F, 18.0F, 3, AiLook.ui()) + 2.0F : 0.0F);
            if (used + rowH > bottom - top) {
                break;
            }
            used += rowH;
            first--;
        }
        float ry = top;
        for (int k = first; k < log.size(); k++) {
            AiStatus.GoalLog entry = log.get(k);
            int ink = switch (entry.kind()) {
                case DEATH -> AiLook.danger();
                case PROBLEM -> Ui6Color.darken(AiLook.warning(), 0.25F);
                default -> AiLook.ink();
            };
            ui.text(AiLook.ui(), AiGoalWords.clock(entry.atMs()), x + 34.0F, ry + 1.0F, 14.0F, AiLook.muted());
            float rowH = AiKit.para(ui, entry.text(), textX, ry, textW, 14.0F, 20.0F, ink, Ui6Canvas.Align.LEFT, 3);
            if (entry.why() != null) {
                // Board G5: the model's reason, small and grey.
                rowH = Math.max(20.0F, rowH) + 2.0F;
                rowH += AiKit.para(ui, entry.why(), textX, ry + rowH, textW, 13.0F, 18.0F, AiLook.faint(), Ui6Canvas.Align.LEFT, 3);
            }
            ry += Math.max(20.0F, rowH) + 10.0F;
            AiKit.divH(ui, x + 34.0F, ry, w - 68.0F);
            ry += 12.0F;
        }
    }
}
