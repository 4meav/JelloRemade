package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.ai.tell.TellPlan;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiHooks;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.hub.AiHubScreen;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/**
 * Tell Jello's box in the Jello AI Hub's title row (board t01): the player types plain words and presses Enter; the
 * answer shows as cards over the Hub card ({@link TellSheet}, boards t02 and t03) or as one line under the box. With
 * Tell Jello off, without a key or outside a world, the box says so instead of taking words.
 */
public final class TellBox implements AiHooks.HubBox {
    private static final TellBox INSTANCE = new TellBox();
    /** The Hub's card, from the box's place: the box ends where the card ends and sits 84 above it. */
    static final float CARD_W = 1400.0F;
    static final float CARD_H = 708.0F;
    static final float CARD_GAP = 84.0F;

    private final Object fieldId = new Object();
    private final Ui6TextModel model = new Ui6TextModel().maxLength(400);
    private final TellSheet sheet = new TellSheet(this);
    private @Nullable Ui6Context lastUi;
    private boolean focusNext;
    private String lastSent = "";
    private @Nullable TellPlan lastPlan;
    private long frame;
    float boxX;
    float boxY;
    float boxW;
    float boxH;

    private TellBox() {
    }

    public static TellBox get() {
        return INSTANCE;
    }

    /** On the Jello Hub's Jobs page rather than in the old title row. */
    static boolean inHub() {
        AiScreen host = host();
        return host != null && JelloHub.shown(host);
    }

    // ---- Drawing -----------------------------------------------------------------------------------------------

    @Override
    public void draw(Ui6Context ui, float x, float y, float w, float h) {
        this.lastUi = ui;
        this.frame++;
        this.boxX = x;
        this.boxY = y;
        this.boxW = w;
        this.boxH = h;
        TellJello tell = TellJello.get();
        Ui6Canvas c = ui.canvas();
        float r = AiLook.rCard();
        c.shadow(x, y, w, h, r, AiLook.cardShadow());
        c.roundRect(x, y, w, h, r, AiLook.card());

        TellLines.Line state = TellLines.state(tell);
        if (state != null) {
            this.stateLine(ui, state, x, y, w, h);
        } else {
            this.field(ui, tell, x, y, w, h);
        }

        this.sheet.attach(ui);
    }

    /** Off, without a key, at the cap, outside a world: what is wrong, and the button that fixes it ("Turn on…"). */
    private void stateLine(Ui6Context ui, TellLines.Line state, float x, float y, float w, float h) {
        Ui6Canvas c = ui.canvas();
        ui.input.widget(this.fieldId, x, y, w, h, false); // nothing to type into
        float right = x + w - 18.0F;
        if (TellCapMenu.showing(this.frame)) {
            float keyW = AiKit.keycapWidth(ui, "Esc");
            AiKit.keycap(ui, "Esc", right - keyW, y + (h - 26.0F) * 0.5F);
            right -= keyW + 10.0F;
        }
        if (state.action() != TellLines.Action.NONE) {
            String label = state.action().label();
            float bw = AiKit.buttonWidth(ui, AiKit.Btn.SEC, label, null, true);
            right -= bw;
            if (AiKit.button(ui, AiKit.part(this, "action"), right, y + (h - AiKit.buttonHeight(true)) * 0.5F, AiKit.Btn.SEC, label, null,
                    true, true)) {
                TellUi.act(state.action());
            }
            right -= 16.0F;
        }

        TellIcons.draw(c, state.icon(), x + 22.0F, y + (h - 24.0F) * 0.5F, 24.0F, TellIcons.ink(state.tone(), true));
        float titleW = AiKit.textFit(ui, AiLook.ui(), state.title(), x + 60.0F, y + h * 0.5F - 11.5F, 19.0F, AiLook.ink(), right - x - 60.0F);
        // The detail only when it fits whole ("No models installed · Run “ollama pull llama3.1” …"); cut short it says little.
        String detail = "· " + state.detail();
        float room = right - x - 70.0F - titleW;
        if (!state.detail().isEmpty() && ui.textWidth(AiLook.ui(), detail, 15.0F) <= room) {
            AiKit.text(ui, AiLook.ui(), detail, x + 60.0F + titleW + 10.0F, y + h * 0.5F - 9.0F, 15.0F, AiLook.muted());
        }
    }

