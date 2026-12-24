package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.ai.tell.build.BuildRun;
import com.mentalfrostbyte.jello.ai.tell.build.BuildSession;
import com.mentalfrostbyte.jello.ai.tell.build.BuildView;
import com.mentalfrostbyte.jello.ai.tell.build.ModuleEngine;
import com.mentalfrostbyte.jello.ai.tell.build.ModuleEngines;
import com.mentalfrostbyte.jello.ai.tell.build.ModulePlan;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.ui.ServerRulesScreen;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toast;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toasts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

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
 * going; opening it again shows it. A build that stops says why and what to do next, and a request typed before a model
 * is set up waits in the chat (board mb02).
 */
public final class BuildScreen extends AiScreen {
    private static final float CARD_W = 1400.0F;
    private static final float CARD_H = 780.0F;
    private static final float CHAT_W = 540.0F;
    /** Where the chat's lines start and how wide they are. */
    private static final float TEXT_X = 32.0F;
    private static final float TEXT_W = 480.0F;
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
    private final Object pageEsc = new Object();
    private final Ui6TextModel composer = new Ui6TextModel().maxLength(400);
    private final long openedAt = SigmaClock.millis();
    /** The chat's lines this frame, {@code top, bottom, right edge}: the stage's labels keep off them. */
    private final List<float[]> lines = new ArrayList<>();
    private long waitingAt = this.openedAt;
    private boolean focusNext = true;
    private boolean showScript;
    /** "What was sent" while it is open. */
    private @Nullable BuildSent sent;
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

