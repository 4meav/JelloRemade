package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.ai.tell.TellProvider;
import com.mentalfrostbyte.jello.ai.tell.build.BuildRun;
import com.mentalfrostbyte.jello.ai.tell.build.BuildSession;
import com.mentalfrostbyte.jello.ai.tell.build.BuildView;
import com.mentalfrostbyte.jello.ai.tell.build.ModuleEngines;
import com.mentalfrostbyte.jello.ai.tell.build.ModulePlan;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toast;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toasts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;

import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.OUT;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.OUT5;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.SPRING;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.after;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.plus;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.progress;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.tween;

/**
 * Jello AI's Build a module (board mb01): the player describes a module, Jello AI writes it through Tell Jello's
 * provider, checks it, tests it and saves it off; the player reads the card and switches it on. The left column is the
 * chat with the steps as they really happen; the right is {@link BuildStage}. Closing the screen leaves a running build
 * going; opening it again shows it.
 */
public final class BuildScreen extends AiScreen {
    private static final float CARD_W = 1400.0F;
    private static final float CARD_H = 780.0F;
    private static final float CHAT_W = 540.0F;
    /** A step's height with a one-line detail, and what a detail's second line adds. */
    private static final float STEP_H = 48.0F;
    private static final float DETAIL_LINE = 18.0F;
    /** How far the conversation may move up, the request's bubble still clear of the heading. */
    private static final float MAX_LIFT = 24.0F;
    /** One thread a build: the model's answers take seconds. */
    private static final Executor WORKER = runnable -> {
        Thread thread = new Thread(runnable, "Jello module builder");
        thread.setDaemon(true);
        thread.start();
    };
    private static @Nullable BuildSession current;

    private final BuildSession session;
    private final BuildStage stage = new BuildStage(this);
    private final Object composerId = new Object();
    private final Object scriptEsc = new Object();
    private final Ui6TextModel composer = new Ui6TextModel().maxLength(400);
    private final long openedAt = SigmaClock.millis();
    private boolean focusNext = true;
    private boolean showScript;
    private boolean changing;

    private BuildScreen(@Nullable Screen parent) {
        super(JelloText.t("ai.build.title", "Build a module"), parent);
        BuildSession last = current;
        if (last == null || !last.worthReopening()) {
            Minecraft mc = Minecraft.getInstance();
            last = new BuildSession(call -> TellJello.get().call(call), ModuleEngines.get(), WORKER, mc::execute, SigmaClock::millis);
            current = last;
        }
        this.session = last;
    }

    /** Opens Build a module over {@code parent}; {@code send}, when given, is sent at once as the player's request. */
    public static void open(@Nullable Screen parent, @Nullable String send) {
        BuildScreen screen = new BuildScreen(parent);
        if (send != null && !send.isBlank()) {
            if (screen.session.building() || !screen.send(send)) {
                screen.composer.setText(send.strip());
            }
        }
        Minecraft.getInstance().gui.setScreen(screen);
    }

    /** Opens it over the screen showing now. */
    public static void open(@Nullable String send) {
        open(Minecraft.getInstance().gui.screen(), send);
    }

    /** Forgets the last build, so the next opening starts empty. */
    static void forget() {
        BuildSession last = current;
        if (last != null) {
            last.cancel();
        }
        current = null;
    }

    /** The capture harness's {@code tell build say}. */
    void devSend(String text) {
        this.send(text);
    }

    /** The capture harness pressing one of the card's buttons. */
    void devPress(BuildStage.Action action) {
        this.act(action, this.session.view(SigmaClock.millis()));
    }

    private boolean send(String text) {
        if (TellLines.state(TellJello.get()) != null || !this.session.send(text)) {
            return false;
        }
        this.composer.setText("");
        this.showScript = false;
        this.changing = false;
        return true;
    }

    // ---- Drawing -----------------------------------------------------------------------------------------------

