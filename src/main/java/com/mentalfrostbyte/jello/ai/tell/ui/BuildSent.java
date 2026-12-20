package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.ModelCall;
import com.mentalfrostbyte.jello.ai.tell.build.BuildRun;
import com.mentalfrostbyte.jello.ai.tell.build.BuildView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;
import java.util.function.UnaryOperator;

/**
 * "What was sent": the text of every request a build sent, as it went out and read only, so the player can see that it
 * was their words, the plan and the script. What goes along with each one, Jello's instructions and its list of hooks
 * ({@code ModulePrompt.system}, {@code planTool}), is the same for everyone and only named. Made when the page opens;
 * the player's key is not in a request's text, and one they typed themselves is hidden here.
 */
final class BuildSent {
    private static final float PAD = 36.0F;
    private static final float SIZE = 14.0F;
    private static final float LINE = 20.0F;
    /** A box's edge to its text, sideways, and to the middle of its first and last line. */
    private static final float BOX_X = 16.0F;
    private static final float BOX_Y = 22.0F;
    /** Between two turns of one request, with a hairline in its middle. */
    private static final float TURN_GAP = 16.0F;

    private final List<BuildRun.Event.Sent> requests = new ArrayList<>();
    private final String cost;

    /** The requests of {@code v}; {@code hide} takes a key out of a text. */
    BuildSent(BuildView v, UnaryOperator<String> hide) {
        for (BuildRun.Event.Sent s : v.sent) {
            this.requests.add(new BuildRun.Event.Sent(s.ask(),
                    s.turns().stream().map(t -> new ModelCall.Turn(t.user(), hide.apply(t.text()))).toList(), s.service(), s.model()));
        }
        this.cost = v.requests > 0 ? BuildKit.money(v) : "";
    }

    static String title() {
        return JelloText.t("ai.build.sent.title", "What was sent");
    }

    /** "2 requests to Anthropic · Opus 5.5 · about 0.6 ¢"; without the cost when no request was answered. */
    private String summary() {
        BuildRun.Event.Sent last = this.requests.get(this.requests.size() - 1);
        String text = this.requests.size() == 1 ? JelloText.t("ai.build.sent.one", "1 request to {0}", last.service())
                : JelloText.t("ai.build.sent.many", "{0} requests to {1}", this.requests.size(), last.service());
        return text + " · " + last.model() + (this.cost.isEmpty() ? "" : " · " + this.cost);
    }

    private String label(int i) {
        return switch (this.requests.get(i).ask()) {
            case PLAN -> JelloText.t("ai.build.sent.plan", "Request {0} · Plan", i + 1);
            case SCRIPT -> JelloText.t("ai.build.sent.script", "Request {0} · Script", i + 1);
            case FIX -> JelloText.t("ai.build.sent.fix", "Request {0} · Fix", i + 1);
        };
    }

