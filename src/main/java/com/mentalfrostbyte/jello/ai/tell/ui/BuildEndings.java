package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.ai.tell.build.BuildRun;
import com.mentalfrostbyte.jello.ai.tell.build.BuildView;
import com.mentalfrostbyte.jello.ai.tell.build.ModuleEngine;
import com.mentalfrostbyte.jello.ai.tell.build.ModulePlan;
import com.mentalfrostbyte.jello.ai.tell.build.ModuleWriter;
import com.mentalfrostbyte.jello.ai.tell.ui.BuildStage.Action;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The panels on Build a module's stage when a build ends without a module (board mb02): a part Jello can't do yet
 * (frame 1), a server whose rules keep it off (frame 2), a model that failed (frame 4), and a script that still fails its
 * check or its tests (frame 5). A long sentence (another language, the model's own words) makes its panel taller.
 */
final class BuildEndings {
    private static final float PANEL_W = 384.0F;
    private static final float PAD = 22.0F;
    private static final float INNER = PANEL_W - 2.0F * PAD;
    /** Rows of 25 px between frame 5's header and its tries. */
    private static final int FAIL_ROWS = 10;
    private static final int MAX_ISSUES = 3;

    private final Object id;

    BuildEndings(Object id) {
        this.id = id;
    }

    /** Draws the ending's panel over the stage pane at (x, y), {@code a} of the way in. */
    Action draw(Ui6Context ui, float x, float y, BuildView v, float a, @Nullable String rest) {
        if (a <= 0.0F || v.outcome == null) {
            return Action.NONE;
        }
        Ui6Canvas c = ui.canvas();
        boolean live = a > 0.6F;
        c.push();
        c.opacity(a);
        float slide = 30.0F * (1.0F - BuildAnim.OUT5.at(a));
        Action action = switch (v.outcome) {
            case READY -> Action.NONE;
            case CANT_BUILD -> this.part(ui, x + 450.0F + slide, y + 160.0F, v, rest != null, live);
            case NOT_ALLOWED -> this.blocked(ui, x + 450.0F + slide, y + 160.0F, v, live);
            // The writing panel is already there: it turns into this one without moving.
            case MODEL_FAILED, NOT_SAVED -> this.stopped(ui, x + 450.0F + (v.status(BuildRun.Step.WRITE) == BuildRun.Status.FAILED
                    ? 0.0F : slide), y + 170.0F, v);
            case CHECK_FAILED -> this.failed(ui, x, y + slide * 0.5F, v, live);
        };
        c.pop();
        return action;
    }

    // ---- Frame 1: one part isn't possible yet ------------------------------------------------------------------

    private record Row(ModuleEngine.Kind kind, List<String> text, List<String> under, boolean can) {
        float height() {
            return 59.0F + 20.0F * (this.text.size() - 1) + 18.0F * (this.under.size() - 1);
        }
    }

    /** What Jello can do of it and what it can't, with "Build the rest" when that leaves something useful. */
    private Action part(Ui6Context ui, float x, float y, BuildView v, boolean canRest, boolean live) {
        ModulePlan plan = v.plan;
        if (plan == null || plan.missing() == null) {
            return Action.NONE;
        }
        Ui6Canvas c = ui.canvas();
        ModuleEngine.Kind[] kinds = {ModuleEngine.Kind.WHEN, ModuleEngine.Kind.IF, ModuleEngine.Kind.DO};
        float kindW = 44.0F;
        for (ModuleEngine.Kind kind : kinds) {
            kindW = Math.max(kindW, BuildStage.kindWidth(ui, BuildStage.kindWord(kind)));
        }
        float textX = PAD + 28.0F + kindW + 10.0F;
        List<Row> rows = new ArrayList<>();
        for (ModuleEngine.Kind kind : kinds) {
            List<String> can = switch (kind) {
                case WHEN -> plan.when();
                case IF -> plan.rules();
                default -> plan.does();
            };
            if (!can.isEmpty()) {
                rows.add(new Row(kind, c.wrap(AiLook.light(), BuildStage.joined(kind, can), 14.0F, PANEL_W - PAD - textX, 2),
                        c.wrap(AiLook.light(), JelloText.t("ai.build.part.can", "Jello can do this"), 13.0F, INNER - 28.0F, 2), true));
            }
            if (plan.missing().kind() == kind) {
                rows.add(new Row(kind, c.wrap(AiLook.light(), plan.missing().part(), 14.0F, PANEL_W - PAD - textX, 2),
                        c.wrap(AiLook.light(), plan.missing().reason(), 13.0F, INNER - 28.0F, 2), false));
            }
        }
        String body = JelloText.t("ai.build.part.body", "Jello AI only uses Jello's own hooks. This needs one Jello doesn't have.");
        List<String> title = c.wrap(AiLook.medium(), JelloText.t("ai.build.part.title", "One part isn't possible yet"), 17.0F, INNER, 2);
        float bodyTop = 46.0F + 22.0F * (title.size() - 1);
        float line1 = bodyTop + Math.max(40.0F, AiKit.paraHeight(ui, body, INNER, 13.5F, 20.0F, 4, AiLook.light())) + 14.0F;
        float rowsH = 0.0F;
        for (Row row : rows) {
            rowsH += row.height();
        }
        float line2 = line1 + 14.0F + Math.max(rowsH, 118.0F) + 30.0F;
        BuildStage.glassPanel(c, x, y, PANEL_W, line2 + 94.0F);

        lines(ui, title, x + PAD, y + 31.0F, 22.0F, AiLook.medium(), 17.0F, AiLook.ink());
        AiKit.para(ui, body, x + PAD, y + bodyTop, INNER, 13.5F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4);
        c.rect(x + PAD, y + line1, INNER, 1.0F, AiLook.divider());
        float top = y + line1 + 14.0F;
        for (Row row : rows) {
            float mid = top + 15.0F;
            if (row.can) {
                BuildKit.tick(c, x + PAD + 9.0F, mid, 9.0F);
            } else {
                BuildKit.bang(c, x + PAD + 9.0F, mid, 9.0F);
            }
            BuildStage.kindLetters(ui, BuildStage.kindWord(row.kind), x + PAD + 28.0F, mid, BuildStage.kindInk(row.kind));
            lines(ui, row.text, x + textX, mid + 1.0F, 20.0F, AiLook.light(), 14.0F, AiLook.ink());
            lines(ui, row.under, x + PAD + 28.0F, mid + 24.0F + 20.0F * (row.text.size() - 1), 18.0F, AiLook.light(), 13.0F,
                    row.can ? AiLook.muted() : AiLook.warnInk());
            top += row.height();
        }
        c.rect(x + PAD, y + line2, INNER, 1.0F, AiLook.divider());
        Action action = Action.NONE;
        BuildKit.Row buttons = new BuildKit.Row(ui, x + PAD, y + line2 + 20.0F, live);
        if (canRest && buttons.button(AiKit.part(this.id, "rest"), AiKit.Btn.PRI, JelloText.t("ai.build.part.rest", "Build the rest"))) {
            action = Action.BUILD_REST;
        }
        if (buttons.button(AiKit.part(this.id, "endNotNow"), canRest ? AiKit.Btn.GHOST : AiKit.Btn.SEC,
                JelloText.t("ai.build.card.notNow", "Not now"))) {
            action = Action.NOT_NOW;
        }
        return action;
    }

    // ---- Frame 2: this server's rules keep it off --------------------------------------------------------------

    private Action blocked(Ui6Context ui, float x, float y, BuildView v, boolean live) {
        ModuleEngine.Blocked b = v.check == null ? null : v.check.blocked();
        if (b == null) {
            return Action.NONE;
        }
        Ui6Canvas c = ui.canvas();
        List<String> title = c.wrap(AiLook.medium(), JelloText.t("ai.build.blocked.title", "Not allowed on {0}", b.server()), 17.0F,
                INNER, 2);
        String keep = JelloText.t("ai.build.blocked.keep", "Keep it and it stays off here. {0}", b.elsewhere());
        float bodyTop = 104.0F + 22.0F * (title.size() - 1);
        float line1 = bodyTop + Math.max(40.0F, AiKit.paraHeight(ui, b.reason(), INNER, 13.5F, 20.0F, 4, AiLook.light())) + 34.0F;
        float keepH = Math.max(38.0F, AiKit.paraHeight(ui, keep, INNER, 13.0F, 19.0F, 4, AiLook.light()));
        float buttonTop = line1 + 14.0F + keepH + 20.0F;
        float line2 = buttonTop + 60.0F;
        BuildStage.glassPanel(c, x, y, PANEL_W, line2 + 70.0F);

        c.roundRect(x + PAD, y + 20.0F, 40.0F, 40.0F, 12.0F, AiLook.dangerSoft());
        AiIcon.LOCK.drawCentered(c, x + PAD + 20.0F, y + 40.0F, 20.0F, AiLook.danger());
        lines(ui, title, x + PAD, y + 87.0F, 22.0F, AiLook.medium(), 17.0F, AiLook.ink());
        AiKit.para(ui, b.reason(), x + PAD, y + bodyTop, INNER, 13.5F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4);
        c.rect(x + PAD, y + line1, INNER, 1.0F, AiLook.divider());
        AiKit.para(ui, keep, x + PAD, y + line1 + 14.0F, INNER, 13.0F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4);
        Action action = Action.NONE;
        BuildKit.Row buttons = new BuildKit.Row(ui, x + PAD, y + buttonTop, live);
        if (buttons.button(AiKit.part(this.id, "keep"), AiKit.Btn.SEC, JelloText.t("ai.build.blocked.keepOff", "Keep it, off"))) {
            action = Action.KEEP_OFF;
        }
        if (buttons.button(AiKit.part(this.id, "discard"), AiKit.Btn.GHOST, JelloText.t("ai.build.blocked.discard", "Discard"))) {
            action = Action.NOT_NOW;
        }
        c.rect(x + PAD, y + line2, INNER, 1.0F, AiLook.divider());
        String rules = c.fit(AiLook.ui(), JelloText.t("ai.build.blocked.rules", "See {0}'s rules ›", b.server()), 13.0F, INNER);
        if (TellUi.link(ui, AiKit.part(this.id, "rules"), rules, x + PAD, y + line2 + 18.0F, 13.0F) && live) {
            action = Action.SEE_RULES;
        }
        return action;
    }

    // ---- Frame 4: the model failed (or the module couldn't be saved) -------------------------------------------

    /** The unfinished script, dimmed, and what went wrong; without a script, only what went wrong. */
    private Action stopped(Ui6Context ui, float x, float y, BuildView v) {
        Ui6Canvas c = ui.canvas();
        boolean saving = v.outcome == BuildRun.Outcome.NOT_SAVED;
        String what = saving ? BuildKit.trimStop(v.detail(BuildRun.Step.READY)) : v.failure == null ? "" : v.failure.title();
        if (what.isEmpty()) {
            what = JelloText.t("ai.build.stop.notSaved", "Jello couldn't save the module");
        }
        String why = saving ? JelloText.t("ai.build.stop.nothingSaved", "The script passed its check and its tests, but nothing was saved.")
                : why(v);
        float boxW = PANEL_W - 40.0F;
        List<String> title = c.wrap(AiLook.medium(), what, 15.0F, boxW - 32.0F, 3);
        float textTop = 18.0F + 20.0F * title.size();
        float textH = why.isEmpty() ? 0.0F : AiKit.paraHeight(ui, why, boxW - 32.0F, 13.0F, 19.0F, 5, AiLook.light());
        String script = v.typedScript();
        boolean code = !script.isBlank();
        float boxH = Math.max(code ? 96.0F : 0.0F, textTop + textH + 16.0F);
        float boxTop = code ? 200.0F : 20.0F;
        float h = boxTop + boxH + 20.0F;
        float top = code ? y : y + 160.0F - h * 0.5F;
        BuildStage.glassPanel(c, x, top, PANEL_W, h);
        if (code) {
            BuildKit.fileIcon(c, x + PAD, top + 19.0F);
            String chip = chipText(v);
            float chipW = BuildKit.chipWidth(ui, chip, BuildKit.Lead.NONE);
            String name = BuildStage.fileName(v.plan == null ? "module" : v.plan.name());
            ui.textMiddle(BuildStage.codeFont(), c.fit(BuildStage.codeFont(), name, 13.0F, PANEL_W - 42.0F - 30.0F - chipW), x + 42.0F,
                    top + 26.0F, 13.0F, AiLook.muted());
            BuildKit.chip(ui, chip, AiKit.Chip.BAD, BuildKit.Lead.NONE, x + PANEL_W - 18.0F - chipW, top + 14.0F);
            c.rect(x, top + 52.0F, PANEL_W, 1.0F, AiLook.divider());
            String[] all = script.split("\n", -1);
            c.push();
            c.clip(x, top + 54.0F, PANEL_W, 138.0F);
            c.opacity(0.5F);
            for (int i = 0; i < Math.min(5, all.length); i++) {
                BuildStage.codeLine(ui, all[i], x + 20.0F, top + 74.5F + i * 25.0F, 13.5F, PANEL_W - 40.0F);
            }
            c.pop();
        }
        c.roundRect(x + 20.0F, top + boxTop, boxW, boxH, 12.0F, AiLook.dangerSoft());
        lines(ui, title, x + 36.0F, top + boxTop + 24.0F, 20.0F, AiLook.medium(), 15.0F, BuildKit.DANGER_INK);
        if (!why.isEmpty()) {
            AiKit.para(ui, why, x + 36.0F, top + boxTop + textTop, boxW - 32.0F, 13.0F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 5);
        }
        return Action.NONE;
    }

    /** "The script wasn't finished, so nothing ran. Counted: about 0.3 ¢.", with what to do when it isn't just to try again. */
    private static String why(BuildView v) {
        List<String> parts = new ArrayList<>();
        if (v.status(BuildRun.Step.WRITE) == BuildRun.Status.FAILED) {
            parts.add(JelloText.t("ai.build.stop.unfinished", "The script wasn't finished, so nothing ran."));
        } else if (v.script != null) {
            parts.add(JelloText.t("ai.build.stop.fixing", "Jello AI was still fixing the script, so nothing ran."));
        }
        TellFailure failure = v.failure;
        if (failure != null && !failure.detail().isEmpty()
                && (parts.isEmpty() || TellLines.failure(failure).action() != TellLines.Action.TRY_AGAIN)) {
            parts.add(failure.detail());
        }
        if (v.requests > 0 && v.spentKnown && v.spent > 0.0) {
            parts.add(JelloText.t("ai.build.stop.counted", "Counted: {0}.", BuildKit.money(v)));
        }
        return String.join(" ", parts);
    }

    // ---- Frame 5: the script still fails -----------------------------------------------------------------------

    /** One thing wrong: where (a line, or a test's situation) and what. {@code line} is 0 when it isn't about one line. */
    private record Issue(int line, String where, String what) {
    }

    /** True when the last try checked but a test still failed. */
    static boolean testsFailed(BuildView v) {
        return v.check != null && v.check.passed() && v.test != null && !v.test.allPassed();
    }

    private static List<Issue> issues(BuildView v) {
        List<Issue> out = new ArrayList<>();
        if (testsFailed(v)) {
            for (ModuleEngine.Outcome o : v.test.outcomes()) {
                if (!o.passed()) {
                    out.add(new Issue(0, o.scenario().given(), o.result()));
                }
            }
        } else if (v.check != null) {
            for (ModuleEngine.Problem p : v.check.problems()) {
                out.add(new Issue(p.line(), p.line() > 0 ? JelloText.t("ai.build.fail.line", "Line {0}", p.line()) : "", p.message()));
            }
        }
        return out.size() > MAX_ISSUES ? out.subList(0, MAX_ISSUES) : out;
    }

    private Action failed(Ui6Context ui, float x, float y, BuildView v, boolean live) {
        Ui6Canvas c = ui.canvas();
        float px = x + 36.0F;
        float py = y + 136.0F;
        float w = 788.0F;
        BuildStage.glassPanel(c, px, py, w, 420.0F);
        BuildKit.fileIcon(c, px + PAD, py + 24.0F);
        ui.textMiddle(BuildStage.codeFont(), BuildStage.fileName(v.plan == null ? "module" : v.plan.name()), px + 42.0F, py + 31.0F, 13.0F,
                AiLook.muted());
        int tries = Math.max(1, v.tries.size());
        String chip = JelloText.t("ai.build.fail.try", "Try {0} of {1}", tries, ModuleWriter.RETRIES + 1);
        BuildKit.chip(ui, chip, AiKit.Chip.NEU, BuildKit.Lead.NONE, px + w - 18.0F - BuildKit.chipWidth(ui, chip, BuildKit.Lead.NONE),
                py + 14.0F);
        c.rect(px, py + 52.0F, w, 1.0F, AiLook.divider());

        // The script around the first problem's line, then what is wrong.
        List<Issue> issues = issues(v);
        String[] all = (v.script == null ? "" : v.script).split("\n", -1);
        int rows = FAIL_ROWS - Math.max(1, issues.size());
        int[] window = window(all.length, issues.isEmpty() ? 0 : issues.get(0).line(), rows);
        c.push();
        c.clip(px, py + 53.0F, w, 284.0F);
        float top = py + 62.0F;
        for (int i = window[0]; i < window[1]; i++) {
            int number = i + 1;
            if (issues.stream().anyMatch(p -> p.line() == number)) {
                c.rect(px, top, w, 25.0F, AiLook.dangerSoft());
                c.rect(px, top, 3.0F, 25.0F, AiLook.danger());
            }
            ui.textMiddle(BuildStage.codeFont(), String.valueOf(number), px + 46.0F, top + 12.5F, 13.0F, AiLook.faint(),
                    Ui6Canvas.Align.RIGHT);
            BuildStage.codeLine(ui, all[i], px + 60.0F, top + 12.5F, 13.5F, w - 80.0F);
            top += 25.0F;
        }
        top += 5.0F;
        for (Issue issue : issues) {
            float mid = top + 10.0F;
            BuildKit.cross(c, px + 69.0F, mid, 9.0F);
            float at = px + 86.0F;
            float end = px + w - 20.0F;
            if (!issue.where().isEmpty()) {
                at += ui.textMiddle(AiLook.ui(), c.fit(AiLook.ui(), issue.where(), 14.0F, (end - at) * 0.6F), at, mid, 14.0F,
                        BuildKit.DANGER_INK) + 8.0F;
            }
            // Only one problem leaves room for a second line.
            lines(ui, c.wrap(AiLook.light(), issue.what(), 14.0F, end - at, issues.size() == 1 ? 2 : 1), at, mid, 19.0F, AiLook.light(),
                    14.0F, AiLook.ink());
            top += 25.0F;
        }
        c.pop();

        c.rect(px + 20.0F, py + 338.0F, w - 40.0F, 1.0F, AiLook.divider());
        float at = px + 20.0F;
        for (int i = 0; i < v.tries.size(); i++) {
            boolean last = i == v.tries.size() - 1;
            int count = v.tries.get(i);
            String text = count == 1 ? JelloText.t("ai.build.fail.triedOne", "Try {0} · 1 problem", i + 1)
                    : JelloText.t("ai.build.fail.tried", "Try {0} · {1} problems", i + 1, count);
            at += ui.textMiddle(last ? AiLook.ui() : AiLook.light(), text, at, py + 362.0F, 13.0F, last ? BuildKit.DANGER_INK : AiLook.muted())
                    + 22.0F;
        }

        Action action = Action.NONE;
        BuildKit.Row buttons = new BuildKit.Row(ui, px, y + 690.0F, live);
        if (buttons.button(AiKit.part(this.id, "again"), AiKit.Btn.PRI, JelloText.t("ai.build.fail.again", "Try again"))) {
            action = Action.TRY_AGAIN;
        }
        if (buttons.button(AiKit.part(this.id, "copyFailed"), AiKit.Btn.SEC, JelloText.t("ai.build.fail.copy", "Copy script"))) {
            action = Action.COPY;
        }
        if (buttons.button(AiKit.part(this.id, "endNotNow"), AiKit.Btn.GHOST, JelloText.t("ai.build.card.notNow", "Not now"))) {
            action = Action.NOT_NOW;
        }
        return action;
    }

    /** Which lines to show, {@code [from, to)}: all of a short script, else {@code rows} with {@code line} (1-based) in them. */
    static int[] window(int lines, int line, int rows) {
        if (lines <= rows) {
            return new int[]{0, lines};
        }
        int from = line <= 0 ? 0 : Math.max(0, Math.min(lines - rows, line - 1 - rows * 2 / 3));
        return new int[]{from, from + rows};
    }

    // ---- Shared ------------------------------------------------------------------------------------------------

    /** The state chip's words for how it ended. */
    static String chipText(BuildView v) {
        return switch (v.outcome) {
            case CANT_BUILD -> JelloText.t("ai.build.chip.cantBuild", "Can't build yet");
            case NOT_ALLOWED -> JelloText.t("ai.build.chip.notAllowed", "Not allowed here");
            case CHECK_FAILED -> testsFailed(v) ? JelloText.t("ai.build.chip.testsFailed", "Tests failed")
                    : JelloText.t("ai.build.chip.failedCheck", "Check failed");
            case NOT_SAVED -> JelloText.t("ai.build.chip.notSaved", "Not saved");
            case null, default -> JelloText.t("ai.build.chip.stopped", "Stopped");
        };
    }

    private static void lines(Ui6Context ui, List<String> lines, float x, float cy, float lineH, Ui6Font font,
                              float size, int color) {
        for (int i = 0; i < lines.size(); i++) {
            ui.textMiddle(font, lines.get(i), x, cy + i * lineH, size, color);
        }
    }
}
