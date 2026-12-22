package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.ai.jobs.GoalPlan;
import com.mentalfrostbyte.jello.ai.tell.TellCard;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.ai.tell.TellParser;
import com.mentalfrostbyte.jello.ai.tell.TellPlan;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiGoalWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Menu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

import java.time.LocalTime;
import java.util.List;

/**
 * A goal on the Tell Jello sheet (board G1): the steps Jello worked out from the bag on the left, what happens while the
 * player is away on the right, and Run overnight / Add to queue. The choices change the card's goal before it runs.
 */
final class TellGoalCard {
    private static final float PAD = 34.0F;
    private static final float ROW_H = 44.0F;
    private static final LocalTime[] STOP_TIMES = {null, LocalTime.of(5, 0), LocalTime.of(6, 0), LocalTime.of(7, 0),
            LocalTime.of(8, 0), LocalTime.of(9, 0), LocalTime.of(10, 0)};

    private TellGoalCard() {
    }

    /** The one ready goal on the sheet, or -1: then the sheet draws its usual cards. */
    static int goalIndex(TellPlan plan, java.util.Set<Integer> removed) {
        int found = -1;
        int shown = 0;
        for (int i = 0; i < plan.cards().size(); i++) {
            if (removed.contains(i)) {
                continue;
            }
            shown++;
            TellCard card = plan.cards().get(i);
            if (card.spec() instanceof JobSpec.Goal && card.ready() && !plan.done(i)) {
                found = i;
            }
        }
        return shown == 1 ? found : -1;
    }

