package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.data.AtlasSettings;
import com.mentalfrostbyte.jello.atlas.seed.SeedFit;
import com.mentalfrostbyte.jello.atlas.seed.SeedMap;
import com.mentalfrostbyte.jello.atlas.seed.SeedVersion;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedStore;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets.ButtonKind;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

/**
 * "World seed" (boards 04, 05 and 09 to 11): the seed and the version land is predicted from, its switches, and whether it
 * fits what the player has explored. Opened from the Predicted land row of Layers.
 */
final class SeedView extends View {
    private static final float FIELD_H = 32;
    private static final float ROW = 45;
    private static final float CHOICE = 33.3F;
    private static @Nullable SeedView last;

    private enum Page {
        PANEL, EDIT, VERSIONS
    }

    private final TextInput input = new TextInput("atlas-seed", () -> JelloText.t("atlas.seed.hint", "Type or paste the seed"), 64, null);
    private Page page = Page.PANEL;
    private boolean wantsFocus;

    private SeedView(AtlasScreen screen) {
        super(screen);
    }

    /** The screen's seed panel (one per screen). */
    static SeedView of(AtlasScreen screen) {
        SeedView view = last;
        if (view == null || view.screen != screen) {
            view = new SeedView(screen);
            last = view;
        }
        return view;
    }

    @Override
    String subtitle() {
        return JelloText.t("atlas.seed.title", "World seed");
    }

    @Override
    void opened() {
        this.page = Page.PANEL;
        this.input.set("");
        this.wantsFocus = true;
    }

    /** Opens the panel with the field to type another seed in. */
    void showEdit() {
        this.screen.show(AtlasScreen.Board.SEED);
        this.page = Page.EDIT;
        this.input.set("");
        this.wantsFocus = true;
    }

    /** Opens the seed panel itself. */
    void showPanel() {
        this.screen.show(AtlasScreen.Board.SEED);
        this.page = Page.PANEL;
    }

    /** Opens the list of versions. */
    void showVersions() {
        this.screen.show(AtlasScreen.Board.SEED);
        this.page = Page.VERSIONS;
    }

    /** The switch in Layers: predicted land on or off, or this panel when something has to be set or read first. */
    void flipLand() {
        SeedMap seed = SeedMap.get();
        if (seed.seed().isEmpty() || seed.banned() || !seed.version().possible()) {
            this.screen.show(AtlasScreen.Board.SEED);
            return;
        }
        seed.choices().land = !seed.choices().land;
        this.screen.atlas.saveSettings();
    }

    // ------------------------------------------------------------------------------------------------ inks

    /** Red words on a light surface. */
    static int dangerText() {
        return Ui6Color.darken(Style.danger(), 0.25F);
    }

    private static int warningText() {
        return Ui6Color.darken(Style.warning(), 0.45F);
    }