    /** Build a module has no Jello 5 version, so it keeps the Jello 6 look in both styles. */
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        JelloUi.jello6(() -> super.extractRenderState(graphics));
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        long now = SigmaClock.millis();
        BuildView v = this.session.view(now);
        Ui6Canvas c = ui.canvas();
        float x = this.ox + 260.0F;
        float y = this.oy + 190.0F;
        AiKit.title(ui, JelloText.t("ai.build.title", "Build a module"), x, this.oy + 100.0F);
        this.engineLabel(ui, x + CARD_W, this.oy + 130.0F);
        AiKit.card(ui, x, y, CARD_W, CARD_H);
        // The stage pane: lighter, with a soft light in its middle.
        c.push();
        c.clip(x + CHAT_W, y, CARD_W - CHAT_W, CARD_H);
        c.roundRect(x + CHAT_W - 40.0F, y, CARD_W - CHAT_W + 40.0F, CARD_H, AiLook.rCard(), 0xEBF2F4F7);
        c.glow(x + CHAT_W + 230.0F, y + 230.0F, 400.0F, 340.0F, 170.0F, 110.0F, 0xB3FFFFFF);
        c.rect(x + CHAT_W, y, 1.0F, CARD_H, AiLook.divider());
        c.pop();

        this.chat(ui, x, y, v, now);
        BuildStage.Action action = this.stage.draw(ui, x + CHAT_W, y, v, now, this.session.sentAt(), this.session.on(),
                this.session.onAt(), this.showScript, this.session.script());
        this.act(action, v);
        if (this.showScript) {
            ui.input.escapable(this.scriptEsc);
            if (ui.input.escaped(this.scriptEsc)) {
                this.showScript = false;
            }
        }
        AiKit.footerKeys(ui, x, this.oy + 994.0F, "Enter", JelloText.t("ai.build.key.send", "Send"), "Esc",
                JelloText.t("ai.build.key.close", "Close"));
    }

    /** "✦ Jello AI · Opus 5.5" on the world, right-aligned. */
    private void engineLabel(Ui6Context ui, float right, float cy) {
        String text = JelloText.t("ai.build.engine", "Jello AI · {0}", TellJello.get().modelName());
        float w = ui.textMiddle(AiLook.light(), text, right, cy, 20.0F, AiLook.onWorld(0.82F), Ui6Canvas.Align.RIGHT);
        TellIcons.spark(ui.canvas(), right - w - 18.0F, cy, 9.0F, 0xFFFFFFFF);
    }

    private void act(BuildStage.Action action, BuildView v) {
        switch (action) {
            case SHOW_SCRIPT -> this.showScript = true;
            case DONE -> this.showScript = false;
            case COPY -> {
                String script = this.session.script();
                if (script != null) {
                    Minecraft.getInstance().keyboardHandler.setClipboard(script);
                    Ui6Toasts.show(new Ui6Toast(JelloText.t("ai.build.toast.copied", "Script copied"))
                            .body(JelloText.t("ai.build.toast.copiedLines", "{0} lines on your clipboard", script.split("\n", -1).length))
                            .atBottom());
                }
            }
            case CHANGE -> {
                this.changing = true;
                this.focusNext = true;
            }
            case NOT_NOW -> {
                this.session.dismiss();
                this.onClose();
            }
            case SWITCH_ON -> {
                if (!this.session.switchOn() && this.session.refused() != null && v.installed != null) {
                    Ui6Toasts.show(new Ui6Toast(JelloText.t("ai.build.toast.notOn", "{0} can't come on here", v.installed.name()))
                            .body(this.session.refused())
                            .atBottom());
                } else if (this.session.on() && v.installed != null) {
                    String category = ModulePlan.categoryName(v.installed.category());
                    Ui6Toasts.show(new Ui6Toast(JelloText.t("ai.build.toast.on", "{0} is on", v.installed.name()))
                            .body(JelloText.t("ai.build.toast.where", "Find it in Click GUI › {0}", category))
                            .art((ui, r) -> BuildStage.tileIcon(ui.canvas(), r.x(), r.y(), r.w(), false))
                            .atBottom());
                }
            }
            case NONE -> {
            }
        }
    }

    // ---- The chat ----------------------------------------------------------------------------------------------

    private void chat(Ui6Context ui, float x, float y, BuildView v, long now) {
        ui.textMiddle(AiLook.medium(), JelloText.t("ai.build.chat.title", "Describe a module"), x + 32.0F, y + 41.0F, 22.0F, AiLook.ink());
        ui.textMiddle(AiLook.light(), JelloText.t("ai.build.chat.sub1", "Jello AI writes it, checks it and tests it."), x + 32.0F,
                y + 73.0F, 15.0F, AiLook.muted());
        ui.textMiddle(AiLook.light(), JelloText.t("ai.build.chat.sub2", "Nothing runs until you switch it on."), x + 32.0F,
                y + 95.0F, 15.0F, AiLook.muted());
        TellLines.Line blocked = this.session.building() ? null : TellLines.state(TellJello.get());
        String engine = blocked != null || this.session.started() ? null : this.session.unavailable();
        if (engine != null) {
            blocked = new TellLines.Line(TellLines.Icon.BOX, TellLines.Tone.WARN,
                    JelloText.t("ai.build.chat.noEngine", "Script modules aren't ready"), engine, TellLines.Action.NONE);
        }
        if (!this.session.started()) {
            this.emptyState(ui, x, y, now, blocked);
        } else {
            this.conversation(ui, x, y, v, now);
        }
        this.composer(ui, x, y, blocked);
    }

    /** Before the first request: what to ask for, or what Tell Jello needs first. */
    private void emptyState(Ui6Context ui, float x, float y, long now, TellLines.@Nullable Line blocked) {
        Ui6Canvas c = ui.canvas();
        float a = progress(now, this.openedAt + 150L, 0.6F);
        float cx = x + CHAT_W * 0.5F;
        float top = y + 260.0F + 10.0F * (1.0F - OUT.at(a));
        c.push();
        c.opacity(a);
        c.circle(cx, top + 28.0F, 28.0F, AiLook.accentSoft());
        if (blocked != null) {
            TellIcons.draw(c, blocked.icon(), cx - 13.0F, top + 15.0F, 26.0F, AiLook.accent());
            ui.textMiddle(AiLook.medium(), blocked.title(), cx, top + 84.0F, 18.0F, TellIcons.ink(blocked.tone(), false),
                    Ui6Canvas.Align.CENTER);
            float h = AiKit.para(ui, blocked.detail(), x + 60.0F, top + 104.0F, CHAT_W - 120.0F, 14.0F, 20.0F, AiLook.muted(),
                    Ui6Canvas.Align.CENTER, 3);
            if (blocked.action() != TellLines.Action.NONE) {
                String label = blocked.action().label();
                float bw = AiKit.buttonWidth(ui, AiKit.Btn.SEC, label, null, true);
                if (AiKit.button(ui, AiKit.part(this, "blocked"), cx - bw * 0.5F, top + 118.0F + h, AiKit.Btn.SEC, label, null, true,
                        true)) {
                    TellUi.act(blocked.action());
                }
            }
            ui.textMiddle(AiLook.light(), JelloText.t("ai.build.chat.waits", "What you typed waits here."), cx,
                    top + 180.0F + h, 13.5F, AiLook.faint(), Ui6Canvas.Align.CENTER);
        } else {
            TellIcons.spark(c, cx, top + 28.0F, 12.0F, AiLook.accent());
            ui.textMiddle(AiLook.medium(), JelloText.t("ai.build.chat.ask", "What should your module do?"), cx, top + 84.0F, 18.0F,
                    AiLook.ink(), Ui6Canvas.Align.CENTER);
            String[] ideas = {
                    JelloText.t("ai.build.idea.1", "Show my ping in a corner"),
                    JelloText.t("ai.build.idea.2", "Eat when my health is low"),
                    JelloText.t("ai.build.idea.3", "Tell me when a player comes near")};
            float iy = top + 109.0F;
            for (int i = 0; i < ideas.length; i++) {
                float w = ui.textWidth(AiLook.light(), ideas[i], 14.0F) + 22.0F;
                Object id = AiKit.part(this, "idea" + i);
                Ui6Input.State st = ui.input.widget(id, cx - w * 0.5F, iy, w, 30.0F, true);
                if (st.hovered()) {
                    ui.cursor(com.mojang.blaze3d.platform.cursor.CursorTypes.POINTING_HAND);
                }
                int bg = st.hovered() ? Ui6Color.darken(AiLook.field(), 0.04F) : AiLook.field();
                c.roundRect(cx - w * 0.5F, iy, w, 30.0F, 15.0F, bg);
                ui.textMiddle(AiLook.light(), ideas[i], cx, iy + 15.0F, 14.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
                if (st.clicked()) {
                    this.composer.setText(ideas[i]);
                    this.focusNext = true;
                }
                iy += 38.0F;
            }
        }
        c.pop();
    }

    /** The request bubble, Jello AI's answer, the seven steps, and how it ended. */
    private void conversation(Ui6Context ui, float x, float y, BuildView v, long now) {
        Ui6Canvas c = ui.canvas();
        long sentAt = this.session.sentAt();
        // The bubble: the player's words, with the words Jello AI picked out lit up while it understands.
        List<String> lines = c.wrap(AiLook.ui(), this.session.request(), 16.0F, 438.0F, 3);
        float widest = 0.0F;
        for (String line : lines) {
            widest = Math.max(widest, ui.textWidth(AiLook.ui(), line, 16.0F));
        }
        float bw = widest + 32.0F;
        float bh = lines.size() * 23.0F + 24.0F;

        // The steps' heights: a detail may wrap to a second line, which opens as the detail comes in. When the steps
        // would run into the ending, the whole conversation moves up, as far as the bubble can under the heading; past
        // that, the steps close up a little. The type keeps its size.
        BuildRun.Step[] steps = BuildRun.Step.values();
        List<List<String>> details = new ArrayList<>(steps.length);
        float[] heights = new float[steps.length];
        float rows = 0.0F;
        for (int i = 0; i < steps.length; i++) {
            String detail = v.detail(steps[i]);
            List<String> wrapped = detail.isEmpty() ? List.of() : c.wrap(AiLook.light(), detail, 13.5F, 440.0F, 2);
            details.add(wrapped);
            float open = wrapped.size() > 1 ? OUT.at(progress(now, plus(v.detailAt(steps[i]), 0.12F), 0.4F)) : 0.0F;
            heights[i] = STEP_H + DETAIL_LINE * open;
            rows += heights[i];
        }
        float over = y + 136.0F + bh + 18.0F + 66.0F + rows + 10.0F - (y + 636.0F);
        float raise = Math.min(Math.max(0.0F, over), MAX_LIFT);
        float squeeze = Math.min(8.0F, Math.max(0.0F, over - raise) / steps.length);

        float bx = x + CHAT_W - 28.0F - bw;
        float by = y + 136.0F - raise;
        long bubbleAt = plus(sentAt, 0.05F);
        c.push();
        c.opacity(progress(now, bubbleAt, 0.3F));
        c.translate(0.0F, tween(now, bubbleAt, 0.6F, 22.0F, 0.0F, SPRING));
        c.scaleAbout(tween(now, bubbleAt, 0.6F, 0.94F, 1.0F, SPRING), bx + bw, by + bh);
        c.shadow(bx, by, bw, bh, 20.0F, new ShadowStyle(0.0F, 6.0F, 16.0F, 0.0F, AiLook.accent(0.25F)));
        c.roundRect(bx, by, bw, bh, 20.0F, AiLook.accent());
        c.roundRect(bx + bw - 20.0F, by + bh - 20.0F, 20.0F, 20.0F, 6.0F, AiLook.accent());
        ModulePlan plan = v.plan;
        if (plan != null) {
            long fade = plus(v.activeAt(BuildRun.Step.HOOKS), 0.2F);
            for (int w = 0; w < plan.words().size(); w++) {
                long in = plus(v.planAt, 0.05F + w * 0.32F);
                float h = progress(now, in, 0.35F) * (1.0F - progress(now, fade, 0.6F));
                if (h <= 0.0F) {
                    continue;
                }
                String word = plan.words().get(w).toLowerCase(Locale.ROOT);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i);
                    int at = line.toLowerCase(Locale.ROOT).indexOf(word);
                    if (at < 0) {
                        continue;
                    }
                    float hx = bx + 16.0F + ui.textWidth(AiLook.ui(), line.substring(0, at), 16.0F);
                    float hw = ui.textWidth(AiLook.ui(), line.substring(at, at + word.length()), 16.0F);
                    c.roundRect(hx - 3.0F, by + 12.0F + i * 23.0F, hw + 6.0F, 23.0F, 5.0F, Ui6Color.withAlpha(0xFFFFFFFF, 0.30F * h));
                    break;
                }
            }
        }
        for (int i = 0; i < lines.size(); i++) {
            ui.textMiddle(AiLook.ui(), lines.get(i), bx + 16.0F, by + 12.0F + i * 23.0F + 11.5F, 16.0F, 0xFFFFFFFF);
        }
        c.pop();

        // "✦ Jello AI" and its one-line answer, typed.
        float head = by + bh + 18.0F;
        long headAt = plus(sentAt, 0.65F);
        float ha = progress(now, headAt, 0.4F);
        c.push();
        c.opacity(ha);
        float lift = 6.0F * (1.0F - OUT.at(ha));
        TellIcons.spark(c, x + 42.0F, head + 10.0F + lift, 9.2F, AiLook.accent());
        ui.textMiddle(AiLook.medium(), JelloText.t("ai.build.chat.jello", "Jello AI"), x + 60.0F, head + 10.0F + lift, 15.0F, AiLook.ink());
        c.pop();
        String intro = this.session.change()
                ? JelloText.t("ai.build.chat.introChange", "On it. I'll change it, check it and test it again.")
                : JelloText.t("ai.build.chat.intro", "On it. I'll build it, check it and test it first.");
        typed(ui, intro, x + 32.0F, head + 37.0F, 15.0F, AiLook.ink(), now, plus(sentAt, 0.85F), 55.0F);

        float rowTop = head + 66.0F;
        for (int i = 0; i < steps.length; i++) {
            float h = heights[i] - squeeze;
            this.stepRow(ui, x, rowTop, h, steps[i], details.get(i), i < steps.length - 1, v, now,
                    plus(sentAt, 1.55F + i * 0.07F));
            rowTop += h;
        }

        // How it ended, and what it cost.
        float endTop = Math.max(rowTop + 10.0F, Math.min(rowTop + 14.0F, y + 636.0F));
        String ending = this.ending(v);
        long endAt = v.outcome == BuildRun.Outcome.READY ? plus(v.endAt(BuildRun.Step.READY), 0.6F) : plus(v.endedAt, 0.3F);
        if (ending != null && after(now, endAt)) {
            int shown = (int) Math.min(ending.length(), Math.floor((now - endAt) / 1000.0 * 60.0));
            float h = AiKit.para(ui, ending.substring(0, shown), x + 32.0F, endTop, 480.0F, 15.0F, 21.0F, AiLook.ink(),
                    Ui6Canvas.Align.LEFT, 2, AiLook.light());
            float costA = progress(now, plus(endAt, ending.length() / 60.0F), 0.4F);
            if (v.requests > 0 && costA > 0.0F) {
                float costTop = Math.min(endTop + Math.max(h, 21.0F) + 8.0F, y + 670.0F);
                ui.textMiddle(AiLook.light(), this.cost(v), x + 32.0F, costTop + 7.8F, 13.0F, Ui6Color.mulAlpha(AiLook.muted(), costA));
            }
        }
    }

    /** Lines typed out one after another at {@code cps} from {@code from}, {@code lineH} apart, with a caret while it types. */
    private static void typed(Ui6Context ui, List<String> lines, float x, float cy, float lineH, float size, int color, long now,
                              long from, float cps) {
        if (!after(now, from)) {
            return;
        }
        int left = (int) Math.floor((now - from) / 1000.0 * cps);
        for (int i = 0; i < lines.size() && left > 0; i++) {
            String text = lines.get(i);
            int n = Math.min(text.length(), left);
            left -= n;
            float w = ui.textMiddle(AiLook.light(), text.substring(0, n), x, cy + i * lineH, size, color);
            if (n < text.length()) {
                ui.canvas().rect(x + w + 1.0F, cy + i * lineH - size * 0.55F, 2.0F, size * 1.05F, AiLook.accent());
            }
        }
    }

    /** Text typed out at {@code cps} from {@code from}, with a caret while it types. */
    private static void typed(Ui6Context ui, String text, float x, float cy, float size, int color, long now, long from, float cps) {
        if (!after(now, from)) {
            return;
        }
        int n = (int) Math.min(text.length(), Math.floor((now - from) / 1000.0 * cps));
        float w = ui.textMiddle(AiLook.light(), text.substring(0, n), x, cy, size, color);
        if (n < text.length()) {
            ui.canvas().rect(x + w + 1.0F, cy - size * 0.55F, 2.0F, size * 1.05F, AiLook.accent());
        }
    }

    /**
     * One step, {@code h} tall: its icon (waiting, working, done, failed, short or locked), its name, and the detail
     * under it on one or two lines ({@code detail}, already wrapped; the second ends in "…" when it runs on).
     */
    private void stepRow(Ui6Context ui, float x, float top, float h, BuildRun.Step step, List<String> detail, boolean line,
                         BuildView v, long now, long appearAt) {
        Ui6Canvas c = ui.canvas();
        BuildRun.Status status = v.status(step);
        long activeAt = v.activeAt(step);
        long endAt = v.endAt(step);
        float appear = progress(now, appearAt, 0.4F) * 0.42F;
        float a = status == BuildRun.Status.PENDING ? appear : Math.max(appear, 0.42F + 0.58F * progress(now, activeAt, 0.3F));
        if (a <= 0.0F) {
            return;
        }
        float ty = top + tween(now, appearAt, 0.5F, 8.0F, 0.0F, OUT5);
        c.push();
        c.opacity(a);
        float icx = x + 43.0F;
        float icy = ty + 11.0F;
        if (line) {
            float lineH = h - 26.0F;
            c.roundRect(x + 42.0F, ty + 26.0F, 2.0F, lineH, 1.0F, AiLook.track());
            if (status == BuildRun.Status.DONE) {
                float f = OUT.at(progress(now, plus(endAt, 0.05F), 0.35F));
                c.roundRect(x + 42.0F, ty + 26.0F, 2.0F, lineH * f, 1.0F, AiLook.success());
            }
        }
        switch (status) {
            case PENDING -> c.ring(icx, icy, 11.0F, 2.0F, 0xFFD3D7DE);
            case ACTIVE -> {
                c.ring(icx, icy, 10.0F, 2.0F, AiLook.track());
                c.arc(icx, icy, 10.2F, 2.4F, (now % 100000L) * 0.42F % 360.0F, 96.0F, AiLook.accent());
            }
            default -> {
                float k = tween(now, endAt, 0.55F, 0.4F, 1.0F, SPRING);
                c.push();
                c.opacity(progress(now, endAt, 0.2F));
                c.scaleAbout(k, icx, icy);
                switch (status) {
                    case DONE -> {
                        c.circle(icx, icy, 11.0F, AiLook.success());
                        BuildStage.checkMark(c, icx, icy, 9.0F, 0xFFFFFFFF);
                    }
                    case SHORT -> {
                        c.circle(icx, icy, 11.0F, AiLook.warning());
                        c.roundRect(icx - 1.0F, icy - 6.0F, 2.0F, 8.0F, 1.0F, 0xFFFFFFFF);
                        c.circle(icx, icy + 5.0F, 1.3F, 0xFFFFFFFF);
                    }
                    case LOCKED -> {
                        c.circle(icx, icy, 11.0F, AiLook.danger());
                        AiIcon.LOCK.drawCentered(c, icx, icy, 13.0F, 0xFFFFFFFF);
                    }
                    default -> {
                        c.circle(icx, icy, 11.0F, AiLook.danger());
                        c.line(icx - 3.5F, icy - 3.5F, icx + 3.5F, icy + 3.5F, 1.8F, 0xFFFFFFFF);
                        c.line(icx + 3.5F, icy - 3.5F, icx - 3.5F, icy + 3.5F, 1.8F, 0xFFFFFFFF);
                    }
                }
                c.pop();
            }
        }
        ui.textMiddle(AiLook.medium(), stepName(step), x + 68.0F, ty + 11.0F, 16.0F, AiLook.ink());
        if (!detail.isEmpty()) {
            long at = plus(v.detailAt(step), 0.12F);
            int ink = switch (status) {
                case FAILED, LOCKED -> AiLook.danger();
                case SHORT -> AiLook.warnInk();
                default -> AiLook.muted();
            };
            if (step == BuildRun.Step.CHECK && status == BuildRun.Status.DONE) {
                typed(ui, detail, x + 68.0F, ty + 32.0F, DETAIL_LINE, 13.5F, ink, now, plus(v.detailAt(step), 0.0F), 40.0F);
            } else {
                float da = progress(now, at, 0.4F);
                for (int i = 0; i < detail.size(); i++) {
                    ui.textMiddle(AiLook.light(), detail.get(i), x + 68.0F, ty + 32.0F + i * DETAIL_LINE + 4.0F * (1.0F - OUT.at(da)),
                            13.5F, Ui6Color.mulAlpha(ink, da));
                }
            }
        }
        c.pop();
    }

    static String stepName(BuildRun.Step step) {
        return switch (step) {
            case UNDERSTAND -> JelloText.t("ai.build.step.understand", "Understanding your idea");
            case HOOKS -> JelloText.t("ai.build.step.hooks", "Choosing Jello hooks");
            case RULES -> JelloText.t("ai.build.step.rules", "Adding the rules");
            case WRITE -> JelloText.t("ai.build.step.write", "Writing the script");
            case CHECK -> JelloText.t("ai.build.step.check", "Checking safety");
            case TEST -> JelloText.t("ai.build.step.test", "Testing in a sandbox");
            case READY -> JelloText.t("ai.build.step.readyName", "Ready");
        };
    }

    /** Jello AI's last words: ready, or why it stopped and that nothing was installed. */
    private @Nullable String ending(BuildView v) {
        if (v.outcome == null) {
            return null;
        }
        String name = v.installed != null ? v.installed.name() : v.plan != null ? v.plan.name() : "";
        return switch (v.outcome) {
            case READY -> this.session.on()
                    ? JelloText.t("ai.build.final.on", "{0} is on. Tell me if you want to change anything.", name)
                    : JelloText.t("ai.build.final.ready", "{0} is ready. Switch it on, or tell me what to change.", name);
            case CANT_BUILD -> JelloText.t("ai.build.final.cantBuild", "One part isn't possible yet: {0}. Nothing was installed.",
                    v.plan != null && v.plan.missing() != null ? trimStop(v.plan.missing().reason()) : "");
            case NOT_ALLOWED -> JelloText.t("ai.build.final.notAllowed", "This server's rules don't allow it: {0}. Nothing was installed.",
                    v.check != null && v.check.notAllowed() != null ? trimStop(v.check.notAllowed()) : "");
            case MODEL_FAILED -> JelloText.t("ai.build.final.modelFailed", "{0}. Nothing was installed; send it again to retry.",
                    v.failure != null ? trimStop(v.failure.title()) : "");
            case CHECK_FAILED -> JelloText.t("ai.build.final.checkFailed",
                    "The script still had problems after {0} tries. Nothing was installed.", Math.max(1, v.attempt));
            case NOT_SAVED -> JelloText.t("ai.build.final.notSaved", "Jello couldn't save the module. Nothing was switched on.");
        };
    }

    private static String trimStop(String text) {
        String t = text.strip();
        while (t.endsWith(".")) {
            t = t.substring(0, t.length() - 1);
        }
        return t;
    }

    /** "2 requests · about 0.6 ¢", in Tell Jello's money format (free on Ollama, "cost unknown" without prices). */
    private String cost(BuildView v) {
        String requests = v.requests == 1 ? JelloText.t("ai.build.cost.one", "1 request")
                : JelloText.t("ai.build.cost.many", "{0} requests", v.requests);
        String money;
        if (TellJello.get().provider() == TellProvider.OLLAMA) {
            money = JelloText.t("ai.tell.cost.free", "free");
        } else if (!v.spentKnown) {
            money = JelloText.t("ai.tell.cost.unknown", "cost unknown");
        } else {
            money = JelloText.t("ai.tell.cost.about", "about {0}", TellLines.money(v.spent));
        }
        return requests + " · " + money;
    }

    /** The grey box at the bottom of the chat, and its send button. */
    private void composer(Ui6Context ui, float x, float y, TellLines.@Nullable Line blocked) {
        Ui6Canvas c = ui.canvas();
        float bx = x + 24.0F;
        float by = y + 694.0F;
        float bw = CHAT_W - 48.0F;
        float bh = 70.0F;
        boolean focused = this.composerId.equals(ui.input.focus());
        if (this.focusNext) {
            ui.input.focus(this.composerId);
            this.focusNext = false;
        }
        c.roundRect(bx, by, bw, bh, 16.0F, AiLook.field());
        if (focused) {
            c.roundRect(bx - 1.0F, by - 1.0F, bw + 2.0F, bh + 2.0F, 17.0F, 0, 2.0F, AiLook.accent(0.5F));
        }
        Ui6TextField.Bare look = new Ui6TextField.Bare(AiLook.light(), 15.0F, AiLook.ink(), AiLook.faint(), AiLook.accent(),
                AiLook.accent(0.25F));
        float tx = bx + 18.0F;
        float tw = bw - 18.0F - 66.0F;
        Ui6TextField.bareInput(ui, this.composerId, this.composer, tx, by, tw, bh, look);
        String placeholder = this.changing
                ? JelloText.t("ai.build.composer.change", "Tell Jello AI what to change…")
                : JelloText.t("ai.build.composer.placeholder", "Describe a module, or a change…");
        Ui6TextField.bareDraw(ui, this.composerId, this.composer, tx, by, tw, bh, placeholder, look);

        boolean can = blocked == null && !this.session.building() && !this.composer.text().isBlank();
        float sx = bx + bw - 14.0F - 38.0F;
        float sy = by + 16.0F;
        Ui6Input.State st = can ? ui.input.widget(AiKit.part(this, "send"), sx, sy, 38.0F, 38.0F, false) : null;
        if (st != null && st.hovered()) {
            ui.cursor(com.mojang.blaze3d.platform.cursor.CursorTypes.POINTING_HAND);
        }
        int fill = can ? (st != null && st.hovered() ? Ui6Color.darken(AiLook.accent(), 0.08F) : AiLook.accent()) : AiLook.faint();
        if (can) {
            c.shadow(sx, sy, 38.0F, 38.0F, 19.0F, AiLook.accentGlow());
        }
        c.circle(sx + 19.0F, sy + 19.0F, 19.0F, fill);
        c.line(sx + 19.0F, sy + 24.0F, sx + 19.0F, sy + 14.0F, 2.0F, 0xFFFFFFFF);
        c.polyline(new float[]{sx + 14.5F, sy + 18.5F, sx + 19.0F, sy + 14.0F, sx + 23.5F, sy + 18.5F}, 2.0F, 0.0F, 0.0F, 0xFFFFFFFF);
        if (can && (this.composer.submitted() || st != null && st.clicked())) {
            this.send(this.composer.text());
        }
    }

    @Override
    public void onClose() {
        if (this.showScript) {
            this.showScript = false;
            return;
        }
        super.onClose();
    }
}
