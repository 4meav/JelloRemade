package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellProvider;
import com.mentalfrostbyte.jello.ai.tell.TellSettings;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import org.jspecify.annotations.Nullable;

/**
 * The first-use sheet over the Hub (board t04b): what Tell Jello does and costs, where requests go (Anthropic with the
 * player's key, an OpenAI-compatible service, or Ollama on this computer), the model, the inventory switch, the spending
 * cap and what is sent. Tell Jello stays off until "Turn on Tell Jello"; "Not now" and Esc leave it off.
 */
final class TellFirstUse implements AiScreen.AiDialog {
    private static final TellFirstUse INSTANCE = new TellFirstUse();
    private static final float X = 330.0F;
    private static final float Y = 120.0F;
    private static final float W = 1260.0F;
    private static final float H = 830.0F;
    private static final float L = 690.0F;

    private final TellSetup setup = new TellSetup();
    private boolean focusKey;
    /** Where closing the sheet goes when another screen asked for it, or null to stay at the Hub. */
    private @Nullable Runnable after;

    private TellFirstUse() {
    }

    /** Opens the sheet over the Hub (opening the Hub first when another screen is up). */
    static void open() {
        open(null);
    }

    /** {@link #open()}, running {@code after} once the sheet closes, set up or not (Build a module comes back). */
    static void open(@Nullable Runnable after) {
        AiScreen host = TellBox.host();
        if (host == null || !TellBox.onHub(host)) {
            AiScreens.openHub();
            host = TellBox.host();
        }
        if (host == null) {
            return;
        }

        TellBox.get().clearSheet();
        INSTANCE.setup.reset();
        INSTANCE.after = after;
        INSTANCE.focusKey = TellJello.get().provider() == TellProvider.ANTHROPIC && !TellJello.get().hasKey();
        host.showDialog(INSTANCE);
    }

    /** The capture harness: a key in the field, as if pasted. */
    static void pasteForCapture(String key) {
        INSTANCE.setup.key.set(key);
    }

    @Override
    public void draw(Ui6Context ui, AiScreen host) {
        Ui6Canvas c = ui.canvas();
        c.rect(0.0F, 0.0F, ui.width(), ui.height(), 0x2E000000);
        ui.input.block(this, 0.0F, 0.0F, ui.width(), ui.height());
        ui.input.escapable(this);
        if (ui.input.escaped(this)) {
            this.close(host, false);
            return;
        }

        TellJello tell = TellJello.get();
        TellSettings settings = tell.settings();
        float x = TellUi.ox(ui) + X;
        float y = TellUi.oy(ui) + Y;
        c.shadow(x, y, W, H, AiLook.rCard(), AiLook.dialogShadow());
        c.roundRect(x, y, W, H, AiLook.rCard(), AiLook.card());

        float lx = x + 40.0F;
        TellIcons.spark(c, lx + 15.0F, y + 52.0F, 14.0F, AiLook.accent());
        AiKit.h1(ui, JelloText.t("ai.tell.first.title", "Tell Jello what to do"), lx + 44.0F, y + 34.0F);
        AiKit.para(ui, JelloText.t("ai.tell.first.body2",
                        "Type “mine 20 iron then go home” and an AI model you choose turns it into Jello AI jobs. You see what it understood and *nothing starts until you click*. Use your own Anthropic key, another service that speaks OpenAI’s API, Ollama on this computer for free, or Jello’s built-in reader with no model at all. Jello Remade gets nothing."),
                lx, y + 84.0F, 1160.0F, 16.0F, 24.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3);

        AiKit.sect(ui, JelloText.t("ai.tell.first.where", "Where requests go"), lx, y + 168.0F);
        TellProvider provider = tell.provider();
        int picked = AiKit.seg(ui, AiKit.part(this, "provider"), lx, y + 192.0F, TellSetup.providers(), provider.ordinal());
        if (picked != provider.ordinal()) {
            settings.setProvider(TellProvider.values()[picked]);
            this.setup.providerChanged();
            provider = tell.provider();
        }
        AiKit.textFit(ui, AiLook.ui(), where(provider), lx, y + 240.0F, 13.0F, AiLook.muted(), L);

        float at = switch (provider) {
            case ANTHROPIC -> this.anthropic(ui, tell, lx, y);
            case OPENAI -> this.setup.openAi(ui, tell, lx, y + 288.0F, L, true);
            case OLLAMA -> this.setup.ollama(ui, tell, lx, y + 288.0F, L);
            case BUILT_IN -> this.setup.builtIn(ui, lx, y + 288.0F, L) - 64.0F; // no inventory row: nothing is sent
        };

        if (provider != TellProvider.BUILT_IN) {
            this.setup.inventoryRow(ui, tell, lx, at, L, settings.inventory()
                    ? JelloText.t("ai.tell.first.inventoryOn", "On. Best pickaxe, free slots, torches and food, so “mine until I’m full” works. Turn it off to send none.")
                    : JelloText.t("ai.tell.first.inventoryOff", "Off. Nothing from your inventory is sent."));
        }
        this.setup.capRow(ui, tell, lx, at + 64.0F, L, JelloText.t("ai.tell.first.cap",
                "Jello stops sending once this game session has cost this much, and asks before going on. $1 is more than 1,000 requests on Haiku 5.5."));

        TellSentBox.draw(ui, x + 770.0F, y + 168.0F, 450.0F, 560.0F, provider == TellProvider.BUILT_IN ? null : TellSetup.keyLine(tell, true), settings.inventory());

        float ty = y + H - 70.0F;
        float tw = AiKit.text(ui, AiLook.ui(), terms(tell), lx, ty, 13.0F, AiLook.muted());
        if (provider == TellProvider.ANTHROPIC
                && TellUi.link(ui, AiKit.part(this, "terms"), JelloText.t("ai.tell.first.read", "Read them ›"), lx + tw + 5.0F, ty, 13.0F)) {
            TellUi.open(TellUi.TERMS_URL);
        }

        String turnOn = JelloText.t("ai.tell.first.turnOn", "Turn on Tell Jello");
        String notNow = JelloText.t("ai.tell.first.notNow", "Not now");
        float pw = AiKit.buttonWidth(ui, AiKit.Btn.PRI, turnOn, null, false);
        float gw = AiKit.buttonWidth(ui, AiKit.Btn.GHOST, notNow, null, false);
        float by = y + H - 82.0F;
        float bx = x + W - 40.0F - pw;
        if (AiKit.button(ui, AiKit.part(this, "notNow"), bx - 10.0F - gw, by, AiKit.Btn.GHOST, notNow, null, false, true)) {
            this.close(host, false);
            return;
        }
        if (AiKit.button(ui, AiKit.part(this, "turnOn"), bx, by, AiKit.Btn.PRI, turnOn, null, false, true)) {
            this.close(host, true);
            return;
        }

        this.setup.menus(ui, tell);
    }

