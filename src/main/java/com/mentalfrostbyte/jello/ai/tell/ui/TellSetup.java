package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellModels;
import com.mentalfrostbyte.jello.ai.tell.TellProvider;
import com.mentalfrostbyte.jello.ai.tell.TellSettings;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * The rows the first-use sheet and Settings › Tell Jello share (boards t04b, t05b–d): each provider's rows, the key with
 * Check key / Change… / Remove, the inventory switch and the spending cap's drop-down. Every change is saved as it is
 * made; a pasted key only when the screen says so.
 */
final class TellSetup {
    /** The provider choice's words, in {@link TellProvider} order. */
    static String[] providers() {
        return new String[]{"Anthropic", JelloText.t("ai.tell.provider.openai", "OpenAI-compatible"),
                JelloText.t("ai.tell.provider.ollamaShort", "Ollama · this computer"),
                JelloText.t("ai.tell.provider.builtInShort", "Built in · no model")};
    }

    /** Anthropic's models, cheapest first, with about what one request costs. */
    static final List<TellModels.Model> MODELS = List.of(TellModels.HAIKU, TellModels.SONNET, TellModels.OPUS);

    static String[] modelChoices() {
        return new String[]{
                JelloText.t("ai.tell.model.haiku", "{0} · under 0.1 ¢", TellModels.HAIKU.name()),
                JelloText.t("ai.tell.model.sonnet", "{0} · 0.5–1 ¢", TellModels.SONNET.name()),
                JelloText.t("ai.tell.model.opus", "{0} · 1–2 ¢", TellModels.OPUS.name())};
    }

    private static final float FIELD_W = 330.0F;
    private static final int OLLAMA_ROWS = 3;

    final TellKeyField key = new TellKeyField();
    /** Settings: Change… was clicked, so the key row takes a new key. */
    private boolean changing;
    private @Nullable Boolean keyWorks;
    private @Nullable String keyProblem;
    private boolean checking;

    private final Edit base = new Edit(200);
    private final Edit model = new Edit(120);
    private final Edit priceIn = new Edit(12);
    private final Edit priceOut = new Edit(12);
    private final Edit ollamaBase = new Edit(200);
    private boolean baseRefused;
    private boolean pricesRefused;
    private boolean ollamaBaseRefused;

    private @Nullable Boolean ollamaRunning;
    private @Nullable TellFailure ollamaProblem;
    private boolean ollamaAsked;

    /** The cap's drop-down, while it is open: where it hangs from. */
    private boolean capOpen;
    private float capX;
    private float capY;

    /** A typed setting: its text, saved on Enter or when the field loses focus. */
    private static final class Edit {
        final Object id = new Object();
        final Ui6TextModel text;
        boolean focused;

        Edit(int max) {
            this.text = new Ui6TextModel().maxLength(max);
        }

        /** Shows {@code value} while the player isn't typing here. */
        void sync(Ui6Context ui, String value) {
            if (!this.id.equals(ui.input.focus()) && !this.text.text().equals(value)) {
                this.text.setText(value);
            }
        }

        /** True on the frame the text should be saved: Enter, or focus moved away. */
        boolean due(Ui6Context ui) {
            boolean now = this.id.equals(ui.input.focus());
            boolean left = this.focused && !now;
            this.focused = now;
            return this.text.submitted() || left;
        }
    }

    /** Forgets what the last screen showed: key checks, a half-pasted key, an open drop-down. */
    void reset() {
        this.key.clear();
        this.changing = false;
        this.keyWorks = null;
        this.keyProblem = null;
        this.capOpen = false;
        this.ollamaAsked = false;
    }

    /** Called when the provider changes: the key field and its checks belong to the old one. */
    void providerChanged() {
        this.key.clear();
        this.changing = false;
        this.keyWorks = null;
        this.keyProblem = null;
    }

    // ---- Anthropic (Settings) ----------------------------------------------------------------------------------