    private void field(Ui6Context ui, TellJello tell, float x, float y, float w, float h) {
        Ui6Canvas c = ui.canvas();
        boolean focused = this.fieldId.equals(ui.input.focus());
        if (this.focusNext) {
            ui.input.focus(this.fieldId);
            this.focusNext = false;
        }

        if (focused) {
            float r = AiLook.rCard();
            c.roundRect(x - 1.0F, y - 1.0F, w + 2.0F, h + 2.0F, r + 1.0F, 0, 2.0F, AiLook.accent(0.5F));
        }

        TellIcons.spark(c, x + 30.0F, y + h * 0.5F, 11.0F, AiLook.accent());
        String key = this.sheet.showing() ? "Esc" : "Enter";
        float right = x + w - 18.0F;
        float keyW;
        boolean start = false;
        if (inHub() && !this.sheet.showing()) {
            String label = JelloText.t("ai.tell.start", "Start");
            keyW = AiKit.buttonWidth(ui, AiKit.Btn.PRI, label, null, true);
            start = AiKit.button(ui, AiKit.part(this, "start"), right - keyW, y + (h - AiKit.buttonHeight(true)) * 0.5F, AiKit.Btn.PRI, label, null, true,
                    !tell.sending() && !this.model.text().isBlank());
        } else {
            keyW = AiKit.keycapWidth(ui, key);
            AiKit.keycap(ui, key, right - keyW, y + (h - 26.0F) * 0.5F);
        }

        String model = tell.sending() ? TellLines.asking(tell) : tell.modelName();
        float modelW = ui.textMiddle(AiLook.ui(), model, right - keyW - 10.0F, y + h * 0.5F, 14.0F,
                tell.sending() ? AiLook.accent() : AiLook.muted(), Ui6Canvas.Align.RIGHT);

        float tx = x + 56.0F;
        float tw = right - keyW - 10.0F - modelW - 20.0F - tx;
        Ui6TextField.Bare look = new Ui6TextField.Bare(AiLook.ui(), 22.0F, AiLook.ink(), AiLook.faint(), AiLook.accent(),
                AiLook.accent(0.25F));
        Ui6TextField.bareInput(ui, this.fieldId, this.model, tx, y, tw, h, look);
        Ui6TextField.bareDraw(ui, this.fieldId, this.model, tx, y, tw, h, TellLines.placeholder(), look);
        if ((this.model.submitted() || start) && !tell.sending()) {
            this.send(this.model.text());
        }
    }

    // ---- Sending -----------------------------------------------------------------------------------------------

    /** Sends {@code text} as if typed and Enter pressed; the answer shows when it comes. */
    public void send(String text) {
        String typed = text.strip();
        if (typed.isEmpty()) {
            return;
        }
        if (com.mentalfrostbyte.jello.ai.tell.build.BuildAsk.isRequest(typed)) {
            // "Make a module that…" is Build a module's to write, not a plan for Jello AI to run.
            this.model.setText("");
            this.sheet.clear();
            BuildScreen.open(typed);
            return;
        }

        this.model.setText(typed);
        this.lastSent = typed;
        this.sheet.clear();
        TellJello tell = TellJello.get();
        TellFailure refused = tell.send(typed, answer -> {
            if (answer.failure() != null) {
                this.sheet.showLine(TellLines.failure(answer.failure()));
            } else if (answer.plan() != null) {
                TellPlan plan = answer.plan();
                this.lastPlan = plan;
                if (plan.cards().isEmpty()) {
                    this.sheet.showLine(TellLines.notUnderstood(plan));
                } else {
                    this.sheet.showPlan(plan);
                }
            }
        });
        if (refused != null) {
            this.sheet.showLine(TellLines.failure(refused));
        }
    }

    /** The Spotlight's "Tell Jello: …" row: opens the Hub and sends the words there (board t06). */
    public void sendFromSpotlight(String text) {
        AiScreens.openHub();
        this.send(text);
    }

    /** Try again: the last words once more. */
    void again() {
        if (!this.lastSent.isEmpty()) {
            this.send(this.lastSent);
        }
    }

    /** Try other words: the cards close and the words are selected in the box, ready to be typed over. */
    void otherWords() {
        this.sheet.clear();
        this.model.setText(this.lastSent);
        this.model.selectAll();
        this.focusNext = true;
    }

    /** {@link TellJello#openWith}: the Hub, with {@code text} in the box and the box focused; nothing is sent. */
    static void openWith(String text) {
        AiScreens.openHub();
        INSTANCE.type(text);
    }

    /** Puts {@code text} in the box with the caret after it, as if typed (the capture harness's typing state). */
    public void type(String text) {
        this.sheet.clear();
        this.model.setText(text);
        this.focusNext = true;
    }

    // ---- Keys --------------------------------------------------------------------------------------------------

    @Override
    public boolean keyPressed(KeyEvent event) {
        Ui6Context ui = this.lastUi;
        if (event.isCycleFocus() && ui != null && !this.fieldId.equals(ui.input.focus())
                && TellLines.state(TellJello.get()) == null) {
            this.focusNext = true;
            return true;
        }

        return false;
    }

    @Override
    public String @Nullable [] footerKey() {
        // Only while the box takes words: off or without a key, Tab does nothing here.
        return TellLines.state(TellJello.get()) == null ? new String[]{"Tab", JelloText.t("ai.tell.key", "Tell Jello")} : null;
    }

    /** Closes the cards or the line (another sheet is about to take the Hub's dialog). */
    void clearSheet() {
        this.sheet.clear();
    }

    /** The last plan this session, for Settings' "Last: … tokens". */
    @Nullable TellPlan lastPlan() {
        return this.lastPlan;
    }

    /** Counts the box's frames (the cap menu uses it to tell whether it is up). */
    long frame() {
        return this.frame;
    }

    static boolean onHub(AiScreen screen) {
        return screen instanceof AiHubScreen;
    }

    /** The Jello AI screen showing now, or null. */
    static @Nullable AiScreen host() {
        return Minecraft.getInstance().gui.screen() instanceof AiScreen host ? host : null;
    }
}