    /**
     * Opens it from a Click GUI category's "+", for a new module that goes in {@code category}. A build still running is
     * shown instead; words waiting for a model go on waiting. Closing it opens the Click GUI afresh, with the new module
     * in its list.
     */
    static void openIn(String category) {
        BuildSession last = current;
        boolean running = last != null && last.building();
        String waiting = last == null ? null : last.waiting();
        if (!running) {
            forget();
        }
        BuildScreen screen = new BuildScreen(new ClickGuiHolder(Component.literal("Click GUI")));
        if (!running) {
            screen.session.category(category);
            if (waiting != null) {
                screen.session.hold(waiting);
            }
        }
        Minecraft.getInstance().gui.setScreen(screen);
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

    /** The capture harness pressing "Set up". */
    void devSetUp() {
        this.need(TellLines.Action.SET_UP);
    }

    /** Sends the player's words, or keeps them waiting in the chat while no model can take them. */
    private boolean send(String text) {
        return this.start(text, () -> this.session.send(text));
    }

    private boolean start(@Nullable String text, BooleanSupplier build) {
        if (text == null || text.isBlank() || this.session.building()) {
            return false;
        }
        if (TellLines.state(TellJello.get()) != null) {
            this.session.hold(text);
            this.waitingAt = SigmaClock.millis();
        } else if (!build.getAsBoolean()) {
            return false;
        }
        this.composer.setText("");
        this.closePage();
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
        // A request waiting for a model has an empty stage, whatever was built before it.
        BuildView staged = this.session.waiting() == null ? v : BuildView.at(List.of(), new long[0], now);
        BuildStage.Action action = this.stage.draw(ui, x + CHAT_W, y, staged, now, this.session, this.showScript, this.sent, this.lines);
        this.act(action, v);
        if (this.showScript || this.sent != null) {
            ui.input.escapable(this.pageEsc);
            if (ui.input.escaped(this.pageEsc)) {
                this.closePage();
            }
        }
        AiKit.footerKeys(ui, x, this.oy + 994.0F, "Enter", JelloText.t("ai.build.key.send", "Send"), "Esc",
                JelloText.t("ai.build.key.close", "Close"));
    }

    /** No model to write with yet: no key, no model picked, or Tell Jello off with neither. */
    private static boolean noModel() {
        TellJello tell = TellJello.get();
        if (tell.provider() == com.mentalfrostbyte.jello.ai.tell.TellProvider.BUILT_IN) {
            return true;
        }
        return switch (tell.state()) {
            case NO_KEY, NOT_SET_UP -> true;
            case OFF -> tell.provider().needsKey() && !tell.hasKey() || tell.settings().modelId().isBlank();
            default -> false;
        };
    }

    /** "✦ Jello AI · Opus 5.5" on the world, right-aligned. */
    private void engineLabel(Ui6Context ui, float right, float cy) {
        String text = JelloText.t("ai.build.engine", "Jello AI · {0}",
                noModel() ? JelloText.t("ai.build.engine.noModel", "No model yet") : TellJello.get().modelName());
        float w = ui.textMiddle(AiLook.light(), text, right, cy, 20.0F, AiLook.onWorld(0.82F), Ui6Canvas.Align.RIGHT);
        TellIcons.spark(ui.canvas(), right - w - 18.0F, cy, 9.0F, 0xFFFFFFFF);
    }

    private void act(BuildStage.Action action, BuildView v) {
        switch (action) {
            case SHOW_SCRIPT -> {
                this.sent = null;
                this.showScript = true;
            }
            case SHOW_SENT -> {
                if (!v.sent.isEmpty()) {
                    this.showScript = false;
                    this.sent = new BuildSent(v, TellJello.get().keyHider());
                }
            }
            case DONE -> this.closePage();
            case COPY -> {
                String script = this.session.script();
                if (script != null) {
                    Minecraft.getInstance().keyboardHandler.setClipboard(script);
                    copiedToast(JelloText.t("ai.build.toast.copied", "Script copied"), script);
                }
            }
            case COPY_SENT -> {
                if (this.sent != null) {
                    String text = this.sent.copied();
                    Minecraft.getInstance().keyboardHandler.setClipboard(text);
                    copiedToast(BuildSent.title(), text);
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
            case TRY_AGAIN -> this.start(this.session.request(), this.session::retry);
            case BUILD_REST -> this.start(this.session.rest(), this.session::buildRest);
            case KEEP_OFF -> this.keepOff(v);
            case SEE_RULES -> Minecraft.getInstance().gui.setScreen(ServerRulesScreen.here(this));
            case NONE -> {
            }
        }
    }

    /** Closes Show script or What was sent: back to the card, or to what the build ended with. */
    private void closePage() {
        this.showScript = false;
        this.sent = null;
    }

    private static void copiedToast(String title, String text) {
        Ui6Toasts.show(new Ui6Toast(title)
                .body(JelloText.t("ai.build.toast.copiedLines", "{0} lines on your clipboard", text.split("\n", -1).length))
                .art((ui, r) -> {
                    ui.canvas().roundRect(r.x(), r.y(), r.w(), r.h(), r.w() * 0.25F, AiLook.successSoft());
                    BuildKit.tick(ui.canvas(), r.x() + r.w() * 0.5F, r.y() + r.h() * 0.5F, r.w() * 0.275F);
                })
                .atBottom());
    }

    /** The capture harness's Copy: only the toast, so a run never replaces what's on the computer's clipboard. */
    void devCopied() {
        String script = this.session.script();
        if (this.sent != null) {
            copiedToast(BuildSent.title(), this.sent.copied());
        } else if (script != null) {
            copiedToast(JelloText.t("ai.build.toast.copied", "Script copied"), script);
        }
    }

    /** Saves the module this server's rules keep off, says where it can run, and closes. */
    private void keepOff(BuildView v) {
        try {
            ModuleEngine.Installed kept = this.session.keepOff();
            if (kept != null) {
                Ui6Toasts.show(new Ui6Toast(JelloText.t("ai.build.toast.kept", "{0} is saved, off", kept.name()))
                        .body(v.check != null && v.check.blocked() != null ? v.check.blocked().elsewhere() : "")
                        .art((ui, r) -> BuildStage.tileIcon(ui.canvas(), r.x(), r.y(), r.w(), false))
                        .atBottom());
                this.onClose();
            }
        } catch (ModuleEngine.EngineException e) {
            Ui6Toasts.show(new Ui6Toast(JelloText.t("ai.build.stop.notSaved", "Jello couldn't save the module")).body(e.getMessage())
                    .atBottom());
        }
    }

    /** What a line's button does; the setup sheet opens over the Hub, so closing it comes back here. */
    private void need(TellLines.Action action) {
        if (action == TellLines.Action.SET_UP || action == TellLines.Action.TURN_ON) {
            Screen back = this.parent;
            TellFirstUse.open(() -> open(back, null));
        } else {
            TellUi.act(action);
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
        this.lines.clear();
        String waiting = this.session.waiting();
        if (waiting != null) {
            this.waitingState(ui, x, y, now, waiting, blocked);
        } else if (!this.session.started()) {
            this.emptyState(ui, x, y, now, blocked);
        } else {
            this.conversation(ui, x, y, v, now);
        }
        boolean can = !this.session.building() && engine == null
                && (!this.composer.text().isBlank() || waiting != null && blocked == null);
        if (this.composer(ui, x, y, can)) {
            this.send(this.composer.text().isBlank() && waiting != null ? waiting : this.composer.text());
        }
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
                    this.need(blocked.action());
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

    /**
     * A request that can't go out yet: the bubble, what Jello AI needs, and a card that sets it up (board mb02, frame 3).
     * Once nothing is in the way, Enter sends it.
     */
    private void waitingState(Ui6Context ui, float x, float y, long now, String request, TellLines.@Nullable Line blocked) {
        Ui6Canvas c = ui.canvas();
        float a = progress(now, this.waitingAt, 0.4F);
        c.push();
        c.opacity(a);
        c.translate(0.0F, 10.0F * (1.0F - OUT.at(a)));
        List<String> words = c.wrap(AiLook.ui(), request, 16.0F, 438.0F, 3);
        float bh = words.size() * 23.0F + 24.0F;
        float bw = bubbleWidth(ui, words);
        float bx = x + CHAT_W - 28.0F - bw;
        bubble(c, bx, y + 136.0F, bw, bh);
        for (int i = 0; i < words.size(); i++) {
            ui.textMiddle(AiLook.ui(), words.get(i), bx + 16.0F, y + 148.0F + i * 23.0F + 11.5F, 16.0F, 0xFFFFFFFF);
        }
        float head = Math.max(y + 136.0F + bh + 18.0F, y + 224.0F);
        TellIcons.spark(c, x + 42.0F, head + 10.0F, 9.2F, AiLook.accent());
        ui.textMiddle(AiLook.medium(), JelloText.t("ai.build.chat.jello", "Jello AI"), x + 60.0F, head + 10.0F, 15.0F, AiLook.ink());
        boolean none = noModel();
        String says = blocked == null ? JelloText.t("ai.build.need.ready", "Jello AI is ready. Press Enter to build it.")
                : none ? JelloText.t("ai.build.need.model",
                        "Jello AI needs a model to write modules. It uses the one you set up for Tell Jello: Anthropic or OpenAI with your key, or Ollama on this computer.")
                : JelloText.t("ai.build.need.other", "Jello AI can't write modules right now.");
        float textH = AiKit.para(ui, says, x + TEXT_X, head + 26.0F, TEXT_W, 15.0F, 22.0F, AiLook.ink(), Ui6Canvas.Align.LEFT, 4);
        if (blocked != null) {
            float top = Math.max(y + 340.0F, head + 26.0F + textH + 30.0F);
            float w = 476.0F;
            String title = none ? JelloText.t("ai.build.need.setUp", "Set up a model") : blocked.title();
            String tip = none ? JelloText.t("ai.build.need.key",
                    "Your key stays on this computer and is sent only to the service you pick. Nothing was sent.") : blocked.detail();
            List<String> titles = c.wrap(AiLook.medium(), title, 16.0F, w - 84.0F, 2);
            float tipTop = 40.0F + 20.0F * (titles.size() - 1);
            float tipH = tip.isEmpty() ? 0.0F : AiKit.paraHeight(ui, tip, w - 84.0F, 13.0F, 19.0F, 4, AiLook.light());
            float buttonTop = tipTop + tipH + 20.0F;
            float h = buttonTop + BuildKit.BUTTON_H + 22.0F;
            c.shadow(x + TEXT_X, top, w, h, 16.0F, new ShadowStyle(0.0F, 2.0F, 8.0F, 0.0F, 0x0F001630));
            c.roundRect(x + TEXT_X, top, w, h, 16.0F, 0xFFFFFFFF, 1.0F, 0x14000000);
            c.roundRect(x + 50.0F, top + 18.0F, 36.0F, 36.0F, 10.0F, AiLook.accentSoft());
            if (none) {
                BuildKit.keyIcon(c, x + 60.0F, top + 28.0F, AiLook.accent());
            } else {
                TellIcons.draw(c, blocked.icon(), x + 59.0F, top + 27.0F, 18.0F, AiLook.accent());
            }
            for (int i = 0; i < titles.size(); i++) {
                ui.textMiddle(AiLook.medium(), titles.get(i), x + 98.0F, top + 28.0F + i * 20.0F, 16.0F, AiLook.ink());
            }
            if (!tip.isEmpty()) {
                AiKit.para(ui, tip, x + 98.0F, top + tipTop, w - 84.0F, 13.0F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4);
            }
            TellLines.Action action = none ? TellLines.Action.SET_UP : blocked.action();
            BuildKit.Row buttons = new BuildKit.Row(ui, x + 98.0F, top + buttonTop, a > 0.6F);
            if (action != TellLines.Action.NONE && buttons.button(AiKit.part(this, "need"), AiKit.Btn.PRI,
                    none ? JelloText.t("ai.build.need.setUpButton", "Set up") : action.label())) {
                this.need(action);
            }
            if (buttons.button(AiKit.part(this, "needNotNow"), AiKit.Btn.GHOST, JelloText.t("ai.build.card.notNow", "Not now"))) {
                this.onClose();
            }
            AiKit.para(ui, none ? JelloText.t("ai.build.need.waits",
                            "What you typed waits here. Once a model is set up, press Enter to build it.")
                            : JelloText.t("ai.build.need.waitsOther", "What you typed waits here. After that, press Enter to build it."),
                    x + TEXT_X, top + h + 20.0F, TEXT_W, 13.0F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2);
        }
        c.pop();
    }

    private static float bubbleWidth(Ui6Context ui, List<String> words) {
        float widest = 0.0F;
        for (String line : words) {
            widest = Math.max(widest, ui.textWidth(AiLook.ui(), line, 16.0F));
        }
        return widest + 32.0F;
    }

    /** The player's bubble: blue, its lower right corner tighter. */
    private static void bubble(Ui6Canvas c, float x, float y, float w, float h) {
        c.shadow(x, y, w, h, 20.0F, new ShadowStyle(0.0F, 6.0F, 16.0F, 0.0F, AiLook.accent(0.25F)));
        c.roundRect(x, y, w, h, 20.0F, AiLook.accent());
        c.roundRect(x + w - 20.0F, y + h - 20.0F, 20.0F, 20.0F, 6.0F, AiLook.accent());
    }

    /** The request bubble, Jello AI's answer, the seven steps, and how it ended. */
    private void conversation(Ui6Context ui, float x, float y, BuildView v, long now) {
        Ui6Canvas c = ui.canvas();
        long sentAt = this.session.sentAt();
        // The bubble: the player's words, with the words Jello AI picked out lit up while it understands.
        List<String> lines = c.wrap(AiLook.ui(), this.session.request(), 16.0F, 438.0F, 3);
        float bw = bubbleWidth(ui, lines);
        float bh = BuildRoom.bubbleHeight(lines.size());

        // The steps' heights: a detail may wrap to a second line, which opens as the detail comes in. The last words take
        // two rows with a long module name, and make room for the second as they start (BuildRoom).
        BuildRun.Step[] steps = BuildRun.Step.values();
        long endAt = v.outcome == BuildRun.Outcome.READY ? plus(v.endAt(BuildRun.Step.READY), 0.6F) : plus(v.endedAt, 0.3F);
        int readyRows = readyRows(ui, v);
        int seconds = BuildRoom.secondLines(lines.size(), readyRows);
        List<List<String>> details = new ArrayList<>(steps.length);
        float[] heights = new float[steps.length];
        float rows = 0.0F;
        for (int i = 0; i < steps.length; i++) {
            String detail = v.detail(steps[i]);
            List<String> wrapped = detail.isEmpty() ? List.of() : c.wrap(AiLook.light(), detail, 13.5F, 440.0F, seconds > 0 ? 2 : 1);
            seconds -= wrapped.size() > 1 ? 1 : 0;
            details.add(wrapped);
            float open = wrapped.size() > 1 ? OUT.at(progress(now, plus(v.detailAt(steps[i]), 0.12F), 0.4F)) : 0.0F;
            heights[i] = BuildRoom.STEP_H + BuildRoom.DETAIL_LINE * open;
            rows += heights[i];
        }
        float second = v.outcome == BuildRun.Outcome.READY && readyRows > 1 ? OUT.at(progress(now, endAt, 0.4F)) : 0.0F;
        float headTop = BuildRoom.headTop(lines.size());
        BuildRoom.Places places = BuildRoom.places(headTop, rows, 1.0F + second);

        float bx = x + CHAT_W - 28.0F - bw;
        float by = y + 136.0F - places.raise();
        long bubbleAt = plus(sentAt, 0.05F);
        c.push();
        c.opacity(progress(now, bubbleAt, 0.3F));
        c.translate(0.0F, tween(now, bubbleAt, 0.6F, 22.0F, 0.0F, SPRING));
        c.scaleAbout(tween(now, bubbleAt, 0.6F, 0.94F, 1.0F, SPRING), bx + bw, by + bh);
        bubble(c, bx, by, bw, bh);
        this.lines.add(new float[]{by, by + bh, bx + bw});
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
        float head = y + headTop - places.raise();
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
        this.lines.add(new float[]{head, head + 47.0F, x + TEXT_X + ui.textWidth(AiLook.light(), intro, 15.0F)});

        float rowTop = y + places.stepTop();
        for (int i = 0; i < steps.length; i++) {
            float h = heights[i] - places.squeeze();
            this.stepRow(ui, x, rowTop, h, steps[i], details.get(i), i < steps.length - 1, v, now,
                    plus(sentAt, 1.55F + i * 0.07F));
            rowTop += h;
        }

        // How it ended, and what it cost; a build that stopped says what to do next instead.
        String ending = this.ending(v);
        boolean stopped = v.failed();
        float lineH = stopped ? 22.0F : 21.0F;
        float endTop = y + places.endTop();
        List<String> said = stopped && ending != null ? c.wrap(AiLook.light(), ending, 15.0F, TEXT_W, 3) : List.of();
        List<Next> next = stopped ? this.next(v) : List.of();
        float dotW = ui.textWidth(AiLook.light(), " · ", 15.0F);
        List<float[]> links = List.of();
        if (!said.isEmpty()) {
            float[] widths = new float[next.size()];
            for (int i = 0; i < widths.length; i++) {
                widths[i] = ui.textWidth(AiLook.ui(), next.get(i).label(), 15.0F);
            }
            links = BuildKit.flow(ui.textWidth(AiLook.light(), said.get(said.size() - 1) + " ", 15.0F), widths, dotW, TEXT_W);
        }
        if (!said.isEmpty() && details.get(steps.length - 1).isEmpty()) {
            // The last step has no second line: the words go where it would be, and up to four lines still fit.
            int under = links.isEmpty() ? 0 : (int) links.get(links.size() - 1)[1];
            endTop = Math.min(rowTop - 6.0F, y + 688.0F - (said.size() + under) * lineH);
        }
        if (ending != null && after(now, endAt)) {
            int shown = (int) Math.min(ending.length(), Math.floor((now - endAt) / 1000.0 * 60.0));
            float h = 0.0F;
            if (stopped) {
                int left = shown;
                for (int i = 0; i < said.size() && left > 0; i++) {
                    String line = said.get(i);
                    ui.textMiddle(AiLook.light(), line.substring(0, Math.min(line.length(), left)), x + TEXT_X,
                            endTop + lineH * (i + 0.5F), 15.0F, AiLook.ink());
                    left -= line.length() + 1;
                }
            } else {
                h = AiKit.para(ui, ending.substring(0, shown), x + TEXT_X, endTop, TEXT_W, 15.0F, lineH, AiLook.ink(),
                        Ui6Canvas.Align.LEFT, 2, AiLook.light());
            }
            float after = progress(now, plus(endAt, ending.length() / 60.0F), 0.4F);
            if (after <= 0.0F) {
                return;
            }
            c.push();
            c.opacity(after);
            if (stopped) {
                float lastTop = endTop + lineH * (said.size() - 0.5F) - 9.0F;
                for (int i = 0; i < next.size(); i++) {
                    float[] at = links.get(i);
                    if (at[0] > 0.0F && i > 0) {
                        AiKit.text(ui, AiLook.light(), " · ", x + TEXT_X + at[0] - dotW, lastTop + at[1] * lineH, 15.0F, AiLook.ink());
                    }
                    if (TellUi.link(ui, AiKit.part(this, next.get(i).id()), next.get(i).label(), x + TEXT_X + at[0],
                            lastTop + at[1] * lineH, 15.0F)) {
                        next.get(i).press().run();
                    }
                }
            } else if (!v.sent.isEmpty()) {
                float costMid = y + places.costMid(h);
                String cost = this.cost(v) + " · ";
                ui.textMiddle(AiLook.light(), cost, x + TEXT_X, costMid, 13.0F, AiLook.muted());
                if (TellUi.link(ui, AiKit.part(this, "sent"), sentLink(), x + TEXT_X + ui.textWidth(AiLook.light(), cost, 13.0F),
                        costMid - 7.8F, 13.0F)) {
                    this.act(BuildStage.Action.SHOW_SENT, v);
                }
            }
            c.pop();
        }
    }

    /** A link after a stopped build's last words. */
    private record Next(String id, String label, Runnable press) {
    }

    /**
     * What comes after the last words of a build that stopped: what a failed model needs first ("Settings…") and "Try
     * again", then "What was sent" when anything was.
     */
    private List<Next> next(BuildView v) {
        List<Next> out = new ArrayList<>();
        if (v.outcome == BuildRun.Outcome.MODEL_FAILED) {
            TellLines.Action first = v.failure == null ? TellLines.Action.NONE : TellLines.failure(v.failure).action();
            if (first != TellLines.Action.NONE && first != TellLines.Action.TRY_AGAIN) {
                out.add(new Next("failedFirst", first.label(), () -> this.need(first)));
            }
            out.add(new Next("failedAgain", JelloText.t("ai.build.fail.again", "Try again"),
                    () -> this.act(BuildStage.Action.TRY_AGAIN, v)));
        }
        if (!v.sent.isEmpty()) {
            out.add(new Next("sent", sentLink(), () -> this.act(BuildStage.Action.SHOW_SENT, v)));
        }
        return out;
    }

    private static String sentLink() {
        return BuildSent.title() + " ›";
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
                    case SHORT -> BuildKit.bang(c, icx, icy, 11.0F);
                    case LOCKED -> BuildKit.lock(c, icx, icy, 11.0F);
                    default -> BuildKit.cross(c, icx, icy, 11.0F);
                }
                c.pop();
            }
        }
        float nameW = ui.textMiddle(AiLook.medium(), stepName(step), x + 68.0F, ty + 11.0F, 16.0F, AiLook.ink());
        this.lines.add(new float[]{top + 2.0F, top + 20.0F, x + 68.0F + nameW});
        // What went wrong stands out: a little heavier, in its own colour.
        Ui6Font font = switch (status) {
            case FAILED, LOCKED, SHORT -> AiLook.ui();
            default -> AiLook.light();
        };
        for (int i = 0; i < detail.size(); i++) {
            float mid = top + 32.0F + i * BuildRoom.DETAIL_LINE;
            this.lines.add(new float[]{mid - 8.0F, mid + 8.0F, x + 68.0F + ui.textWidth(font, detail.get(i), 13.5F)});
        }
        if (!detail.isEmpty()) {
            long at = plus(v.detailAt(step), 0.12F);
            int ink = switch (status) {
                case FAILED, LOCKED -> BuildKit.DANGER_INK;
                case SHORT -> AiLook.warnInk();
                default -> AiLook.muted();
            };
            if (step == BuildRun.Step.CHECK && status == BuildRun.Status.DONE) {
                typed(ui, detail, x + 68.0F, ty + 32.0F, BuildRoom.DETAIL_LINE, 13.5F, ink, now, plus(v.detailAt(step), 0.0F), 40.0F);
            } else {
                float da = progress(now, at, 0.4F);
                for (int i = 0; i < detail.size(); i++) {
                    ui.textMiddle(font, detail.get(i), x + 68.0F, ty + 32.0F + i * BuildRoom.DETAIL_LINE + 4.0F * (1.0F - OUT.at(da)),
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

    /** The rows a finished build's last words need, ready or on: switching it on moves nothing. 1 before there's a name. */
    private static int readyRows(Ui6Context ui, BuildView v) {
        String name = name(v);
        return name.isEmpty() ? 1 : Math.max(rows(ui, readyWords(name, false)), rows(ui, readyWords(name, true)));
    }

    private static int rows(Ui6Context ui, String words) {
        return Math.round(AiKit.paraHeight(ui, words, TEXT_W, 15.0F, BuildRoom.ROW_H, 2, AiLook.light()) / BuildRoom.ROW_H);
    }

    private static String readyWords(String name, boolean on) {
        return on ? JelloText.t("ai.build.final.on", "{0} is on. Tell me if you want to change anything.", name)
                : JelloText.t("ai.build.final.ready", "{0} is ready. Switch it on, or tell me what to change.", name);
    }

    /** The module's name: as installed, else as planned; empty before. */
    private static String name(BuildView v) {
        return v.installed != null ? v.installed.name() : v.plan != null ? v.plan.name() : "";
    }

    /** Jello AI's last words: ready, or why it stopped and that nothing was installed. */
    private @Nullable String ending(BuildView v) {
        if (v.outcome == null) {
            return null;
        }
        return switch (v.outcome) {
            case READY -> readyWords(name(v), this.session.on());
            case CANT_BUILD -> {
                ModulePlan.Missing missing = v.plan == null ? null : v.plan.missing();
                yield missing != null && !missing.answer().isEmpty() ? missing.answer()
                        : JelloText.t("ai.build.final.cantBuild", "One part isn't possible yet: {0}. Nothing was installed.",
                                missing == null ? "" : BuildKit.trimStop(missing.reason()));
            }
            case NOT_ALLOWED -> {
                String rule = v.check != null && v.check.blocked() != null ? BuildKit.trimStop(v.check.blocked().rule()) : "";
                yield v.status(BuildRun.Step.CHECK) == BuildRun.Status.LOCKED
                        ? JelloText.t("ai.build.final.blocked", "{0}, so I stopped before testing. Nothing was switched on.", rule)
                        : JelloText.t("ai.build.final.blockedLater", "{0}, so I stopped. Nothing was switched on.", rule);
            }
            case MODEL_FAILED -> this.session.change() ? JelloText.t("ai.build.final.unchanged", "Nothing was changed.")
                    : JelloText.t("ai.build.final.stopped", "Nothing was installed.");
            case CHECK_FAILED -> BuildEndings.testsFailed(v)
                    ? JelloText.t("ai.build.final.testsLeft",
                            "I couldn't get the script past its tests. Nothing was installed. Try again, or describe it another way.")
                    : JelloText.t("ai.build.final.checkLeft",
                            "I couldn't get the script past the check. Nothing was installed. Try again, or describe it another way.");
            case NOT_SAVED -> JelloText.t("ai.build.final.notSaved", "Jello couldn't save the module. Nothing was switched on.");
        };
    }

    /** "2 requests · about 0.6 ¢", in Tell Jello's money format (free on Ollama, "cost unknown" without prices). */
    private String cost(BuildView v) {
        String requests = v.sent.size() == 1 ? JelloText.t("ai.build.cost.one", "1 request")
                : JelloText.t("ai.build.cost.many", "{0} requests", v.sent.size());
        return requests + " · " + BuildKit.money(v);
    }

    /** The grey box at the bottom of the chat, and its send button; true when Enter or the button sends. */
    private boolean composer(Ui6Context ui, float x, float y, boolean can) {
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
        return can && (this.composer.submitted() || st != null && st.clicked());
    }

    @Override
    public void onClose() {
        if (this.showScript || this.sent != null) {
            this.closePage();
            return;
        }
        super.onClose();
    }
}
