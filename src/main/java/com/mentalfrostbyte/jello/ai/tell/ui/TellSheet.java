package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.ai.api.Estimate;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.ai.tell.TellCard;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.ai.tell.TellPlan;
import com.mentalfrostbyte.jello.ai.tell.TellProvider;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiMap;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What came back, over the Hub (boards t02 and t03): the cards over the Hub card, each checked against the server's rules
 * and the player's settings, with Run, Add to queue and Edit; nothing starts until a click. A failure or "didn't
 * understand" is one line under the box instead. Esc closes either.
 * <p>Shown as the Hub's dialog, so it draws over the Hub card and takes the clicks there; the box above stays live.
 */
final class TellSheet implements AiScreen.AiDialog {
    private static final float PAD = 34.0F;
    private static final float LINE_H = 58.0F;

    private final TellBox box;
    private @Nullable TellPlan plan;
    private TellLines.@Nullable Line line;
    private final Set<Integer> removed = new HashSet<>();
    private int focus = -1;

    TellSheet(TellBox box) {
        this.box = box;
    }

    boolean showing() {
        return this.plan != null;
    }

    void showPlan(TellPlan plan) {
        this.clear();
        this.plan = plan;
        this.setFocus(firstFocus(plan));
    }

    void showLine(TellLines.Line line) {
        this.clear();
        this.line = line;
    }

    /** Closes the cards (dropping their route preview) and the line. */
    void clear() {
        TellPlan shown = this.plan;
        if (shown != null) {
            TellJello.get().close(shown);
        }

        this.plan = null;
        this.line = null;
        this.removed.clear();
        this.focus = -1;
    }

    /** Called by the box every frame: puts the sheet on the Hub when it has something and nothing else is up there. */
    void attach(Ui6Context ui) {
        AiScreen host = TellBox.host();
        if (host != null && (this.plan != null || this.line != null) && !host.hasDialog()) {
            host.showDialog(this);
        }
    }

    @Override
    public void draw(Ui6Context ui, AiScreen host) {
        TellPlan shown = this.plan;
        if (shown != null) {
            this.cards(ui, host, shown);
        } else if (this.line != null) {
            this.line(ui, host, this.line);
        } else {
            host.closeDialog();
        }
    }

    // ---- The line under the box ----------------------------------------------------------------------------------

    private void line(Ui6Context ui, AiScreen host, TellLines.Line line) {
        float x = this.box.boxX;
        float y = this.box.boxY + this.box.boxH + 10.0F;
        float w = this.box.boxW;
        ui.input.block(this, x, y, w, LINE_H);
        ui.input.escapable(this);
        if (ui.input.escaped(this)) {
            this.clear();
            host.closeDialog();
            return;
        }

        Ui6Canvas c = ui.canvas();
        c.shadow(x, y, w, LINE_H, AiLook.rTile(), AiLook.menuShadow());
        c.roundRect(x, y, w, LINE_H, AiLook.rTile(), AiLook.card());
        TellIcons.draw(c, line.icon(), x + 22.0F, y + 18.0F, 22.0F, TellIcons.ink(line.tone(), true));
        boolean button = line.action() != TellLines.Action.NONE;
        String label = line.action().label();
        float buttonW = button ? AiKit.buttonWidth(ui, AiKit.Btn.GHOST, label, null, true) : 0.0F;
        float textW = w - 76.0F - buttonW - 24.0F;
        AiKit.textFit(ui, AiLook.ui(), line.title(), x + 58.0F, y + 10.0F, 16.0F, TellIcons.ink(line.tone(), false), textW);
        AiKit.textFit(ui, AiLook.ui(), line.detail(), x + 58.0F, y + 32.0F, 13.0F, AiLook.muted(), textW);
        if (button && AiKit.button(ui, AiKit.part(this, "action"), x + w - 18.0F - buttonW, y + (LINE_H - 32.0F) * 0.5F,
                AiKit.Btn.GHOST, label, null, true, true)) {
            TellUi.act(line.action());
        }
    }

    // ---- The cards -----------------------------------------------------------------------------------------------

