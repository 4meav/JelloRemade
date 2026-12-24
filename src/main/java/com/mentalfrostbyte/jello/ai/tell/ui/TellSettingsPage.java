package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.ai.tell.TellPlan;
import com.mentalfrostbyte.jello.ai.tell.TellProvider;
import com.mentalfrostbyte.jello.ai.tell.TellSettings;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiHooks;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.settings.AiSettingsScreen;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Jello AI Settings › Tell Jello (boards t05b, t05c, t05d): on or off, where requests go and that provider's rows (the
 * key, an address and prices, or Ollama's installed models), the inventory switch, the spending cap, this session's
 * requests and cost, and what is sent.
 */
public final class TellSettingsPage implements AiHooks.SettingsPage {
    private static final TellSettingsPage INSTANCE = new TellSettingsPage();
    private static final float L = 660.0F;

    private final TellSetup setup = new TellSetup();
    private long lastDrawn;

    private TellSettingsPage() {
    }

    public static TellSettingsPage get() {
        return INSTANCE;
    }

    /** Opens Settings at this page, over the screen showing now. */
    public static void open() {
        Screen now = Minecraft.getInstance().gui.screen();
        AiScreens.settings(now != null ? now : AiScreens.hub(null), AiSettingsScreen.EXTRA);
    }

    /** Check key, as if clicked (the capture harness). */
    void checkKey() {
        this.setup.check(TellJello.get());
    }

    @Override
    public String name() {
        return JelloText.t("ai.tell.settings.name", "Tell Jello");
    }

    @Override
    public String words() {
        return "tell jello ai model provider anthropic openai ollama key api cap spending cost inventory sent";
    }

    @Override
    public void icon(Ui6Canvas canvas, float x, float y, float size, int color) {
        TellIcons.spark(canvas, x + size * 0.5F, y + size * 0.5F, size * 0.46F, color);
    }

    @Override
    public void draw(Ui6Context ui, float x, float y, float w, float h) {
        long now = System.currentTimeMillis();
        if (now - this.lastDrawn > 1000L) {
            this.setup.reset(); // opened again: no half-pasted key or old check from last time
        }
        this.lastDrawn = now;

        TellJello tell = TellJello.get();
        TellSettings settings = tell.settings();
        AiKit.h2(ui, this.name(), x, y + 26.0F, Ui6Canvas.Align.LEFT);

        boolean on = TellUi.toggleRow(ui, AiKit.part(this, "on"), x, y + 76.0F, L, this.name(),
                tell.provider() == TellProvider.BUILT_IN
                        ? JelloText.t("ai.tell.set.on.builtIn", "Type what you want; Jello turns it into Jello AI jobs. Off until you turn it on.")
                        : JelloText.t("ai.tell.set.on.sub", "Type what you want; an AI model turns it into Jello AI jobs. Off until you turn it on."),
                settings.enabled());
        if (on != settings.enabled()) {
            settings.setEnabled(on);
        }

        AiKit.text(ui, AiLook.ui(), JelloText.t("ai.tell.set.provider", "Provider"), x, y + 137.0F, 16.0F, AiLook.ink());
        TellProvider provider = tell.provider();
        int picked = AiKit.seg(ui, AiKit.part(this, "provider"), x, y + 160.0F, TellSetup.providers(), provider.ordinal());
        if (picked != provider.ordinal()) {
            settings.setProvider(TellProvider.values()[picked]);
            this.setup.providerChanged();
            provider = tell.provider();
        }
        AiKit.textFit(ui, AiLook.ui(), providerNote(provider), x, y + 206.0F, 12.5F, AiLook.muted(), L + 24.0F);

        float at = switch (provider) {
            case ANTHROPIC -> this.setup.anthropic(ui, tell, x, y + 240.0F, L);
            case OPENAI -> this.setup.openAi(ui, tell, x, y + 240.0F, L, false);
            case OLLAMA -> this.setup.ollama(ui, tell, x, y + 240.0F, L);
            case BUILT_IN -> this.setup.builtIn(ui, x, y + 240.0F, L) - 58.0F; // no inventory row: nothing is sent
        };

        if (provider != TellProvider.BUILT_IN) {
            this.setup.inventoryRow(ui, tell, x, at, L, provider == TellProvider.ANTHROPIC
                    ? JelloText.t("ai.tell.set.inventory.subLong", "Best pickaxe, free slots, torches and food. Helps with “mine until I’m full”.")
                    : JelloText.t("ai.tell.set.inventory.sub", "Best pickaxe, free slots, torches and food."));
        }
        this.setup.capRow(ui, tell, x, at + 58.0F, L,
                JelloText.t("ai.tell.set.cap.sub", "Per game session; starts again when the game restarts."));
        if (provider.paid()) {
            this.session(ui, tell, x, at + 128.0F);
        }

        if (provider == TellProvider.ANTHROPIC && TellUi.link(ui, AiKit.part(this, "terms"),
                JelloText.t("ai.tell.set.terms", "Anthropic’s terms and privacy policy ›"), x, y + 650.0F, 14.0F)) {
            TellUi.open(TellUi.TERMS_URL);
        }

        TellSentBox.draw(ui, x + 694.0F, y + 76.0F, 480.0F, 560.0F, provider == TellProvider.BUILT_IN ? null : TellSetup.keyLine(tell, false), settings.inventory());
        this.setup.menus(ui, tell);
    }

    /** "This session": requests and cost against the cap, and the last request's tokens. */
    private void session(Ui6Context ui, TellJello tell, float x, float y) {
        AiKit.sect(ui, JelloText.t("ai.tell.set.session", "This session"), x, y);
        String text = TellLines.session(tell);
        float tw = AiKit.text(ui, AiLook.ui(), text, x, y + 24.0F, 16.0F, AiLook.ink());
        Double cap = tell.settings().spendCap();
        if (cap != null && tell.provider() == TellProvider.ANTHROPIC) {
            AiKit.bar(ui, x + tw + 14.0F, y + 32.0F, 220.0F, (float) (tell.sessionCost() / cap));
        }

        TellPlan last = TellBox.get().lastPlan();
        if (last != null && last.provider() == tell.provider()) {
            AiKit.textFit(ui, AiLook.ui(), TellLines.lastRequest(last), x, y + 52.0F, 13.0F, AiLook.muted(), L);
        }
    }

    private static String providerNote(TellProvider provider) {
        return switch (provider) {
            case ANTHROPIC -> JelloText.t("ai.tell.set.anthropic.sub", "Your own API key; Anthropic bills you directly.");
            case OPENAI -> JelloText.t("ai.tell.set.openai.sub",
                    "Any service with OpenAI’s chat API: OpenAI, OpenRouter, Groq, LM Studio. The model must support tool calls.");
            case OLLAMA -> JelloText.t("ai.tell.set.ollama.note.sub", "A model on this computer. Free, and nothing leaves it.");
            case BUILT_IN -> JelloText.t("ai.tell.set.builtIn.sub", "Jello reads plain instructions itself: no AI model, no key, and nothing leaves this computer.");
        };
    }
}
