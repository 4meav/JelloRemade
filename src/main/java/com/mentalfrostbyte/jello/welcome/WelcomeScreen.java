package com.mentalfrostbyte.jello.welcome;

import com.mentalfrostbyte.jello.features.BuiltInFeature;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Dialog;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.welcome.WelcomeKit.Button;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * "Welcome to Jello 6": the first-run tour over the main menu, on UI 6 in either style. A board with the step's words on
 * the left, its choices on the right and Back / Continue below. Escape asks before skipping; earlier dots lead back.
 */
public final class WelcomeScreen extends Ui6Screen {
    private static final float WIDTH = 1440.0F;
    private static final float HEIGHT = 860.0F;
    static final float SIDE = 420.0F;
    static final float FOOTER = 88.0F;

    enum Step {
        WELCOME, LOOK, SETUP, HUD, NETWORK, REPLAY, SHORTCUTS, DONE
    }

    /**
     * What the tour is about.
     *
     * @param account  the player's name
     * @param signIn   the player is signed in with an account Jello Network accepts
     * @param firstRun the tour opened by itself
     * @param fresh    a new install; else an update from Jello 5.1
     * @param older    a 5.1 setup in another folder that can be imported, or null
     * @param kept     the setup this folder already had, or null
     * @param party    names for the HUD preview's party card (made-up ones, in captures only), or null
     */
    record Facts(String account, boolean signIn, boolean firstRun, boolean fresh, SetupImport.@Nullable Found older,
                 SetupImport.@Nullable Found kept, @Nullable List<String> party) {
    }

    private record Page(int visit) {
    }

    final Facts facts;
    WelcomeDraft draft;
    final List<Step> steps = new ArrayList<>();
    /** The parts of the older setup that are ticked. */
    final Set<SetupImport.Item> chosen = EnumSet.noneOf(SetupImport.Item.class);
    /** The parts that were imported, null until Import was pressed. */
    @Nullable Set<SetupImport.Item> imported;
    boolean capturingKey;
    boolean askSkip;

    private final @Nullable Screen parent;
    private int index;
    private int visit;
    /** The focus was moved with Tab: Enter is then for what it is on. A click leaves focus behind that is not shown. */
    private boolean tabbed;

    WelcomeScreen(Facts facts, @Nullable Screen parent) {
        super(Component.literal(JelloText.t("welcome.welcome.title", "Welcome to Jello 6")));
        this.facts = facts;
        this.parent = parent;
        this.draft = WelcomeDraft.read(facts.firstRun(), facts.fresh());
        this.steps.add(Step.WELCOME);
        this.steps.add(Step.LOOK);
        if (facts.older() != null || facts.kept() != null) {
            this.steps.add(Step.SETUP);
        }

        this.steps.add(Step.HUD);
        // Jello Orbit and Jello Studio can be turned off in Jello Settings: then the tour skips their steps.
        if (BuiltInFeature.ORBIT.isEnabled()) {
            this.steps.add(Step.NETWORK);
        }
        if (BuiltInFeature.STUDIO.isEnabled()) {
            this.steps.add(Step.REPLAY);
        }
        this.steps.addAll(List.of(Step.SHORTCUTS, Step.DONE));
        if (facts.older() != null) {
            this.chosen.addAll(facts.older().items());
        }
    }

    Step step() {
        return this.steps.get(this.index);
    }

    /** 1 for the first step. */
    int number() {
        return this.index + 1;
    }

    void go(Step step) {
        int at = this.steps.indexOf(step);
        if (at >= 0) {
            this.go(at);
        }
    }

    private void go(int at) {
        this.index = at;
        this.visit++;
        this.capturingKey = false;
    }

    void next() {
        if (this.index + 1 < this.steps.size()) {
            this.go(this.index + 1);
        } else {
            this.finish();
        }
    }

    private void back() {
        if (this.index > 0) {
            this.go(this.index - 1);
        }
    }

    /** Imports what is ticked, at once: the next steps show the setup as it now is. */
    void importSetup() {
        SetupImport.Found older = this.facts.older();
        if (older == null || this.chosen.isEmpty()) {
            return;
        }

        this.imported = SetupImport.apply(older, this.chosen);
        this.draft.readHud(false);
        this.next();
    }

    /** True when the HUD on screen is the player's own, brought or kept from Jello 5.1. */
    boolean keptHud() {
        return !this.facts.fresh() || this.imported != null && !this.imported.isEmpty();
    }