    private void cards(Ui6Context ui, AiScreen host, TellPlan plan) {
        float sx = this.box.boxX + this.box.boxW - TellBox.CARD_W;
        float sy = this.box.boxY + TellBox.CARD_GAP;
        float sw = TellBox.CARD_W;
        float sh = TellBox.CARD_H;
        if (TellBox.inHub()) {
            JelloHub.Pane pane = JelloHub.pane(ui.density());
            sx = pane.x() + (pane.w() - sw) * 0.5F;
            sy = pane.y();
        }

        ui.input.block(this, sx, sy, sw, sh);
        ui.input.escapable(this);
        if (ui.input.escaped(this)) {
            this.clear();
            host.closeDialog();
            return;
        }

        AiKit.card(ui, sx, sy, sw, sh);
        int goal = TellGoalCard.goalIndex(plan, this.removed);
        if (goal >= 0) {
            // Board G1: one goal gets the whole sheet, its steps and what happens while the player is away.
            StartResult result = TellGoalCard.draw(ui, this, plan, goal, sx, sy, sw, sh);
            if (result != null) {
                this.after(host, plan, result, () -> TellJello.get().run(plan, goal), false);
            }
            return;
        }

        Ui6Canvas c = ui.canvas();
        float inner = sw - PAD * 2.0F;
        AiKit.sect(ui, TellLines.header(plan), sx + PAD, sy + 34.0F);
        ui.textMiddle(AiLook.ui(), TellLines.costLine(plan), sx + sw - PAD, sy + 40.0F, 14.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);

        float top = sy + 72.0F;
        JelloAi ai = JelloAi.get();
        float chipX = sx + PAD;
        if (ai.legit()) {
            chipX += AiKit.chipSmall(ui, JelloText.t("ai.tell.chip.legit", "Jello Legit"), AiKit.Chip.NEU, false, chipX, sy + 60.0F) + 8.0F;
        }

        String server = ai.permission(Permission.Activity.WALK).server();
        if (server != null && !server.isBlank()) {
            AiKit.chipSmall(ui, server, AiKit.Chip.NEU, false, chipX, sy + 60.0F);
            chipX += 1.0F;
        }

        // An OpenAI-compatible service without prices: say so where the cost would be (board t05e's "Cost unknown").
        boolean unpriced = plan.provider() == TellProvider.OPENAI && !plan.cost().known();
        if (unpriced) {
            String hint = JelloText.t("ai.tell.cost.addPrices", "Cost unknown: add {0}’s prices in Settings to count it toward the cap ›",
                    TellJello.get().serviceName());
            float hx = sx + sw - PAD - ui.textWidth(AiLook.ui(), hint, 13.0F);
            AiIcon.WARN.draw(c, hx - 22.0F, sy + 60.0F, 16.0F, AiLook.muted());
            if (TellUi.link(ui, AiKit.part(this, "prices"), hint, hx, sy + 61.0F, 13.0F)) {
                this.clear();
                host.closeDialog();
                TellSettingsPage.open();
                return;
            }
        }

        if (chipX > sx + PAD || unpriced) {
            top += 30.0F;
        }

        List<Integer> shown = new ArrayList<>();
        for (int i = 0; i < plan.cards().size(); i++) {
            if (!this.removed.contains(i)) {
                shown.add(i);
            }
        }

        float bottom = sy + 520.0F;
        int n = shown.size();
        int rows = n <= 3 ? 1 : 2;
        int cols = rows == 1 ? Math.max(1, n) : (n + 1) / 2;
        float gap = rows == 1 && n == 2 ? 48.0F : 20.0F;
        float cw = (inner - gap * (cols - 1)) / cols;
        float ch = (bottom - top - 20.0F * (rows - 1)) / rows;
        for (int k = 0; k < n; k++) {
            int col = k % cols;
            int row = k / cols;
            float x = sx + PAD + col * (cw + gap);
            float y = top + row * (ch + 20.0F);
            this.card(ui, host, plan, shown.get(k), x, y, cw, ch, rows == 1);
            if (gap > 40.0F && col < cols - 1) {
                AiIcon.CHEVRON.drawCentered(c, x + cw + gap * 0.5F, y + ch * 0.5F, 20.0F, AiLook.faint());
            }
        }

        float noteY = sy + 552.0F;
        AiIcon.SHIELD.draw(c, sx + PAD + 2.0F, noteY - 8.0F, 16.0F, AiLook.muted());
        ui.textMiddle(AiLook.ui(), JelloText.t("ai.tell.sheet.note",
                "Nothing starts until you click. Jello checked each job against this server's rules and your settings."),
                sx + PAD + 28.0F, noteY, 14.0F, AiLook.muted());
        AiKit.divH(ui, sx + PAD, sy + 586.0F, inner);
        this.footer(ui, host, plan, sx, sy + 618.0F, sw);
    }