    /** Anthropic: the key with Paste and Get a key, then the model; returns where the inventory row goes. */
    private float anthropic(Ui6Context ui, TellJello tell, float lx, float y) {
        AiKit.sect(ui, JelloText.t("ai.tell.first.key", "Anthropic API key"), lx, y + 288.0F);
        String placeholder = tell.hasKey(TellProvider.ANTHROPIC)
                ? JelloText.t("ai.tell.set.key.saved", "Saved: {0} · paste to replace", tell.maskedKey(TellProvider.ANTHROPIC))
                : JelloText.t("ai.tell.first.key.placeholder", "Paste your key: sk-ant-…");
        this.setup.key.draw(ui, lx, y + 312.0F, 480.0F, 46.0F, TellProvider.ANTHROPIC, placeholder, 17.0F);
        if (this.focusKey) {
            this.setup.key.focus(ui);
            this.focusKey = false;
        }

        AiKit.Flow flow = new AiKit.Flow(lx + 496.0F, y + 314.0F, 10.0F);
        if (flow.button(ui, AiKit.part(this, "paste"), AiKit.Btn.SEC, JelloText.t("ai.tell.set.key.pasteButton", "Paste"), null)) {
            this.setup.key.paste();
        }
        if (flow.button(ui, AiKit.part(this, "get"), AiKit.Btn.GHOST, JelloText.t("ai.tell.set.key.get", "Get a key ›"), null)) {
            TellUi.open(TellUi.GET_KEY_URL);
        }
        AiKit.textFit(ui, AiLook.ui(), JelloText.t("ai.tell.first.key.sub", "Masked once pasted; kept in {0}, sent only to Anthropic.",
                tell.keyStoreName()), lx, y + 366.0F, 13.0F, AiLook.muted(), L);

        AiKit.sect(ui, JelloText.t("ai.tell.set.model", "Model"), lx, y + 412.0F);
        this.setup.modelSeg(ui, tell, lx, y + 436.0F);
        AiKit.textFit(ui, AiLook.ui(), JelloText.t("ai.tell.first.model.sub",
                "About what one request costs. Haiku 5.5 is quick and cheap; pick a bigger model if it misreads you."), lx, y + 484.0F, 13.0F,
                AiLook.muted(), L);
        return y + 530.0F;
    }

    /** Turn on (saving a pasted key first) or leave it off; either way the sheet won't open by itself again. */
    private void close(AiScreen host, boolean turnOn) {
        TellJello tell = TellJello.get();
        if (turnOn && !this.setup.saveKey(tell)) {
            return; // the field already says the key doesn't look right
        }

        TellSettings settings = tell.settings();
        settings.setFirstUseSeen(true);
        if (turnOn) {
            settings.setEnabled(true);
        }
        this.setup.reset();
        host.closeDialog();
        Runnable then = this.after;
        this.after = null;
        if (then != null) {
            then.run();
        }
    }

    private static String where(TellProvider provider) {
        return switch (provider) {
            case ANTHROPIC -> JelloText.t("ai.tell.first.where.anthropic2",
                    "Anthropic, with your own API key: Anthropic bills you directly. The others are set up the same way in Settings.");
            case OPENAI -> JelloText.t("ai.tell.set.openai.sub",
                    "Any service with OpenAI’s chat API: OpenAI, OpenRouter, Groq, LM Studio. The model must support tool calls.");
            case OLLAMA -> JelloText.t("ai.tell.set.ollama.note.sub", "A model on this computer. Free, and nothing leaves it.");
            case BUILT_IN -> JelloText.t("ai.tell.set.builtIn.sub", "Jello reads plain instructions itself: no AI model, no key, and nothing leaves this computer.");
        };
    }

    private static String terms(TellJello tell) {
        return switch (tell.provider()) {
            case ANTHROPIC -> JelloText.t("ai.tell.first.terms", "Anthropic’s terms and privacy policy apply to what is sent.");
            case OPENAI -> JelloText.t("ai.tell.first.termsOther", "{0}’s terms and privacy policy apply to what is sent.", tell.serviceName());
            case OLLAMA -> JelloText.t("ai.tell.first.termsLocal", "Ollama runs on this computer: nothing is sent anywhere.");
            case BUILT_IN -> JelloText.t("ai.tell.first.termsBuiltIn", "Jello reads it here: nothing is sent anywhere.");
        };
    }
}