    // ------------------------------------------------------------------------------------------------ side

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        OptionalLong seed = SeedMap.get().seed();
        if (this.page == Page.VERSIONS) {
            this.versions(p, x, y, w, h);
            return;
        }
        if (seed.isEmpty() || this.page == Page.EDIT && !SeedMap.get().ownWorld()) {
            this.edit(p, x, y, w, seed.isPresent());
        } else {
            this.panel(p, x, y, w, h, seed.getAsLong());
        }
        SideParts.footer(this.screen, p, x, y, w, h);
    }

    /** Back arrow, title with a chip, and what this is. */
    private void head(Paint p, float x, float y, float w, String title, @Nullable Boolean on, String lead, Runnable back) {
        p.icon("chevleft", x + 13, y + 30, 18, this.screen.hits.hover("seed-back") ? Style.ink() : Style.ink3(), 2);
        this.screen.hits.add("seed-back", x + 8, y + 22, 28, 34).click(back);
        String chip = on == null ? null : on ? JelloText.t("atlas.seed.on", "On") : JelloText.t("atlas.seed.off", "Off");
        boolean green = on != null && on;
        SideParts.title(p, x + 18, y, title, chip, green ? Style.success(0.14F) : Style.wash(0.07F), green ? Style.successText() : Style.ink2());
        text(p, lead, x + 20, y + 65, 13, Style.ink2(), w - 40, 18);
    }

    /** Wrapped light text, its first line centred on {@code cy}; returns where the next line would be. */
    private static float text(Paint p, String text, float x, float cy, float size, int color, float width, float step) {
        float at = cy;
        for (String paragraph : text.split("\n", -1)) {
            for (String line : StorageView.wrap(p, paragraph, size, Paint.Weight.LIGHT, width)) {
                p.mid(line, x, at, size, color, Paint.Weight.LIGHT);
                at += step;
            }
            if (paragraph.isEmpty()) {
                at += step;
            }
        }
        return at;
    }

    private void toLayers() {
        this.screen.show(AtlasScreen.Board.LAYERS);
    }

    private void toPanel() {
        this.page = Page.PANEL;
    }

    // ------------------------------------------------------------------------------------------------ the panel

    private void panel(Paint p, float x, float y, float w, float h, long value) {
        SeedMap seed = SeedMap.get();
        AtlasSettings.Predicted choices = seed.choices();
        SeedMap.State state = seed.state(this.screen.dim);
        boolean shown = state == SeedMap.State.SHOWN || state == SeedMap.State.STARTING;
        this.head(p, x, y, w, JelloText.t("atlas.seed.title", "World seed"), shown,
                JelloText.t("atlas.seed.lead", "Shows land you haven’t explored yet, worked out from the seed."), this::toLayers);
        float left = x + 20;
        float width = w - 40;

        this.screen.widgets.section(p, JelloText.t("atlas.seed.seed", "Seed"), left, y + 111);
        this.box(p, left, y + 121, width);
        String number = value < 0 ? "−" + Long.toUnsignedString(-value) : Long.toString(value);
        p.mid(number, left + inset(), y + 137, 13.5F, Style.ink(), Paint.Weight.LIGHT);
        if (!SeedMap.get().ownWorld()) {
            String change = JelloText.t("atlas.seed.change", "Change");
            float bw = p.textWidth(change, 12, Paint.Weight.MEDIUM) + 22;
            this.screen.widgets.button(p, "seed-change", left + width - bw - 5, y + 126, bw, 22, null, change, ButtonKind.TONAL, this::showEdit);
        }
        text(p, JelloText.t("atlas.seed.kept", "Kept on this computer. Jello never sends it anywhere."), left, y + 165, 10.5F, Style.ink3(), width, 14);

        this.screen.widgets.section(p, JelloText.t("atlas.seed.madeIn", "World made in"), left, y + 195);
        this.box(p, left, y + 205, width);
        boolean hover = this.screen.hits.hover("seed-version");
        p.mid(seed.version().label(), left + inset(), y + 221, 13.5F, Style.ink(), Paint.Weight.LIGHT);
        p.icon("down", left + width - 24, y + 213, 14, hover ? Style.ink() : Style.ink3(), 2);
        this.screen.hits.add("seed-version", left, y + 205, width, FIELD_H).click(() -> this.page = Page.VERSIONS);
        float at = text(p, this.runs(), left, y + 249, 10.5F, Style.ink3(), width, 14) - 3;

        SeedFit.Result fit = choices.land ? seed.fit(this.screen.dim) : null;
        float bottom = y + h - 55;
        switch (state) {
            case BANNED -> this.note(p, left, at, width, Look.WARNING, JelloText.t("atlas.seed.banned.title", "Off on this server"),
                    JelloText.t("atlas.seed.banned.body",
                            "This server doesn’t allow minimaps, so Jello Legit keeps predicted land off here.\n\nYour explored map works as always."), null, null);
            case TOO_OLD -> this.note(p, left, at, width, Look.WARNING, JelloText.t("atlas.seed.tooOld.title", "Can’t predict this version"),
                    JelloText.t("atlas.seed.tooOld.body",
                            "Jello can work out land made by {0} or newer. It shows nothing here, so you never get a map of the wrong world.\n\nYour explored map works as always.",
                            SeedVersion.oldest()), null, null);
            case WRONG -> {
                boolean own = SeedMap.get().ownWorld();
                this.note(p, left, at, width, Look.DANGER, JelloText.t("atlas.seed.doesnt.title", "This doesn’t fit your map"),
                        own ? JelloText.t("atlas.seed.doesnt.ownBody",
                                "Only {0} of the {1} chunks Jello checked match. This land was made in another version. Amplified worlds, large biomes and worlds changed by data packs don’t fit either. Predicted land stays hidden.",
                                fit.matched(), fit.checked())
                                : JelloText.t("atlas.seed.doesnt.body",
                                "Only {0} of the {1} chunks Jello checked match. The seed is wrong, or this land was made before {2}. Amplified worlds, large biomes and worlds changed by data packs don’t fit either. Predicted land stays hidden.",
                                fit.matched(), fit.checked(), SeedVersion.oldest()),
                        own ? JelloText.t("atlas.seed.changeVersion", "Change version") : JelloText.t("atlas.seed.changeSeed", "Change seed"),
                        own ? this::showVersions : this::showEdit);
            }
            case NONE -> {
                at = this.note(p, left, at, width, Look.INFO, JelloText.t("atlas.seed.none.title", "Not in this dimension"),
                        JelloText.t("atlas.seed.none.body", "Jello predicts the Overworld, the Nether and the End."), null, null) + 6;
                this.switches(p, left, at, width, choices);
            }
            case NO_SEED, OFF, STARTING, SHOWN -> {
                SeedFit.Verdict verdict = fit == null ? null : fit.verdict();
                if (state == SeedMap.State.SHOWN && verdict == SeedFit.Verdict.TOO_LITTLE) {
                    at = this.note(p, left, at, width, Look.INFO, JelloText.t("atlas.seed.unchecked.title", "Not checked yet"),
                            JelloText.t("atlas.seed.unchecked.body",
                                    "Explore a little more and Jello checks the seed against your map. Until then, predicted land could be wrong."), null, null) + 6;
                } else if (state == SeedMap.State.SHOWN && verdict == SeedFit.Verdict.PART) {
                    at = this.note(p, left, at, width, Look.WARNING, JelloText.t("atlas.seed.part.title", "Only part of it fits"),
                            JelloText.t("atlas.seed.part.body",
                                    "{0} of the {1} chunks Jello checked match. The rest may be older land, or changed by players. Predicted land is shown, but some of it could be wrong.",
                                    fit.matched(), fit.checked()), JelloText.t("atlas.seed.changeVersion", "Change version"), this::showVersions) + 6;
                } else {
                    p.rect(left, at + 9, width, 1, Style.divider());
                    at += 16;
                }
                at = this.switches(p, left, at, width, choices) + 10;
                if (state == SeedMap.State.SHOWN && verdict == SeedFit.Verdict.FITS) {
                    at = this.note(p, left, at, width, Look.SUCCESS, JelloText.t("atlas.seed.fits.title", "Fits your map"),
                            JelloText.t("atlas.seed.fits.body", "The seed matches {0} of the {1} chunks Jello checked.", fit.matched(), fit.checked()), null, null) + 10;
                } else if (state == SeedMap.State.STARTING) {
                    at = this.note(p, left, at, width, Look.INFO, JelloText.t("atlas.seed.checking.title", "Checking the seed"),
                            JelloText.t("atlas.seed.checking.body", "Jello compares it with the map you’ve explored."), null, null) + 10;
                }
                boolean legit = Client.getInstance().clientMode == ClientMode.LEGIT && !SeedMap.get().ownWorld();
                String note = legit ? JelloText.t("atlas.seed.legit",
                        "Jello Legit: Jello knows no rule against maps on this server, but the server may still not allow this. Ask if you aren’t sure.")
                        : JelloText.t("atlas.seed.onlyDrawn",
                        "Predicted land is only drawn. It’s never saved in your map, shared with a party or synced. What you explore always replaces it.");
                if (at + 7 + 14 * StorageView.wrap(p, note, 10.5F, Paint.Weight.LIGHT, width).size() < bottom) {
                    text(p, note, left, at + 7, 10.5F, Style.ink3(), width, 14);
                }
            }
        }
    }

    /** What version the world runs on now. */
    private String runs() {
        SeedMap seed = SeedMap.get();
        String says = seed.serverSays();
        if (says != null) {
            return JelloText.t("atlas.seed.serverRuns", "The server says it runs {0}.", says);
        }
        return SeedMap.get().ownWorld() ? JelloText.t("atlas.seed.gameIs", "Your game is {0}.", seed.gameVersion())
                : JelloText.t("atlas.seed.serverSilent", "The server doesn’t say its version. Your game plays as {0}.", seed.gameVersion());
    }

    /** The two switches; returns the bottom. */
    private float switches(Paint p, float left, float top, float width, AtlasSettings.Predicted choices) {
        float at = top;
        this.toggle(p, "seed-land", left, at, width, JelloText.t("atlas.seed.land", "Predicted land"),
                JelloText.t("atlas.seed.landSub", "Land, water and height. No trees or buildings."), choices.land, () -> {
                    choices.land = !choices.land;
                    this.screen.atlas.saveSettings();
                });
        at += ROW;
        if (SeedMap.get().hasStructures()) {
            p.push();
            p.alpha(choices.land ? 1 : 0.45F); // they are drawn on predicted land
            this.toggle(p, "seed-structures", left, at, width, JelloText.t("atlas.seed.structures", "Predicted structures"),
                    JelloText.t("atlas.seed.structuresSub", "Villages, temples and more. Some may be missing."), choices.structures, () -> {
                        choices.structures = !choices.structures;
                        this.screen.atlas.saveSettings();
                    });
            p.pop();
            at += ROW;
        }
        return at;
    }

    private void toggle(Paint p, String id, float left, float top, float width, String name, String sub, boolean on, Runnable flip) {
        p.mid(name, left, top + 14, 13.5F, Style.ink(), Paint.Weight.LIGHT);
        // a little smaller rather than cut
        float room = width - 38;
        float size = Math.max(9.5F, Math.min(10.5F, 10.5F * room / Math.max(1, p.textWidth(sub, 10.5F, Paint.Weight.LIGHT))));
        p.mid(p.fit(sub, size, Paint.Weight.LIGHT, room), left, top + 31, size, Style.ink3(), Paint.Weight.LIGHT);
        if (JelloUi.isUi6()) {
            this.screen.widgets.toggle(p, id, left + width, top + 21, on, flip);
        } else {
            StorageView.of(this.screen).check(p, id, left + width - 11, top + 21, on, flip);
        }
    }

    /** A field's box: white with rounded corners, or the Jello 5 look's line under it. */
    private void box(Paint p, float x, float y, float w) {
        if (JelloUi.isUi6()) {
            p.round(x, y, w, FIELD_H, 10, Style.card(), 1, Style.divider());
        } else {
            p.rect(x, y + FIELD_H - 1, w, 1, Style.wash(0.28F));
        }
    }

    private static float inset() {
        return JelloUi.isUi6() ? 12 : 1.5F;
    }

    // ------------------------------------------------------------------------------------------------ boxes

    private enum Look {
        SUCCESS, INFO, WARNING, DANGER
    }

    /** A coloured box with a title, some words and perhaps a button; returns its bottom. */
    private float note(Paint p, float x, float y, float w, Look look, String title, String body, @Nullable String button, @Nullable Runnable action) {
        int lines = 0;
        for (String paragraph : body.split("\n", -1)) {
            lines += Math.max(1, StorageView.wrap(p, paragraph, 11.5F, Paint.Weight.LIGHT, w - 24).size());
        }
        float h = 33 + lines * 16 + (button == null ? 9 : 41);
        int fill = switch (look) {
            case SUCCESS -> Style.success(0.14F);
            case INFO -> Style.accent(0.12F);
            case WARNING -> Ui6Color.withAlpha(Style.warning(), 0.16F);
            case DANGER -> Style.danger(0.12F);
        };
        int ink = switch (look) {
            case SUCCESS -> Style.successText();
            case INFO -> Style.accentText();
            case WARNING -> warningText();
            case DANGER -> dangerText();
        };
        p.round(x, y, w, h, 12, fill);
        float tx = x + 12;
        if (look != Look.INFO) {
            p.icon(look == Look.SUCCESS ? "check" : "alert", tx, y + 11.5F, 15, ink, 2);
            tx += 22;
        }
        p.mid(p.fit(title, 13, Paint.Weight.MEDIUM, x + w - 12 - tx), tx, y + 19, 13, ink, Paint.Weight.MEDIUM);
        text(p, body, x + 12, y + 39, 11.5F, Style.ink2(), w - 24, 16);
        if (button != null) {
            this.screen.widgets.button(p, "seed-note:" + look, x + 12, y + h - 35, 24, null, button,
                    look == Look.DANGER ? ButtonKind.PRIMARY : ButtonKind.SECONDARY, action);
        }
        return y + h;
    }

    // ------------------------------------------------------------------------------------------------ setting the seed

    private void edit(Paint p, float x, float y, float w, boolean has) {
        float left = x + 20;
        float width = w - 40;
        this.head(p, x, y, w, JelloText.t("atlas.seed.title", "World seed"), null,
                JelloText.t("atlas.seed.setupLead", "Add the world’s seed to see land before you get there."), has ? this::toPanel : this::toLayers);
        this.screen.widgets.section(p, JelloText.t("atlas.seed.seed", "Seed"), left, y + 111);
        if (this.wantsFocus) {
            this.wantsFocus = false;
            this.screen.focus(this.input);
        }
        if (JelloUi.isUi6()) {
            this.input.draw(p, this.screen.kit, left, y + 121, width, FIELD_H);
        } else {
            Ui6TextField.Bare look = new Ui6TextField.Bare(Ui6Context.light(), 13.5F, Style.ink(), Style.ink3(), Style.accent(), Style.accent(0.25F));
            p.kit(this.screen.kit, () -> {
                Ui6TextField.bareInput(this.screen.kit, this.input.id(), this.input.model, left + 1.5F, y + 121, width - 3, FIELD_H, look);
                Ui6TextField.bareDraw(this.screen.kit, this.input.id(), this.input.model, left + 1.5F, y + 121, width - 3, FIELD_H,
                        JelloText.t("atlas.seed.hint", "Type or paste the seed"), look);
                return null;
            });
            p.rect(left, y + 121 + FIELD_H - 1, width, 1, this.screen.isFocused(this.input) ? Style.accent() : Style.wash(0.28F));
        }

        String typed = this.input.text().strip();
        Runnable use = () -> {
            OptionalLong seed = SeedStore.parse(typed);
            if (!typed.isEmpty() && seed.isPresent()) {
                SeedMap.get().use(seed.getAsLong());
                this.input.set("");
                this.screen.focus(null);
                this.page = Page.PANEL;
            }
        };
        p.push();
        p.alpha(typed.isEmpty() ? 0.45F : 1);
        this.screen.widgets.button(p, "seed-use", left, y + 167, 30, null, JelloText.t("atlas.seed.use", "Use this seed"), ButtonKind.PRIMARY, use);
        p.pop();
        if (this.input.submitted()) {
            use.run();
        }

        String title = JelloText.t("atlas.seed.where.title", "Where do I find it?");
        String body = JelloText.t("atlas.seed.where.body",
                "Servers don’t tell players their seed. Ask the owner, or use /seed if you’re allowed to.\n\nIn your own worlds Jello already knows it.");
        int lines = 0;
        for (String paragraph : body.split("\n", -1)) {
            lines += Math.max(1, StorageView.wrap(p, paragraph, 11.5F, Paint.Weight.LIGHT, width - 24).size());
        }
        float boxH = 42 + lines * 16;
        p.round(left, y + 217, width, boxH, 12, Style.accent(0.12F));
        p.mid(title, left + 12, y + 236, 12.5F, Style.ink(), Paint.Weight.MEDIUM);
        text(p, body, left + 12, y + 256, 11.5F, Style.ink2(), width - 24, 16);
        text(p, JelloText.t("atlas.seed.stays", "The seed stays on this computer. Jello never sends it anywhere."), left,
                Math.max(y + 380, y + 217 + boxH + 20), 10.5F, Style.ink3(), width, 14);
    }

    // ------------------------------------------------------------------------------------------------ versions

    private void versions(Paint p, float x, float y, float w, float h) {
        SeedMap seed = SeedMap.get();
        float left = x + 20;
        float width = w - 40;
        this.head(p, x, y, w, JelloText.t("atlas.seed.madeIn", "World made in"), null,
                JelloText.t("atlas.seed.versionsLead", "Pick the version that made this land. It can be older than the version the server runs."), this::toPanel);
        SeedVersion chosen = seed.version();
        SeedVersion likely = seed.suggested();
        List<SeedVersion> rows = new ArrayList<>();
        SeedVersion older = null;
        for (SeedVersion version : SeedVersion.values()) {
            if (version.possible()) {
                rows.add(version);
            } else if (older == null) {
                older = version;
            }
        }
        float at = y + 106;
        for (SeedVersion version : rows) {
            this.choice(p, x + 13, at, w - 26, "seed-v:" + version.name(), version.label(), version == chosen, version == likely, "", () -> seed.pick(version));
            at += CHOICE;
        }
        if (older != null) {
            SeedVersion first = older;
            this.choice(p, x + 13, at, w - 26, "seed-v:older", first.orOlder(), !chosen.possible(), !likely.possible(),
                    JelloText.t("atlas.seed.notPossible", "Not possible"), () -> seed.pick(likely.possible() ? first : likely));
            at += CHOICE;
        }

        String about = JelloText.t("atlas.seed.versionsAbout",
                "Updating a server keeps the old land. Land nobody has been to yet is made by the version it runs now, so one world can have both.");
        float boxH = 20 + 16 * StorageView.wrap(p, about, 11.5F, Paint.Weight.LIGHT, width - 24).size();
        at += 8;
        p.round(left, at, width, boxH, 12, Style.accent(0.12F));
        text(p, about, left + 12, at + 18, 11.5F, Style.ink2(), width - 24, 16);
        at += boxH + 16;
        this.screen.widgets.button(p, "seed-v-done", left, Math.min(at, y + h - 40), 30, null, JelloText.t("atlas.seed.done", "Done"), ButtonKind.PRIMARY, this::toPanel);
    }

    /** One version of the list. */
    private void choice(Paint p, float x, float y, float w, String id, String name, boolean on, boolean likely, String tail, Runnable pick) {
        if (on || this.screen.hits.hover(id)) {
            p.round(x, y, w, CHOICE, 8, on ? Style.accent(0.12F) : Style.wash(0.04F));
        }
        float cy = y + CHOICE / 2;
        if (on) {
            p.circle(x + 16.5F, cy, 7.3F, Style.accent());
            p.circle(x + 16.5F, cy, 2.7F, Style.card());
        } else {
            p.ring(x + 16.5F, cy, 6.7F, 1.3F, Style.wash(0.3F));
        }
        float nameW = p.mid(name, x + 33, cy, 12.8F, Style.ink(), Paint.Weight.LIGHT);
        if (likely) {
            String text = JelloText.t("atlas.seed.likely", "Likely");
            float tw = p.textWidth(text, 10, Paint.Weight.MEDIUM) + 12;
            p.round(x + 42 + nameW, cy - 8, tw, 16, 8, Style.accent(0.14F));
            p.mid(text, x + 42 + nameW + tw / 2, cy, 10, Style.accentText(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
        }
        p.mid(tail, x + w - 9, cy, 10.5F, Style.ink3(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
        this.screen.hits.add(id, x, y, w, CHOICE).click(pick);
    }

    // ------------------------------------------------------------------------------------------------ pane

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        MapPane.Options options = new MapPane.Options();
        options.buttons = true;
        this.screen.map.draw(p, x, y, w, h, options);
    }

    // ------------------------------------------------------------------------------------------------ dev

    /** Types into the field (screenshot scenarios). */
    void type(String text) {
        this.input.set(text);
    }
}