    private void footer(Ui6Context ui, AiScreen host, TellPlan plan, float sx, float y, float sw) {
        if (AiKit.button(ui, AiKit.part(this, "other"), sx + PAD, y, AiKit.Btn.SEC,
                JelloText.t("ai.tell.btn.otherWords", "Try other words"), null, false, true)) {
            this.box.otherWords();
            return;
        }

        int left = this.left(plan);
        boolean anyDone = false;
        for (int i = 0; i < plan.cards().size(); i++) {
            anyDone |= plan.done(i);
        }

        float right = sx + sw - PAD;
        if (left >= 2) {
            String runAll = JelloText.t("ai.tell.btn.runAll", "Run all");
            float runW = AiKit.buttonWidth(ui, AiKit.Btn.PRI, runAll, AiIcon.PLAY, false);
            right -= runW;
            if (AiKit.button(ui, AiKit.part(this, "runAll"), right, y, AiKit.Btn.PRI, runAll, AiIcon.PLAY, false, true)) {
                this.after(host, plan, TellJello.get().runAll(plan), () -> TellJello.get().runAll(plan), true);
                return;
            }

            String addAll = JelloText.t("ai.tell.btn.addAll", "Add all to queue");
            float addW = AiKit.buttonWidth(ui, AiKit.Btn.SEC, addAll, AiIcon.PLUS, false);
            right -= 10.0F + addW;
            if (AiKit.button(ui, AiKit.part(this, "addAll"), right, y, AiKit.Btn.SEC, addAll, AiIcon.PLUS, false, true)) {
                this.after(host, plan, TellJello.get().enqueueAll(plan), () -> TellJello.get().enqueueAll(plan), true);
                return;
            }

            right -= 10.0F;
        }

        String cancel = anyDone ? JelloText.t("ai.tell.btn.close", "Close") : JelloText.t("ai.tell.btn.cancel", "Cancel");
        float cancelW = AiKit.buttonWidth(ui, AiKit.Btn.GHOST, cancel, null, false);
        if (AiKit.button(ui, AiKit.part(this, "cancel"), right - cancelW, y, AiKit.Btn.GHOST, cancel, null, false, true)) {
            this.clear();
            host.closeDialog();
        }
    }

    private void card(Ui6Context ui, AiScreen host, TellPlan plan, int i, float x, float y, float w, float h, boolean roomy) {
        TellCard card = plan.cards().get(i);
        StartResult result = plan.result(i);
        boolean done = plan.done(i);
        String refusal = card.refusal();
        if (refusal == null && result != null && result.outcome() == StartResult.Outcome.REFUSED) {
            refusal = result.reason() != null ? result.reason() : JelloText.t("ai.tell.refused", "Jello AI didn't take it");
        }

        boolean bad = refusal != null;
        Ui6Canvas c = ui.canvas();
        Ui6Input.State over = ui.input.widget(AiKit.part(this, "card" + i), x, y, w, h, false);
        if (over.hovered() && this.focus != i && card.ready() && !done) {
            this.setFocus(i);
        }

        AiKit.tile(ui, x, y, w, h);
        if (bad) {
            c.roundRect(x, y, w, h, AiLook.rTile(), Ui6Color.withAlpha(AiLook.danger(), 0.10F));
        }

        ui.textMiddle(AiLook.ui(), String.valueOf(i + 1), x + 20.0F, y + 38.0F, 15.0F, AiLook.faint());
        JobSpec spec = card.spec();
        if (spec != null) {
            AiKit.item(ui, AiWords.jobIcon(spec), x + 38.0F, y + 20.0F, 36.0F);
        } else {
            AiIcon.PIN.draw(c, x + 40.0F, y + 24.0F, 28.0F, AiLook.muted());
        }

        TellLines.Chip chip = this.chip(card, result, done, bad);
        float chipW = AiKit.chipWidth(ui, chip.text(), true, 12.0F);
        AiKit.chipSmall(ui, chip.text(), kind(chip.tone()), true, x + w - 20.0F - chipW, y + 27.0F);

        AiKit.textFit(ui, AiLook.medium(), card.title(), x + 20.0F, y + 66.0F, 20.0F, AiLook.ink(), w - 40.0F);
        if (spec != null) {
            AiKit.textFit(ui, AiLook.ui(), AiWords.jobDetail(spec), x + 20.0F, y + 94.0F, 14.0F, AiLook.muted(), w - 40.0F);
        }

        float limit = y + h - 70.0F;
        float ly = y + 124.0F;
        if (bad) {
            AiIcon.WARN.draw(c, x + 20.0F, ly, 16.0F, AiLook.danger());
            float used = AiKit.para(ui, refusal, x + 44.0F, ly - 2.0F, w - 64.0F, 14.0F, 20.0F, AiLook.danger(),
                    Ui6Canvas.Align.LEFT, 3);
            ly += Math.max(20.0F, used) + 6.0F;
        } else {
            String estimate = estimate(card.estimate());
            if (estimate != null) {
                ly = this.check(ui, estimate, x, ly, w, limit);
            }
        }

        for (String note : card.notes()) {
            if (ly > limit - 20.0F) {
                break;
            }

            ly = bad ? this.plain(ui, note, x, ly, w) : this.check(ui, note, x, ly, w, limit);
        }

        if (roomy && !bad && !done && i == this.focus && spec instanceof JobSpec.GoTo go && limit - ly > 110.0F) {
            this.map(ui, go, x + 20.0F, ly + 10.0F, w - 40.0F, Math.min(150.0F, limit - ly - 16.0F));
        }

        this.cardButtons(ui, host, plan, i, card, done, bad, x + 20.0F, y + h - 54.0F);
    }