    /** Settings' Anthropic rows from "API key" to the model choice; returns where the next row goes. */
    float anthropic(Ui6Context ui, TellJello tell, float x, float y, float w) {
        this.keyRows(ui, tell, x, y, w, false);
        AiKit.text(ui, AiLook.ui(), JelloText.t("ai.tell.set.model", "Model"), x, y + 102.0F, 16.0F, AiLook.ink());
        this.modelSeg(ui, tell, x, y + 128.0F);
        return y + 184.0F;
    }

    /** Haiku / Sonnet / Opus. */
    void modelSeg(Ui6Context ui, TellJello tell, float x, float y) {
        TellSettings settings = tell.settings();
        int on = Math.max(0, MODELS.indexOf(settings.anthropicModel()));
        int picked = AiKit.seg(ui, AiKit.part(this, "model"), x, y, modelChoices(), on);
        if (picked != on) {
            settings.setAnthropicModel(MODELS.get(picked));
        }
    }

    // ---- OpenAI-compatible -------------------------------------------------------------------------------------

    /** Address, key, model and prices; returns where the next row goes. */
    float openAi(Ui6Context ui, TellJello tell, float x, float y, float w, boolean firstUse) {
        TellSettings settings = tell.settings();
        float fx = x + w - FIELD_W;

        this.base.sync(ui, settings.openaiBase());
        TellUi.row(ui, x, y, fx - x - 20.0F, JelloText.t("ai.tell.set.address", "Address"),
                this.baseRefused ? "" : JelloText.t("ai.tell.set.address.sub", "https://, or http:// only for this computer"));
        if (this.baseRefused) {
            AiKit.textFit(ui, AiLook.ui(), JelloText.t("ai.tell.set.address.refused", "Use https://, or http:// only for this computer"),
                    x, y + 23.0F, 12.5F, AiLook.danger(), fx - x - 20.0F);
        }
        AiKit.field(ui, this.base.id, this.base.text, fx, y + 2.0F, FIELD_W, 38.0F, TellSettings.DEFAULT_OPENAI_BASE, null);
        if (this.base.due(ui)) {
            this.baseRefused = !this.base.text.text().isBlank() && !settings.setOpenaiBase(this.base.text.text());
        }

        this.keyRows(ui, tell, x, y + 56.0F, w, firstUse);

        this.model.sync(ui, settings.openaiModel());
        TellUi.row(ui, x, y + 154.0F, fx - x - 20.0F, JelloText.t("ai.tell.set.model", "Model"),
                JelloText.t("ai.tell.set.model.typed", "As the service names it"));
        AiKit.field(ui, this.model.id, this.model.text, fx, y + 156.0F, FIELD_W, 38.0F, "gpt-…", null);
        if (this.model.due(ui)) {
            settings.setOpenaiModel(this.model.text.text().strip());
        }

        this.priceIn.sync(ui, price(settings.openaiPriceIn()));
        this.priceOut.sync(ui, price(settings.openaiPriceOut()));
        float pw = 96.0F;
        float outLabel = ui.textWidth(AiLook.ui(), JelloText.t("ai.tell.set.price.out", "out"), 13.0F);
        float inLabel = ui.textWidth(AiLook.ui(), JelloText.t("ai.tell.set.price.in", "in"), 13.0F);
        float px = x + w - outLabel - 8.0F - pw - 8.0F - inLabel - 8.0F - pw;
        TellUi.row(ui, x, y + 210.0F, 0.0F, JelloText.t("ai.tell.set.price", "Price per million tokens"), "");
        String priceSub = this.pricesRefused
                ? JelloText.t("ai.tell.set.price.refused", "Prices are dollars per million tokens, like 0.15")
                : JelloText.t("ai.tell.set.price.sub", "From the service’s price list. Empty: the cost is unknown and counts $0 toward the cap.");
        AiKit.para(ui, priceSub, x, y + 233.0F, px - x - 20.0F, 12.5F, 16.0F, this.pricesRefused ? AiLook.danger() : AiLook.muted(),
                Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        float at = px;
        moneyField(ui, this.priceIn, at, y + 212.0F, pw);
        at += pw + 8.0F;
        ui.textMiddle(AiLook.ui(), JelloText.t("ai.tell.set.price.in", "in"), at, y + 231.0F, 13.0F, AiLook.muted());
        at += inLabel + 8.0F;
        moneyField(ui, this.priceOut, at, y + 212.0F, pw);
        ui.textMiddle(AiLook.ui(), JelloText.t("ai.tell.set.price.out", "out"), at + pw + 8.0F, y + 231.0F, 13.0F, AiLook.muted());
        boolean dueIn = this.priceIn.due(ui);
        boolean dueOut = this.priceOut.due(ui);
        if (dueIn || dueOut) {
            Double in = parsePrice(this.priceIn.text.text());
            Double out = parsePrice(this.priceOut.text.text());
            boolean typedIn = !this.priceIn.text.text().isBlank();
            boolean typedOut = !this.priceOut.text.text().isBlank();
            this.pricesRefused = (typedIn && in == null) || (typedOut && out == null) || !settings.setOpenaiPrices(in, out);
        }

        return y + 272.0F;
    }

    private static void moneyField(Ui6Context ui, Edit edit, float x, float y, float w) {
        Ui6Canvas c = ui.canvas();
        boolean six = AiLook.six();
        boolean focused = edit.id.equals(ui.input.focus());
        if (six) {
            c.roundRect(x, y, w, 38.0F, AiLook.rField(), AiLook.field());
            if (focused) {
                c.roundRect(x - 1.0F, y - 1.0F, w + 2.0F, 40.0F, AiLook.rField() + 1.0F, 0, 2.0F, AiLook.accent(0.6F));
            }
        } else {
            c.rect(x, y + 37.0F, w, focused ? 2.0F : 1.0F, focused ? AiLook.accent() : 0x47000000);
        }

        float pad = six ? 12.0F : 2.0F;
        float dollar = ui.textMiddle(AiLook.ui(), "$", x + pad, y + 19.0F, 15.0F, AiLook.muted()) + 6.0F;
        Ui6TextField.Bare look = new Ui6TextField.Bare(AiLook.ui(), 15.0F, AiLook.ink(), AiLook.faint(), AiLook.accent(), AiLook.accent(0.25F));
        float tx = x + pad + dollar;
        Ui6TextField.bareInput(ui, edit.id, edit.text, tx, y, x + w - pad - tx, 38.0F, look);
        Ui6TextField.bareDraw(ui, edit.id, edit.text, tx, y, x + w - pad - tx, 38.0F, "0.00", look);
    }

    private static String price(@Nullable Double dollars) {
        if (dollars == null) {
            return "";
        }
        String text = String.format(Locale.ROOT, "%.4f", dollars).replaceAll("0+$", "");
        return text.endsWith(".") ? text + "00" : text.length() - text.indexOf('.') < 3 ? text + "0" : text;
    }

    private static @Nullable Double parsePrice(String typed) {
        String clean = typed.replace("$", "").replace(",", ".").strip();
        if (clean.isEmpty()) {
            return null;
        }
        try {
            return Double.parseDouble(clean);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- Ollama ------------------------------------------------------------------------------------------------

    /** Address, the installed models and how to add one; returns where the next row goes. */
    float ollama(Ui6Context ui, TellJello tell, float x, float y, float w) {
        TellSettings settings = tell.settings();
        if (!this.ollamaAsked) {
            this.refresh(tell);
        }

        float fw = 230.0F;
        float fx = x + w - fw;
        this.ollamaBase.sync(ui, settings.ollamaBase());
        String sub = this.ollamaBaseRefused ? JelloText.t("ai.tell.set.ollama.refused", "Use an address on this computer, like http://127.0.0.1:11434")
                : JelloText.t("ai.tell.set.ollama.sub", "Ollama’s address on this computer");
        TellUi.row(ui, x, y, 0.0F, JelloText.t("ai.tell.set.address", "Address"), "");
        float chipX = fx;
        if (this.ollamaRunning != null) {
            String chip = this.ollamaRunning ? JelloText.t("ai.tell.set.ollama.running", "Running")
                    : JelloText.t("ai.tell.set.ollama.notRunning", "Not running");
            float cw = AiKit.chipWidth(ui, chip, true, 12.0F);
            chipX = fx - 10.0F - cw;
            AiKit.chip(ui, chip, this.ollamaRunning ? AiKit.Chip.OK : AiKit.Chip.BAD, true, chipX, y + 9.0F, 24.0F, 12.0F);
        }
        AiKit.textFit(ui, AiLook.ui(), sub, x, y + 23.0F, 12.5F, this.ollamaBaseRefused ? AiLook.danger() : AiLook.muted(), chipX - x - 16.0F);
        AiKit.field(ui, this.ollamaBase.id, this.ollamaBase.text, fx, y + 2.0F, fw, 38.0F, "http://127.0.0.1:11434", null);
        if (this.ollamaBase.due(ui)) {
            String typed = this.ollamaBase.text.text();
            this.ollamaBaseRefused = !typed.isBlank() && !settings.setOllamaBase(typed);
            if (!this.ollamaBaseRefused) {
                this.refresh(tell);
            }
        }

        AiKit.text(ui, AiLook.ui(), JelloText.t("ai.tell.set.model", "Model"), x, y + 63.0F, 16.0F, AiLook.ink());
        String refresh = JelloText.t("ai.tell.set.refresh", "Refresh");
        float rw = AiKit.buttonWidth(ui, AiKit.Btn.SEC, refresh, AiIcon.RETRY, true);
        if (AiKit.button(ui, AiKit.part(this, "refresh"), x + w - rw, y + 58.0F, AiKit.Btn.SEC, refresh, AiIcon.RETRY, true,
                !tell.sending())) {
            this.refresh(tell);
        }

        List<String> models = tell.ollamaModels();
        Ui6Canvas c = ui.canvas();
        if (models.isEmpty()) {
            String title = this.ollamaProblem != null ? this.ollamaProblem.title()
                    : JelloText.t("ai.tell.set.ollama.asking", "Asking Ollama which models are installed…");
            AiKit.textFit(ui, AiLook.ui(), title, x + 14.0F, y + 106.0F, 15.0F, AiLook.ink(), w - 28.0F);
            if (this.ollamaProblem != null) {
                AiKit.textFit(ui, AiLook.ui(), this.ollamaProblem.detail(), x + 14.0F, y + 128.0F, 13.0F, AiLook.muted(), w - 28.0F);
            }
        } else {
            String picked = settings.ollamaModel();
            int at = Math.max(0, models.indexOf(picked));
            int first = Math.max(0, Math.min(models.size() - OLLAMA_ROWS, at - OLLAMA_ROWS + 1));
            for (int i = first; i < Math.min(models.size(), first + OLLAMA_ROWS); i++) {
                String name = models.get(i);
                boolean on = name.equals(picked);
                float ry = y + 94.0F + (i - first) * 50.0F;
                Ui6Input.State st = AiKit.row(ui, AiKit.part(this, "ollama" + i), x, ry, w, 46.0F, on, true);
                if (st.clicked() && !on) {
                    settings.setOllamaModel(name);
                }
                TellUi.radio(c, x + 14.0F, ry + 14.0F, on);
                AiKit.textFit(ui, AiLook.ui(), name, x + 44.0F, ry + 14.0F, 15.0F, AiLook.ink(), w - 60.0F);
            }
        }

        AiKit.para(ui, JelloText.t("ai.tell.set.ollama.note",
                        "Installed models only: Jello never downloads one. Pick one that supports tool calls; add one with *ollama pull llama3.1* in a terminal, then Refresh."),
                x, y + 250.0F, w, 12.5F, 18.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        return y + 294.0F;
    }

    // ---- Built in ----------------------------------------------------------------------------------------------

    /** What Jello's own reader understands; returns where the next row goes. */
    float builtIn(Ui6Context ui, float x, float y, float w) {
        AiKit.text(ui, AiLook.ui(), JelloText.t("ai.tell.set.builtIn.title", "What it understands"), x, y, 16.0F, AiLook.ink());
        float at = y + 28.0F;
        for (String line : List.of(
                JelloText.t("ai.tell.set.builtIn.1", "“mine 20 iron and 10 coal, put it in the chest, then go home”"),
                JelloText.t("ai.tell.set.builtIn.2", "“get 64 iron, put it in Storage and log off when done”"),
                JelloText.t("ai.tell.set.builtIn.3", "“take a stack of torches from the chest”"),
                JelloText.t("ai.tell.set.builtIn.4", "“dig a 3 by 3 tunnel 50 long north”, “build stone brick walls 7 by 7 by 4”"))) {
            AiKit.textFit(ui, AiLook.ui(), line, x + 14.0F, at, 14.0F, AiLook.ink(), w - 14.0F);
            at += 24.0F;
        }
        at += 8.0F + AiKit.para(ui, JelloText.t("ai.tell.set.builtIn.note",
                        "Clear English instructions only. When a part isn’t clear it says which, and makes no job. Build a module, and goals that take planning, need a model."),
                x, at + 8.0F, w, 12.5F, 18.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        return at + 24.0F;
    }

    private void refresh(TellJello tell) {
        if (tell.refreshOllamaModels(list -> {
            this.ollamaProblem = list.failure();
            TellFailure failure = list.failure();
            this.ollamaRunning = failure == null || failure.kind() == TellFailure.Kind.NOT_SET_UP ? Boolean.TRUE
                    : failure.kind() == TellFailure.Kind.OFFLINE || failure.kind() == TellFailure.Kind.TIMEOUT ? Boolean.FALSE : null;
        })) {
            this.ollamaAsked = true;
        }
    }

    // ---- The key -----------------------------------------------------------------------------------------------

    /**
     * The key row and its buttons under it (48 below). A saved key shows masked with Check key, Change… and Remove; with
     * none saved (or after Change…) the row takes one: Paste, and in Settings Save.
     */
    void keyRows(Ui6Context ui, TellJello tell, float x, float y, float w, boolean firstUse) {
        TellProvider provider = tell.provider();
        boolean saved = tell.hasKey(provider);
        boolean entry = firstUse || !saved || this.changing;
        boolean optional = provider == TellProvider.OPENAI;
        String title = JelloText.t("ai.tell.set.key", "API key");
        String sub;
        if (saved && !entry) {
            sub = tell.maskedKey(provider) + " · " + (optional
                    ? JelloText.t("ai.tell.set.key.optional", "optional (LM Studio needs none)")
                    : JelloText.t("ai.tell.set.key.kept", "kept in {0}", tell.keyStoreName()));
        } else if (optional) {
            sub = JelloText.t("ai.tell.set.key.optionalSub", "Optional (LM Studio needs none)");
        } else {
            sub = JelloText.t("ai.tell.set.key.paste", "From the Claude Console; kept in {0}", tell.keyStoreName());
        }

        float fx = x + w - FIELD_W;
        TellUi.row(ui, x, y, (entry ? fx - x : w - 140.0F) - 20.0F, title, sub);
        if (entry) {
            String placeholder = saved ? JelloText.t("ai.tell.set.key.saved", "Saved: {0} · paste to replace", tell.maskedKey(provider))
                    : JelloText.t("ai.tell.set.key.placeholder", "Paste your key");
            this.key.draw(ui, fx, y + 2.0F, FIELD_W, 38.0F, provider, placeholder, 15.0F);
        } else {
            String chip = this.checking ? JelloText.t("ai.tell.set.key.checking", "Checking…")
                    : this.keyWorks == null ? null
                    : this.keyWorks ? JelloText.t("ai.tell.set.key.works", "Key works")
                    : this.keyProblem != null ? this.keyProblem : JelloText.t("ai.tell.set.key.refused", "Key not accepted");
            if (chip != null) {
                AiKit.Chip kind = this.checking ? AiKit.Chip.NEU : Boolean.TRUE.equals(this.keyWorks) ? AiKit.Chip.OK : AiKit.Chip.BAD;
                float cw = AiKit.chipWidth(ui, chip, true, 12.0F);
                AiKit.chip(ui, chip, kind, true, x + w - cw, y + 9.0F, 24.0F, 12.0F);
            }
        }

        AiKit.Flow flow = new AiKit.Flow(x, y + 45.0F, 8.0F);
        if (!entry) {
            if (flow.button(ui, AiKit.part(this, "check"), AiKit.Btn.SEC, JelloText.t("ai.tell.set.key.check", "Check key"), null, true,
                    !tell.sending())) {
                this.check(tell);
            }
            if (flow.button(ui, AiKit.part(this, "change"), AiKit.Btn.SEC, JelloText.t("ai.tell.set.key.change", "Change…"), null, true, true)) {
                this.changing = true;
                this.key.clear();
                this.key.focus(ui);
            }
            if (flow.button(ui, AiKit.part(this, "remove"), AiKit.Btn.DAN, JelloText.t("ai.tell.set.key.remove", "Remove"), null, true, true)) {
                tell.removeKey(provider);
                this.keyWorks = null;
                this.keyProblem = null;
            }
            return;
        }

        if (flow.button(ui, AiKit.part(this, "paste"), AiKit.Btn.SEC, JelloText.t("ai.tell.set.key.pasteButton", "Paste"), null, true, true)) {
            this.key.paste();
        }
        if (!firstUse && flow.button(ui, AiKit.part(this, "save"), AiKit.Btn.PRI, JelloText.t("ai.tell.set.key.save", "Save"), null, true,
                !this.key.isEmpty())) {
            this.saveKey(tell);
        }
        if (this.changing && flow.button(ui, AiKit.part(this, "cancel"), AiKit.Btn.GHOST, JelloText.t("ai.tell.cancel", "Cancel"), null, true, true)) {
            this.changing = false;
            this.key.clear();
        }
        if (provider == TellProvider.ANTHROPIC && !this.changing
                && flow.button(ui, AiKit.part(this, "get"), AiKit.Btn.GHOST, JelloText.t("ai.tell.set.key.get", "Get a key ›"), null, true, true)) {
            TellUi.open(TellUi.GET_KEY_URL);
        }
    }

    /** Saves the pasted key for the current provider; true when it was saved (or nothing was pasted). */
    boolean saveKey(TellJello tell) {
        if (this.key.isEmpty()) {
            return true;
        }
        boolean saved = tell.setKey(tell.provider(), this.key.key());
        if (saved) {
            this.key.clear();
            this.changing = false;
            this.keyWorks = null;
            this.keyProblem = null;
        }
        return saved;
    }

    /** Check key: asks the provider whether it takes the saved key (free). */
    void check(TellJello tell) {
        // Set first: the answer may come back before checkKey returns.
        this.checking = true;
        if (!tell.checkKey(result -> {
            this.checking = false;
            this.keyWorks = result.accepted();
            this.keyProblem = result.failure() != null ? result.failure().title() : null;
        })) {
            this.checking = false;
        }
    }

    // ---- Inventory and the cap ---------------------------------------------------------------------------------

    void inventoryRow(Ui6Context ui, TellJello tell, float x, float y, float w, String sub) {
        TellSettings settings = tell.settings();
        boolean on = TellUi.toggleRow(ui, AiKit.part(this, "inventory"), x, y, w,
                JelloText.t("ai.tell.set.inventory", "Send an inventory summary"), sub, settings.inventory());
        if (on != settings.inventory()) {
            settings.setInventory(on);
        }
    }

    /** "Spending cap" with its drop-down ("$1.00 per session"), or "Free" for Ollama. */
    void capRow(Ui6Context ui, TellJello tell, float x, float y, float w, String sub) {
        if (!tell.provider().paid()) {
            TellUi.row(ui, x, y, w - 80.0F, JelloText.t("ai.tell.set.cap", "Spending cap"),
                    tell.provider() == TellProvider.BUILT_IN ? JelloText.t("ai.tell.set.cap.builtIn", "None needed: Jello reads your words itself.")
                            : JelloText.t("ai.tell.set.cap.free", "None needed: Ollama runs on this computer and costs nothing."));
            ui.textMiddle(AiLook.ui(), JelloText.t("ai.tell.set.cap.freeWord", "Free"), x + w, y + 21.0F, 15.0F, AiLook.muted(),
                    Ui6Canvas.Align.RIGHT);
            return;
        }

        float dw = 190.0F;
        float sw = w - dw - 30.0F;
        TellUi.row(ui, x, y, 0.0F, JelloText.t("ai.tell.set.cap", "Spending cap"), "");
        AiKit.para(ui, sub, x, y + 23.0F, sw, 12.5F, 16.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        if (TellUi.dropdown(ui, AiKit.part(this, "cap"), x + w - dw, y + 2.0F, dw, capChoice(tell.settings().spendCap()))) {
            this.capOpen = !this.capOpen;
        }
        this.capX = x + w - dw;
        this.capY = y + 2.0F;
    }

    /** The cap's list of choices, over everything else; call it last. */
    void menus(Ui6Context ui, TellJello tell) {
        if (!this.capOpen) {
            return;
        }

        List<Double> caps = TellSettings.CAP_CHOICES;
        String[] items = new String[caps.size() + 1];
        int selected = caps.size();
        Double cap = tell.settings().spendCap();
        for (int i = 0; i < caps.size(); i++) {
            items[i] = capChoice(caps.get(i));
            if (cap != null && Math.abs(caps.get(i) - cap) < 0.001) {
                selected = i;
            }
        }
        items[caps.size()] = TellJello.capText(null);
        float h = 12.0F + items.length * 38.0F;
        float y = this.capY + 42.0F + h > ui.height() - 12.0F ? this.capY - 4.0F - h : this.capY + 42.0F;
        int picked = AiKit.menu(ui, AiKit.part(this, "capMenu"), this.capX, y, 190.0F, items, null, selected);
        if (picked >= 0) {
            tell.settings().setSpendCap(picked < caps.size() ? caps.get(picked) : null);
            this.capOpen = false;
        } else if (picked == AiKit.MENU_CLOSED) {
            this.capOpen = false;
        }
    }

    /** "$1.00 per session", or "No cap". */
    static String capChoice(@Nullable Double cap) {
        return cap == null ? TellJello.capText(null) : JelloText.t("ai.tell.set.cap.per", "{0} per session", TellJello.capText(cap));
    }

    /** The last line of "What is sent", for the provider picked. */
    static String keyLine(TellJello tell, boolean firstUse) {
        return switch (tell.provider()) {
            case ANTHROPIC -> firstUse ? JelloText.t("ai.tell.sent.keyAny", "Your key, as a header, only to the provider you picked")
                    : JelloText.t("ai.tell.sent.keyAnthropic", "Your API key, as a header, only to api.anthropic.com");
            case OPENAI -> JelloText.t("ai.tell.sent.keyTo", "Your key, as a header, only to {0}", tell.serviceName());
            case OLLAMA -> JelloText.t("ai.tell.sent.local", "Nothing leaves this computer: Ollama runs here");
            case BUILT_IN -> "";
        };
    }
}