    private boolean offeringImport() {
        return this.step() == Step.SETUP && this.facts.older() != null && this.imported == null;
    }

    private void finish() {
        this.draft.apply();
        this.close();
    }

    private void skip() {
        this.draft.skip(this.facts.firstRun());
        this.close();
    }

    /** Finished or skipped: either way it has been seen. */
    private void close() {
        UxStore.setWelcomeSeen(true);
        this.minecraft.gui.setScreen(this.parent);
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** 1 logical unit, or less when the window cannot hold the board. */
    @Override
    protected float density() {
        return Math.min(1.0F, Math.min(Ui6Scale.logicalWidth() / (WIDTH + 48.0F),
                Ui6Scale.logicalHeight() / (HEIGHT + 48.0F)));
    }

    @Override
    protected void draw(Ui6Context ui) {
        float px = Math.round((ui.width() - WIDTH) * 0.5F);
        float py = Math.round((ui.height() - HEIGHT) * 0.5F);
        Ui6Canvas c = ui.canvas();
        WelcomeArt.background(ui);
        ui.text(WelcomeKit.light(), "Jello", 24.0F, 18.0F, 34.0F, 0xF2FFFFFF);
        if (py + HEIGHT + 50.0F <= ui.height()) {
            ui.textMiddle(WelcomeKit.body(), JelloText.t("welcome.tour", "Jello Remade · welcome tour"), ui.width() * 0.5F, ui.height() - 30.0F, 14.0F,
                    0xCCFFFFFF, Ui6Canvas.Align.CENTER);
        }

        float radius = WelcomeKit.radius("panel");
        c.shadow(px, py, WIDTH, HEIGHT, radius, Ui6Tokens.shadow("welcome"));
        c.roundRect(px, py, WIDTH, HEIGHT, radius, WelcomeKit.color("panel"), 1.0F, WelcomeKit.color("panelBorder"));

        float body = HEIGHT - FOOTER;
        c.push();
        c.clip(px, py, SIDE, body);
        c.gradientV(px, py, SIDE + radius * 2.0F, body + radius * 2.0F, radius, WelcomeKit.color("sideTop"),
                WelcomeKit.color("sideBottom"));
        c.pop();
        c.push();
        c.clip(px, py + body, WIDTH, FOOTER);
        c.roundRect(px, py + body - radius, WIDTH, FOOTER + radius, radius, WelcomeKit.color("footer"));
        c.pop();
        c.rect(px, py + body, WIDTH, 1.0F, WelcomeKit.color("line"));

        float shown = ui.anim.appear(new Page(this.visit), 0, true, Ui6Tokens.spring("snappy"));
        c.push();
        c.opacity(shown);
        c.translate((1.0F - shown) * 14.0F, 0.0F);
        WelcomePages.side(this, ui, px, py);
        WelcomePages.page(this, ui, px + SIDE + 40.0F, py + 40.0F);
        c.pop();

        this.footer(ui, px, py + body);
        this.skipDialog(ui);
    }

    private void footer(Ui6Context ui, float x, float y) {
        float middle = y + FOOTER * 0.5F;
        if (this.index == 0) {
            String skipLabel = JelloText.t("welcome.footer.skipSetup", "Skip setup");
            float w = WelcomeKit.buttonWidth(ui, skipLabel, Button.TEXT, 0.0F, false);
            if (WelcomeKit.button(ui, "skip", skipLabel, x + 40.0F, middle - 23.0F, w, Button.TEXT, false)) {
                this.askSkip = true;
            }
        } else {
            this.dots(ui, x + 40.0F, middle);
        }

        float right = x + WIDTH - 40.0F;
        switch (this.step()) {
            case WELCOME -> {
                if (this.action(ui, JelloText.t("welcome.footer.continue", "Continue"), right, middle, Button.PRIMARY, 170.0F, true) != null) {
                    this.next();
                }
            }
            case SETUP -> {
                if (this.offeringImport()) {
                    this.importButtons(ui, right, middle);
                } else {
                    this.backAndContinue(ui, right, middle);
                }
            }
            case NETWORK -> {
                if (this.draft.joined || !this.facts.signIn()) {
                    this.backAndContinue(ui, right, middle);
                } else {
                    Float edge = this.action(ui, JelloText.t("welcome.footer.joinOrbit", "Join Orbit"), right, middle, Button.PRIMARY, 230.0F, true);
                    if (edge != null) {
                        this.draft.join = true;
                        this.next();
                        return;
                    }

                    this.declineAndBack(ui, this.lastLeft, middle, () -> this.draft.join = false);
                }
            }
            case REPLAY -> {
                if (this.action(ui, JelloText.t("welcome.footer.continue", "Continue"), right, middle, Button.PRIMARY, 150.0F, true) != null) {
                    this.next();
                    return;
                }

                this.declineAndBack(ui, this.lastLeft, middle, () -> this.draft.buffer = false);
            }
            case DONE -> {
                if (this.action(ui, JelloText.t("welcome.footer.done", "Done"), right, middle, Button.PRIMARY, 150.0F, false) != null) {
                    this.finish();
                    return;
                }

                if (this.action(ui, JelloText.t("welcome.footer.back", "Back"), this.lastLeft - 12.0F, middle, Button.TEXT, 0.0F, false) != null) {
                    this.back();
                }
            }
            default -> this.backAndContinue(ui, right, middle);
        }
    }

    /** The left edge of the button {@link #action} drew last. */
    private float lastLeft;

    /** A footer button whose right edge is at {@code right}. Returns its left edge when pressed, else null. */
    private @Nullable Float action(Ui6Context ui, String label, float right, float middle, Button kind, float minimum,
                                   boolean arrow) {
        float w = WelcomeKit.buttonWidth(ui, label, kind, minimum, arrow);
        this.lastLeft = right - w;
        return WelcomeKit.button(ui, "footer." + label, label, right - w, middle - 23.0F, w, kind, arrow)
                ? right - w : null;
    }

    private void backAndContinue(Ui6Context ui, float right, float middle) {
        if (this.action(ui, JelloText.t("welcome.footer.continue", "Continue"), right, middle, Button.PRIMARY, 150.0F, true) != null) {
            this.next();
            return;
        }

        if (this.action(ui, JelloText.t("welcome.footer.back", "Back"), this.lastLeft - 12.0F, middle, Button.OUTLINE, 100.0F, false) != null) {
            this.back();
        }
    }

    private void declineAndBack(Ui6Context ui, float primaryLeft, float middle, Runnable decline) {
        if (this.action(ui, JelloText.t("welcome.footer.notNow", "Not now"), primaryLeft - 12.0F, middle, Button.OUTLINE, 130.0F, false) != null) {
            decline.run();
            this.next();
            return;
        }

        if (this.action(ui, JelloText.t("welcome.footer.back", "Back"), this.lastLeft - 12.0F, middle, Button.TEXT, 0.0F, false) != null) {
            this.back();
        }
    }

    private void importButtons(Ui6Context ui, float right, float middle) {
        float left = right;
        if (!this.chosen.isEmpty()) {
            String label = JelloText.t("welcome.footer.import", "Import {0}", SetupImport.item(this.chosen.size()));
            if (this.action(ui, label, right, middle, Button.PRIMARY, 190.0F, true) != null) {
                this.importSetup();
                return;
            }

            left = this.lastLeft - 12.0F;
        }

        if (this.action(ui, JelloText.t("welcome.footer.startFresh", "Start fresh"), left, middle, Button.OUTLINE, 140.0F, false) != null) {
            this.next();
            return;
        }

        if (this.action(ui, JelloText.t("welcome.footer.back", "Back"), this.lastLeft - 12.0F, middle, Button.TEXT, 0.0F, false) != null) {
            this.back();
        }
    }

    private void dots(Ui6Context ui, float x, float middle) {
        Ui6Canvas c = ui.canvas();
        float at = x;
        for (int i = 0; i < this.steps.size(); i++) {
            float w = i == this.index ? 28.0F : 8.0F;
            int color = WelcomeKit.color(i == this.index ? "accent" : i < this.index ? "dot" : "dotIdle");
            if (i < this.index) {
                Ui6Input.State state = ui.input.widget("dot" + i, at - 3.0F, middle - 10.0F, w + 6.0F, 20.0F, true);
                if (state.hovered()) {
                    ui.cursor(CursorTypes.POINTING_HAND);
                    c.circle(at + 4.0F, middle, 6.0F, color);
                }

                WelcomeKit.focusRing(ui, state, at, middle - 4.0F, w, 8.0F, 4.0F);
                if (state.clicked()) {
                    this.go(i);
                    return;
                }
            }

            c.roundRect(at, middle - 4.0F, w, 8.0F, 4.0F, color);
            at += w + 7.0F;
        }
    }

    private void skipDialog(Ui6Context ui) {
        Ui6Dialog.show(ui, "welcome.skip", this.askSkip, 460.0F, 220.0F, this::skipContent, () -> this.askSkip = false);
    }

    private void skipContent(Ui6Rect rect) {
        Ui6Context ui = this.ui;
        float x = rect.x() + 28.0F;
        float y = rect.y() + 24.0F;
        ui.canvas().roundRect(rect.x(), rect.y(), rect.w(), rect.h(), WelcomeKit.radius("card"),
                WelcomeKit.color("panel"));
        WelcomeKit.text(ui, WelcomeKit.title(), JelloText.t("welcome.skip.title", "Skip setup?"), x, y, 30.0F, 24.0F, WelcomeKit.color("ink"));
        WelcomeKit.lines(ui, WelcomeKit.body(),
                JelloText.t("welcome.skip.text", "{0} You can run this tour again from Jello settings, About.", this.afterSkip()), x,
                y + 42.0F, rect.w() - 56.0F, 15.0F, 21.0F, WelcomeKit.color("muted"), 4);

        float right = rect.right() - 24.0F;
        float top = rect.bottom() - 70.0F;
        String keepLabel = JelloText.t("welcome.skip.keepGoing", "Keep going");
        float keep = WelcomeKit.buttonWidth(ui, keepLabel, Button.PRIMARY, 140.0F, false);
        if (WelcomeKit.button(ui, "keep", keepLabel, right - keep, top, keep, Button.PRIMARY, false)) {
            this.askSkip = false;
        }

        String skipLabel = JelloText.t("welcome.footer.skipSetup", "Skip setup");
        float skip = WelcomeKit.buttonWidth(ui, skipLabel, Button.OUTLINE, 130.0F, false);
        if (WelcomeKit.button(ui, "confirmSkip", skipLabel, right - keep - 12.0F - skip, top, skip, Button.OUTLINE,
                false)) {
            this.skip();
        }
    }

    /** What the player is left with after Skip. */
    private String afterSkip() {
        if (!this.facts.firstRun()) {
            return JelloText.t("welcome.skip.nothing", "Nothing changes.");
        }

        boolean network = !this.draft.joined;
        boolean replay = !this.draft.recordsAfterSkip();
        String off = network && replay ? JelloText.t("welcome.skip.offBoth", ", Orbit and replay off") : network ? JelloText.t("welcome.skip.offOrbit", ", Orbit off")
                : replay ? JelloText.t("welcome.skip.offReplay", ", replay off") : "";
        return this.keptHud() ? JelloText.t("welcome.skip.keepsSetup", "Jello keeps your setup, with the Jello 6 look{0}.", off)
                : JelloText.t("welcome.skip.keepsDefaults", "Jello keeps its defaults: the Jello 6 look{0}.", off);
    }

    // ------------------------------------------------------------------------------------------------ keys

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        this.tabbed = false;
        return super.mouseClicked(event, doubleClick);
    }

    /**
     * Enter continues and Escape asks to skip. Enter never opts in: on the Network step it moves on and leaves the choice
     * as it is.
     */
    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.capturingKey) {
            this.capturingKey = false;
            if (!event.isEscape()) {
                this.draft.saveKey = InputConstants.getKey(event);
            }

            return true;
        }

        if (event.isCycleFocus()) {
            this.tabbed = true;
        } else if (event.isConfirmation() && !this.tabbed) {
            this.ui.input.clearFocus();
        }

        if (this.ui.input.keyPressed(event)) {
            return true;
        }

        if (event.isEscape()) {
            this.askSkip = !this.askSkip;
            return true;
        }

        if (event.isConfirmation()) {
            if (this.askSkip) {
                this.askSkip = false; // Keep going
            } else if (this.offeringImport()) {
                this.importSetup();
            } else {
                this.next();
            }

            return true;
        }

        return super.keyPressed(event);
    }

    /** The look as picked: live, so the board itself shows it. */
    void pickStyle(JelloUi.Style style) {
        if (JelloUi.style() != style) {
            JelloUi.setStyle(style);
        }
    }
}