    private void cardButtons(Ui6Context ui, AiScreen host, TellPlan plan, int i, TellCard card, boolean done, boolean bad,
                             float x, float y) {
        if (done) {
            return;
        }

        AiKit.Flow flow = new AiKit.Flow(x, y, 10.0F);
        if (bad) {
            if (flow.button(ui, AiKit.part(this, "remove" + i), AiKit.Btn.SEC, JelloText.t("ai.tell.btn.remove", "Remove"), null, true, true)) {
                this.removed.add(i);
                if (this.removed.size() == plan.cards().size()) {
                    this.clear();
                    host.closeDialog();
                }
            }
            return;
        }

        if (flow.button(ui, AiKit.part(this, "run" + i), AiKit.Btn.PRI, JelloText.t("ai.tell.btn.run", "Run"), AiIcon.PLAY, true, true)) {
            this.after(host, plan, TellJello.get().run(plan, i), () -> TellJello.get().run(plan, i), false);
            return;
        }

        if (flow.button(ui, AiKit.part(this, "queue" + i), AiKit.Btn.SEC, JelloText.t("ai.tell.btn.queue", "Add to queue"), AiIcon.PLUS, true, true)) {
            this.after(host, plan, TellJello.get().enqueue(plan, i), () -> TellJello.get().enqueue(plan, i), false);
            return;
        }

        JobSpec spec = card.spec();
        if (editable(spec) && flow.button(ui, AiKit.part(this, "edit" + i), AiKit.Btn.GHOST, JelloText.t("ai.tell.btn.edit", "Edit"), null, true, true)) {
            AiScreens.edit(host, spec, false);
        }
    }

    /**
     * After a click: the rules question when Jello AI asked one (the click runs again once answered), else the cards
     * close once nothing is left to start, or at once after Run all / Add all.
     */
    private void after(AiScreen host, TellPlan plan, @Nullable StartResult result, Runnable again, boolean all) {
        if (result != null && result.outcome() == StartResult.Outcome.NEEDS_ANSWER) {
            AiScreens.askRules(host, result, again);
            return;
        }

        if ((all && result == null) || this.left(plan) == 0) {
            this.clear();
            host.closeDialog();
        }
    }