    /** Draws the goal sheet; returns the click's answer when Run overnight or Add to queue was clicked. */
    static @Nullable StartResult draw(Ui6Context ui, Object owner, TellPlan plan, int i, float sx, float sy, float sw, float sh) {
        TellCard card = plan.cards().get(i);
        JobSpec.Goal goal = (JobSpec.Goal) java.util.Objects.requireNonNull(card.spec());
        LocalPlayer player = Minecraft.getInstance().player;
        GoalPlan.Preview preview = player != null
                ? GoalPlan.preview(goal, player.getInventory(), JelloAi.get().settings().mineRules().toolFloor())
                : new GoalPlan.Preview(List.of(), 0, 0, false);

        // The header: what Jello understood, and the bill.
        Ui6Canvas c = ui.canvas();
        String header = JelloText.t("ai.tell.header", "Jello understood") + " · " + JelloText.t("ai.tell.header.oneGoal", "1 goal")
                + " · " + (preview.emptyBag()
                ? JelloText.t("ai.tell.header.stepsEmpty", "{0} steps from an empty bag", preview.steps().size())
                : JelloText.t("ai.tell.header.steps", "{0} steps", preview.steps().size()));
        AiKit.sect(ui, header, sx + PAD, sy + 34.0F);
        ui.textMiddle(AiLook.ui(), TellLines.costLine(plan), sx + sw - PAD, sy + 40.0F, 14.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
        float chipX = sx + PAD;
        chipX += AiKit.chipSmall(ui, JelloText.t("ai.tell.chip.jello", "Jello"), AiKit.Chip.NEU, false, chipX, sy + 60.0F) + 8.0F;
        String server = JelloAi.get().permission(com.mentalfrostbyte.jello.ai.api.Permission.Activity.WALK).server();
        if (server != null && !server.isBlank()) {
            AiKit.chipSmall(ui, server, AiKit.Chip.NEU, false, chipX, sy + 60.0F);
        }

        // The steps.
        float lx = sx + PAD;
        float ly = sy + 98.0F;
        float lw = 860.0F;
        float lh = sh - 98.0F - 24.0F;
        AiKit.tile(ui, lx, ly, lw, lh);
        AiKit.item(ui, goal.item(), lx + 26.0F, ly + 22.0F, 30.0F);
        AiKit.textFit(ui, AiLook.medium(), card.title(), lx + 70.0F, ly + 18.0F, 20.0F, AiLook.ink(), lw - 260.0F);
        String about = preview.highMinutes() > 0 ? AiGoalWords.estimate(preview.lowMinutes(), preview.highMinutes()) : null;
        String bag = preview.emptyBag() ? JelloText.t("ai.tell.goal.emptyBag", "your bag is empty, so it starts from wood")
                : JelloText.t("ai.tell.goal.bag", "it skips what your bag already covers");
        String sub = JelloText.t("ai.tell.goal.kind", "Goal") + (about != null ? " · " + com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.lowerFirst(about) : "") + " · " + bag;
        AiKit.textFit(ui, AiLook.ui(), sub, lx + 70.0F, ly + 44.0F, 14.0F, AiLook.muted(), lw - 110.0F);
        TellLines.Chip chip = TellLines.chip(card);
        float chipW = AiKit.chipWidth(ui, chip.text(), true, 12.0F);
        AiKit.chipSmall(ui, chip.text(), chip.tone() == TellLines.Tone.OK ? AiKit.Chip.OK : AiKit.Chip.WA, true,
                lx + lw - 24.0F - chipW, ly + 26.0F);

        List<GoalPlan.PreviewStep> steps = preview.steps();
        int fit = (int) ((lh - 86.0F) / ROW_H);
        float ry = ly + 78.0F;
        for (int k = 0; k < steps.size() && k < fit; k++) {
            GoalPlan.PreviewStep step = steps.get(k);
            boolean last = k == fit - 1 && steps.size() > fit;
            ui.textMiddle(AiLook.ui(), String.valueOf(k + 1), lx + 40.0F, ry + ROW_H * 0.5F, 13.0F, AiLook.faint(), Ui6Canvas.Align.CENTER);
            if (last) {
                AiKit.textFit(ui, AiLook.ui(), JelloText.t("ai.tell.goal.more", "and {0} more steps", steps.size() - k),
                        lx + 100.0F, ry + 12.0F, 15.0F, AiLook.muted(), lw - 130.0F);
                break;
            }
            AiKit.item(ui, step.icon(), lx + 60.0F, ry + 7.0F, 30.0F);
            AiKit.textFit(ui, AiLook.ui(), step.label(), lx + 100.0F, ry + 4.0F, 16.0F, AiLook.ink(), lw - 130.0F);
            AiKit.textFit(ui, AiLook.ui(), step.detail(), lx + 100.0F, ry + 24.0F, 13.0F, AiLook.muted(), lw - 130.0F);
            ry += ROW_H;
        }

        // While you're away.
        float rx = lx + lw + 24.0F;
        float rw = sx + sw - PAD - rx;
        JobSpec.Away away = goal.away();
        JobSpec.Away changed = away;
        AiKit.sect(ui, JelloText.t("ai.goal.away", "While you're away"), rx, ly + 4.0F);
        float fy = ly + 34.0F;
        int done = pick(ui, owner, "done", JelloText.t("ai.goal.away.done", "When it's done"), rx, fy, rw, new String[]{
                AiGoalWords.whenDoneValue(JobSpec.Away.WhenDone.LOG_OFF), AiGoalWords.whenDoneValue(JobSpec.Away.WhenDone.GO_HOME),
                AiGoalWords.whenDoneValue(JobSpec.Away.WhenDone.STAY)}, away.whenDone().ordinal());
        changed = changed.withWhenDone(JobSpec.Away.WhenDone.values()[done]);
        fy += 78.0F;
        int dies = pick(ui, owner, "dies", JelloText.t("ai.goal.away.dies", "If it dies"), rx, fy, rw, new String[]{
                JelloText.t("ai.goal.away.recover", "Go back for its things, then carry on"),
                JelloText.t("ai.goal.away.stopOnDeath", "Stop")}, away.recover() ? 0 : 1);
        fy += 78.0F;
        int players = pick(ui, owner, "players", JelloText.t("ai.goal.away.players", "If a player hurts it or comes close"), rx, fy, rw,
                new String[]{JelloText.t("ai.goal.away.logOff", "Log off"), JelloText.t("ai.goal.away.keepGoing", "Keep going")},
                away.leaveForPlayers() ? 0 : 1);
        fy += 78.0F;
        int stuck = pick(ui, owner, "stuck", JelloText.t("ai.goal.away.stuck", "If it keeps getting stuck"), rx, fy, rw, new String[]{
                JelloText.t("ai.goal.away.stuckLogOff", "Try another way, then log off"),
                JelloText.t("ai.goal.away.stuckStop", "Try another way, then stop")}, away.stuckLogOff() ? 0 : 1);
        fy += 78.0F;
        String[] times = new String[STOP_TIMES.length];
        int timeOn = 0;
        for (int t = 0; t < STOP_TIMES.length; t++) {
            times[t] = STOP_TIMES[t] == null ? JelloText.t("ai.goal.away.noStop", "No time, it runs until done")
                    : JelloText.t("ai.goal.away.stopAt", "{0}, wherever it is", STOP_TIMES[t].toString());
            if (java.util.Objects.equals(STOP_TIMES[t], away.stopBy())) {
                timeOn = t;
            }
        }
        int time = pick(ui, owner, "stopBy", JelloText.t("ai.goal.away.stopBy", "Stop by"), rx, fy, rw, times, timeOn);
        changed = new JobSpec.Away(changed.whenDone(), dies == 0, players == 0, stuck == 0, STOP_TIMES[time]);
        fy += 82.0F;
        AiKit.para(ui, JelloText.t("ai.goal.away.note", "Before each step Jello looks in your bag and skips what you already have. "
                + "Nothing waits for an answer while you're away; every stop picks the choice above and goes in the night's log."),
                rx, fy, rw, 13.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4);

        if (!changed.equals(away)) {
            JobSpec.Goal next = new JobSpec.Goal(goal.item(), goal.count(), goal.chest(), changed, goal.label());
            plan.changeSpec(i, next, TellParser.goalTitle(goal.label(), goal.chest() != null, changed.whenDone()));
        }

        // Run overnight, Add to queue.
        float by = sy + sh - 24.0F - AiKit.buttonHeight(false) - 4.0F;
        String run = JelloText.t("ai.tell.btn.runOvernight", "Run overnight");
        float runW = AiKit.buttonWidth(ui, AiKit.Btn.PRI, run, AiIcon.PLAY, false);
        if (AiKit.button(ui, AiKit.part(owner, "goalRun"), rx, by, AiKit.Btn.PRI, run, AiIcon.PLAY, false, true)) {
            return TellJello.get().run(plan, i);
        }
        if (AiKit.button(ui, AiKit.part(owner, "goalQueue"), rx + runW + 12.0F, by, AiKit.Btn.SEC,
                JelloText.t("ai.tell.btn.queue", "Add to queue"), null, false, true)) {
            return TellJello.get().enqueue(plan, i);
        }
        return null;
    }

    /** One "While you're away" choice: its label and a dropdown; returns the index chosen. */
    private static int pick(Ui6Context ui, Object owner, String key, String label, float x, float y, float w, String[] options, int on) {
        ui.textMiddle(AiLook.ui(), label, x, y + 8.0F, 14.0F, AiLook.ink());
        return Ui6Menu.dropdown(ui, AiKit.part(owner, "goal_" + key), options, on, x, y + 22.0F, w, 38.0F);
    }
}