    /** What Copy puts on the clipboard: each request's label and text. */
    String copied() {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < this.requests.size(); i++) {
            StringBuilder text = new StringBuilder(this.label(i));
            for (ModelCall.Turn turn : this.requests.get(i).turns()) {
                text.append('\n').append(turn.text()).append('\n');
            }
            parts.add(text.toString());
        }
        return String.join("\n", parts).stripTrailing();
    }

    /** One request, laid out: its turns' lines and its box's height. */
    private record Box(List<List<String>> turns, float height) {
    }

    /** The page's text, on the white card at (x, y), {@code w} wide, from its title down to {@code bottom}. */
    void draw(Ui6Context ui, float x, float y, float w, float bottom) {
        Ui6Canvas c = ui.canvas();
        float tx = x + PAD;
        float tw = w - 2.0F * PAD;
        ui.textMiddle(AiLook.medium(), title(), tx, y + 50.0F, 24.0F, AiLook.ink());
        ui.textMiddle(AiLook.light(), c.fit(AiLook.light(), this.summary(), SIZE, tw), tx, y + 81.0F, SIZE, AiLook.muted());
        float top = y + 112.0F;

        List<Box> boxes = new ArrayList<>();
        float height = 0.0F;
        for (BuildRun.Event.Sent request : this.requests) {
            List<List<String>> turns = new ArrayList<>();
            float h = 2.0F * BOX_Y - LINE - TURN_GAP;
            for (ModelCall.Turn turn : request.turns()) {
                List<String> lines = lines(turn.text(), tw - 2.0F * BOX_X, s -> ui.textWidth(AiLook.light(), s, SIZE));
                turns.add(lines);
                h += lines.size() * LINE + TURN_GAP;
            }
            boxes.add(new Box(turns, h));
            height += 40.0F + h;
        }
        String with = this.requests.size() == 2 ? JelloText.t("ai.build.sent.both", "With both")
                : JelloText.t("ai.build.sent.every", "With every request");
        String note = JelloText.t("ai.build.sent.note", "Jello's own instructions and its list of hooks, the same for every player. "
                + "Jello added nothing about your world, server, inventory or Minecraft account.");
        float noteH = AiKit.paraHeight(ui, note, tw, SIZE, 21.0F, 4, AiLook.light());
        height += 40.0F + noteH + 18.0F;

        // The card's full width scrolls; the bar runs along its edge.
        Ui6Scroll scroll = Ui6Scroll.of(ui, this);
        float viewH = bottom - top;
        float offset = scroll.begin(ui, this, x, top, w - 4.0F, viewH, height);
        float at = top - offset;
        for (int i = 0; i < boxes.size(); i++) {
            Box box = boxes.get(i);
            AiKit.sect(ui, this.label(i), tx, at + 17.8F);
            this.box(ui, tx, at + 40.0F, tw, box, this.requests.get(i).turns(), top, bottom);
            at += 40.0F + box.height;
        }
        AiKit.sect(ui, with, tx, at + 17.8F);
        AiKit.para(ui, note, tx, at + 40.5F, tw, SIZE, 21.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4);
        scroll.end(ui);
        // More above or below fades out instead of being cut.
        fade(c, tx, top, tw, Math.min(1.0F, offset / 24.0F), true);
        fade(c, tx, bottom, tw, Math.min(1.0F, Math.max(0.0F, height - viewH - offset) / 24.0F), false);
        c.rect(tx, top, tw, 1.0F, AiLook.divider());
    }

    /** A request's grey box: Jello's side in ink, the model's own earlier scripts lighter. Only the lines in sight are drawn. */
    private void box(Ui6Context ui, float x, float y, float w, Box box, List<ModelCall.Turn> turns, float from, float to) {
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, w, box.height, 12.0F, AiLook.tile());
        float mid = y + BOX_Y;
        for (int t = 0; t < box.turns.size(); t++) {
            if (t > 0) {
                c.rect(x + BOX_X, mid - LINE * 0.5F + TURN_GAP * 0.5F, w - 2.0F * BOX_X, 1.0F, AiLook.divider());
                mid += TURN_GAP;
            }
            int ink = turns.get(t).user() ? AiLook.ink() : AiLook.muted();
            for (String line : box.turns.get(t)) {
                if (mid > from - LINE && mid < to + LINE && !line.isBlank()) {
                    ui.textMiddle(AiLook.light(), line, x + BOX_X, mid, SIZE, ink);
                }
                mid += LINE;
            }
        }
    }

    private static void fade(Ui6Canvas c, float x, float edge, float w, float a, boolean down) {
        if (a <= 0.0F) {
            return;
        }
        c.push();
        c.opacity(a);
        c.gradientV(x, down ? edge : edge - 28.0F, w, 28.0F, 0.0F, down ? 0xFFFFFFFF : 0x00FFFFFF, down ? 0x00FFFFFF : 0xFFFFFFFF);
        c.pop();
    }

    /**
     * {@code text} in lines at most {@code width} wide with every character kept, spaces at a line's start too: a line
     * that is too long breaks after a space, or anywhere in a word that has none.
     */
    static List<String> lines(String text, float width, ToDoubleFunction<String> measure) {
        List<String> out = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            String rest = line;
            while (measure.applyAsDouble(rest) > width && rest.codePointCount(0, rest.length()) > 1) {
                int fits = 0;
                int low = 1;
                int high = rest.codePointCount(0, rest.length()) - 1;
                while (low <= high) {
                    int middle = (low + high) >>> 1;
                    if (measure.applyAsDouble(rest.substring(0, rest.offsetByCodePoints(0, middle)).stripTrailing()) <= width) {
                        fits = middle;
                        low = middle + 1;
                    } else {
                        high = middle - 1;
                    }
                }
                int cut = rest.offsetByCodePoints(0, Math.max(1, fits));
                int space = rest.lastIndexOf(' ', cut - 1) + 1;
                // Not after the spaces a line starts with: that would leave an empty line.
                if (space > 0 && !rest.substring(0, space).isBlank()) {
                    cut = space;
                }
                out.add(rest.substring(0, cut));
                rest = rest.substring(cut);
            }
            out.add(rest);
        }
        return out;
    }
}