    private TellLines.Chip chip(TellCard card, @Nullable StartResult result, boolean done, boolean bad) {
        if (done && result != null) {
            String text = switch (result.outcome()) {
                case QUEUED -> JelloText.t("ai.tell.chip.queued", "Queued");
                case GUIDING -> card.spec() instanceof JobSpec.Farm ? JelloText.t("ai.tell.chip.guiding_farm", "Ripe crops marked")
                        : JelloText.t("ai.tell.chip.guiding", "Guide line shown");
                default -> JelloText.t("ai.tell.chip.started", "Started");
            };
            return new TellLines.Chip(text, TellLines.Tone.OK);
        }

        if (bad && card.refusal() == null) {
            return new TellLines.Chip(JelloText.t("ai.tell.chip.cantRun", "Can't run"), TellLines.Tone.DANGER);
        }

        return TellLines.chip(card);
    }

    private float check(Ui6Context ui, String text, float x, float ly, float w, float limit) {
        AiIcon.CHECK.draw(ui.canvas(), x + 20.0F, ly + 1.0F, 15.0F, AiLook.accent());
        AiKit.textFit(ui, AiLook.ui(), text, x + 44.0F, ly, 14.0F, AiLook.ink(), w - 64.0F);
        return ly + 24.0F;
    }

    private float plain(Ui6Context ui, String text, float x, float ly, float w) {
        AiKit.textFit(ui, AiLook.ui(), text, x + 20.0F, ly, 14.0F, AiLook.muted(), w - 40.0F);
        return ly + 22.0F;
    }

    private void map(Ui6Context ui, JobSpec.GoTo go, float x, float y, float w, float h) {
        JelloAi ai = JelloAi.get();
        RouteView route = ai.previewSpec() == go ? ai.previewRoute() : RouteView.NONE;
        List<BlockPos> path = route.state() == RouteView.State.READY ? route.path() : List.of();
        List<BlockPos> rough = route.state() == RouteView.State.READY ? route.rough() : List.of();
        BlockPos player = W2Services.inWorld() ? W2Services.playerPos() : null;
        AiMap.draw(ui, x, y, w, h, new AiMap.Layers(path, rough, List.of(), player, go.pos(), AiLook.accent()));
    }

    // ---- Small parts ---------------------------------------------------------------------------------------------

    private int left(TellPlan plan) {
        int left = 0;
        for (int i = 0; i < plan.cards().size(); i++) {
            if (plan.cards().get(i).ready() && !plan.done(i) && !this.removed.contains(i)) {
                left++;
            }
        }

        return left;
    }

    private void setFocus(int index) {
        this.focus = index;
        TellPlan shown = this.plan;
        if (shown != null && index >= 0) {
            TellJello.get().focus(shown, index);
        }
    }

    /** The card whose route shows first: the first ready walk with a spot, else the first ready card. */
    private static int firstFocus(TellPlan plan) {
        int first = -1;
        for (int i = 0; i < plan.cards().size(); i++) {
            TellCard card = plan.cards().get(i);
            if (!card.ready()) {
                continue;
            }

            if (card.spec() instanceof JobSpec.GoTo) {
                return i;
            }

            if (first < 0) {
                first = i;
            }
        }

        return first;
    }

    /** Kinds Jello AI has a screen for (Go to a saved place, Mine, Area); {@link AiScreens#edit} says no to the rest. */
    private static boolean editable(@Nullable JobSpec spec) {
        return spec instanceof JobSpec.GoTo || spec instanceof JobSpec.Mine || spec instanceof JobSpec.Area || spec instanceof JobSpec.Fill;
    }

    private static @Nullable String estimate(Estimate estimate) {
        if (estimate == null || estimate == Estimate.UNKNOWN) {
            return null;
        }

        List<String> parts = new ArrayList<>();
        if (estimate.etaTicks() > 0) {
            parts.add(JelloText.t("ai.tell.estimate.about", "About {0}", AiWords.about(estimate.etaTicks())));
        }

        if (estimate.blocks() == 0) {
            parts.add(JelloText.t("ai.tell.estimate.noBreak", "no blocks to break"));
        } else if (estimate.blocks() > 0) {
            parts.add(JelloText.t("ai.tell.estimate.break", "{0} blocks to break", AiWords.num(estimate.blocks())));
        }

        return parts.isEmpty() ? null : String.join(" · ", parts);
    }

    private static AiKit.Chip kind(TellLines.Tone tone) {
        return switch (tone) {
            case OK -> AiKit.Chip.OK;
            case WARN -> AiKit.Chip.WA;
            case DANGER -> AiKit.Chip.BAD;
            case NEUTRAL -> AiKit.Chip.NEU;
        };
    }
}
