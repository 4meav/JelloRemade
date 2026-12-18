package com.mentalfrostbyte.jello.welcome;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.cosmetics.EmoteWheel;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.studio.StudioEntry;
import com.mentalfrostbyte.jello.studio.StudioPaths;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.welcome.WelcomeKit.Button;
import com.mentalfrostbyte.jello.welcome.WelcomeScreen.Step;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The words and choices of each step: the left column, and the 940 by 692 area beside it. */
final class WelcomePages {
    private static final float WIDE = 940.0F;
    private static final float TALL = 692.0F;
    private static final String[] COUNTS = {"", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight"};
    private static final float CARD = 474.0F;
    private static final int[] LENGTHS = {15, 30, 60, 120, 300};
    private static final String[] LENGTH_LABELS = {"15 s", "30 s", "60 s", "2 min", "5 min"};
    private static final String[] QUALITIES = {"720p", "1080p", "match"};
    private static final String[] QUALITY_LABELS = {"720p", "1080p", "Match game"};

    private WelcomePages() {
    }

    // ------------------------------------------------------------------------------------------------ the left column

    static void side(WelcomeScreen s, Ui6Context ui, float px, float py) {
        float x = px + 40.0F;
        float bottom = py + 860.0F - WelcomeScreen.FOOTER - 36.0F;
        float w = WelcomeScreen.SIDE - 80.0F;
        if (s.step() == Step.WELCOME) {
            welcomeSide(s, ui, x, py, w, bottom);
            return;
        }

        String title;
        String text;
        switch (s.step()) {
            case LOOK -> {
                title = "Choose your look";
                text = "Jello 6 has two looks. Same features, same keys, different style. Click a card to preview it live.";
                WelcomeKit.note(ui, Ui6Icon.SYNC,
                        "You can change this any time from the pause menu, under Jello Options.", x, bottom, w);
            }
            case SETUP -> {
                boolean older = s.facts.older() != null;
                title = older && s.imported == null ? "Bring your setup" : "Your setup is here";
                text = !older
                        ? "Jello Remade uses the same folder as Jello 5.1, so there is nothing to import."
                        : s.imported == null
                        ? "We found your Jello 5.1 setup. Pick what you would like to bring along. Your old files are never changed or deleted."
                        : "Your Jello 5.1 setup was copied in. Your old files were not changed.";
                setupSide(s, ui, x, bottom, w);
            }
            case HUD -> {
                title = "Your HUD";
                text = s.keptHud()
                        ? "Your classic 5.1 layout is kept as it was: watermark, TabGUI, module list, keystrokes and coords. The new pieces slot into the spots that were already there."
                        : "Jello 6 adds five new pieces to the screen. Keep the ones you want; they sit where the eye expects them.";
                WelcomeKit.note(ui, Ui6Icon.GEAR, "Turn any of them on or off later in the ClickGUI.", x, bottom, w);
            }
            case NETWORK -> {
                title = "Jello Orbit";
                text = "Friends, parties, one-click join and cosmetics other Jello users can see. It is optional, and Jello works the same without it.";
                networkSide(s, ui, x, bottom, w);
            }
            case REPLAY -> {
                title = "Instant replay";
                text = "Never miss a great moment. Jello can keep the last minute of play ready, so one key saves it. Skip this and nothing is recorded.";
                replaySide(s, ui, x, bottom, w);
            }
            case SHORTCUTS -> {
                title = "Shortcuts";
                boolean old = s.imported != null && s.imported.contains(SetupImport.Item.BINDS) || !s.facts.fresh();
                text = old ? "These are your keys as they are now. Your 5.1 binds stay yours."
                        : s.facts.firstRun() ? "These are the keys Jello starts with."
                        : "These are your keys as they are now.";
                WelcomeKit.note(ui, Ui6Icon.GEAR, "Change any key later in the Keybind Manager, or from the Spotlight.",
                        x, bottom, w);
            }
            default -> {
                title = "You are all set";
                text = "That is everything. Jello is ready, and your choices are saved the moment you press Done.";
                WelcomeKit.note(ui, Ui6Icon.SYNC,
                        "See this tour again any time: Jello settings, About, Show welcome again.", x, bottom, w);
            }
        }

        Ui6Canvas c = ui.canvas();
        float top = py + 44.0F;
        c.roundRect(x, top, 60.0F, 60.0F, WelcomeKit.radius("icon"), WelcomeKit.color("accent"));
        stepIcon(s, c, x + 30.0F, top + 30.0F);
        WelcomeKit.spaced(ui, WelcomeKit.title(), "STEP " + s.number() + " OF " + s.steps.size(), x, top + 94.0F, 13.0F,
                WelcomeKit.color("accent"));
        WelcomeKit.text(ui, WelcomeKit.title(), title, x, py + 154.0F, 42.0F, 38.0F, WelcomeKit.color("ink"));
        WelcomeKit.lines(ui, WelcomeKit.body(), text, x, py + 212.0F, w, 18.0F, 26.0F, WelcomeKit.color("muted"), 8);
    }

    private static void stepIcon(WelcomeScreen s, Ui6Canvas c, float cx, float cy) {
        int white = 0xFFFFFFFF;
        switch (s.step()) {
            case LOOK -> WelcomeArt.palette(c, cx, cy, white);
            case SETUP -> (s.facts.older() != null && s.imported == null ? Ui6Icon.DOWNLOAD : Ui6Icon.CHECK)
                    .draw(c, cx, cy, 32.0F, white);
            case HUD -> Ui6Icon.LAYERS.draw(c, cx, cy, 32.0F, white);
            case NETWORK -> Ui6Icon.USERS.draw(c, cx, cy, 32.0F, white);
            case REPLAY -> WelcomeArt.replay(c, cx, cy, white);
            case SHORTCUTS -> WelcomeArt.keyboard(c, cx, cy, white);
            default -> Ui6Icon.CHECK.draw(c, cx, cy, 34.0F, white);
        }
    }

    private static void welcomeSide(WelcomeScreen s, Ui6Context ui, float x, float py, float w, float bottom) {
        Ui6Canvas c = ui.canvas();
        Ui6Font light = WelcomeKit.light();
        ui.textMiddle(light, "Jello", x, py + 86.0F, 64.0F, WelcomeKit.color("ink"));
        float badge = x + ui.textWidth(light, "Jello", 64.0F) + 12.0F;
        float badgeW = ui.textWidth(WelcomeKit.title(), "6", 20.0F) + 28.0F;
        c.roundRect(badge, py + 84.0F, badgeW, 30.0F, WelcomeKit.radius("button"), WelcomeKit.color("accent"));
        ui.textMiddle(WelcomeKit.title(), "6", badge + badgeW * 0.5F, py + 99.0F, 20.0F, 0xFFFFFFFF,
                Ui6Canvas.Align.CENTER);
        WelcomeKit.text(ui, WelcomeKit.title(), "Welcome to Jello 6", x, py + 154.0F, 44.0F, 38.0F,
                WelcomeKit.color("ink"));
        WelcomeKit.lines(ui, WelcomeKit.body(),
                "Thanks for installing Jello Remade. A quick tour sets things up the way you like. It takes about a minute, and you can change every choice later.",
                x, py + 214.0F, w, 18.0F, 27.0F, WelcomeKit.color("muted"), 8);
        String promise = s.facts.older() == null
                ? " Nothing is shared and nothing is changed until you finish."
                : " Nothing is shared, and nothing is imported unless you ask.";
        WelcomeKit.note(ui, Ui6Icon.CLOCK, COUNTS[s.steps.size()] + " short steps." + promise, x, bottom, w);
    }

    private static void setupSide(WelcomeScreen s, Ui6Context ui, float x, float bottom, float w) {
        SetupImport.Found setup = s.facts.older() != null ? s.facts.older() : s.facts.kept();
        float y = bottom;
        y -= WelcomeKit.note(ui, Ui6Icon.LOCK,
                "Account sign-ins are never read or imported. Jello uses the account from your launcher.", x, bottom, w)
                + 12.0F;
        if (setup == null) {
            return;
        }

        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y - 76.0F, w, 76.0F, WelcomeKit.radius("row"), 0xFFFFFFFF);
        c.roundRect(x + 16.0F, y - 60.0F, 44.0F, 44.0F, WelcomeKit.radius("tile"), WelcomeKit.color("badge"));
        ui.textMiddle(WelcomeKit.title(), "5.1", x + 38.0F, y - 38.0F, 15.0F, WelcomeKit.color("accent"),
                Ui6Canvas.Align.CENTER);
        ui.textMiddle(WelcomeKit.title(), s.facts.older() != null ? "Jello 5.1 setup found" : "Your Jello 5.1 setup", x + 74.0F, y - 48.0F, 16.0F,
                WelcomeKit.color("ink"));
        String about = (setup.lastUsed().isEmpty() ? "" : "Last used " + setup.lastUsed() + " · ")
                + SetupImport.plural(setup.profiles().size(), "profile");
        ui.textMiddle(WelcomeKit.body(), about, x + 74.0F, y - 27.0F, 13.5F, WelcomeKit.color("muted"));
    }

    private static void networkSide(WelcomeScreen s, Ui6Context ui, float x, float bottom, float w) {
        float y = bottom;
        String note = s.facts.signIn()
                ? "You are already signed in through your launcher. No password is typed into Jello."
                : "Start the game from the Jello launcher with a Microsoft account to use Orbit.";
        y -= WelcomeKit.note(ui, Ui6Icon.LOCK, note, x, bottom, w) + 12.0F;
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y - 68.0F, w, 68.0F, WelcomeKit.radius("row"), 0xFFFFFFFF);
        WelcomeArt.head(c, x + 16.0F, y - 54.0F, 40.0F, 0xC99A74, 0x4A3222, 0x3B5BDB);
        ui.textMiddle(WelcomeKit.title(), c.fit(WelcomeKit.title(), s.facts.account(), 17.0F, w - 110.0F), x + 70.0F,
                y - 44.0F, 17.0F, 0xFF1B1E23);
        ui.textMiddle(WelcomeKit.body(), s.facts.signIn() ? "Minecraft account, from the launcher" : "Not signed in",
                x + 70.0F, y - 23.0F, 13.5F, 0xFF5B626D);
        if (s.facts.signIn()) {
            Ui6Icon.CHECK.draw(c, x + w - 24.0F, y - 34.0F, 20.0F, 0xFF2E9E52);
        }
    }

    /** The buffer as it would run with what is picked: its dot, its length and the save key. */
    private static void replaySide(WelcomeScreen s, Ui6Context ui, float x, float bottom, float w) {
        Ui6Canvas c = ui.canvas();
        float y = bottom - 50.0F;
        c.roundRect(x, y, w, 50.0F, WelcomeKit.radius("row"), WelcomeKit.color("dark"));
        c.circle(x + 21.0F, y + 25.0F, 5.0F, s.draft.buffer ? 0xFF3D99F6 : 0xFF6E7684);
        ui.textMiddle(WelcomeKit.body(), s.draft.buffer ? "Replay buffer · " + length(s.draft.bufferSeconds)
                : "Replay buffer off", x + 38.0F, y + 25.0F, 14.0F, 0xFFFFFFFF);
        String key = saveKey(s);
        float kw = ui.textWidth(WelcomeKit.title(), key, 12.0F) + 16.0F;
        c.roundRect(x + w - 16.0F - kw, y + 15.0F, kw, 20.0F, 5.0F, 0x33FFFFFF);
        ui.textMiddle(WelcomeKit.title(), key, x + w - 16.0F - kw * 0.5F, y + 25.0F, 12.0F, 0xFFFFFFFF,
                Ui6Canvas.Align.CENTER);
    }

    // ------------------------------------------------------------------------------------------------ the pages

    static void page(WelcomeScreen s, Ui6Context ui, float x, float y) {
        switch (s.step()) {
            case WELCOME -> welcome(ui, x, y);
            case LOOK -> look(s, ui, x, y);
            case SETUP -> setup(s, ui, x, y);
            case HUD -> hud(s, ui, x, y);
            case NETWORK -> network(s, ui, x, y);
            case REPLAY -> replay(s, ui, x, y);
            case SHORTCUTS -> shortcuts(s, ui, x, y);
            case DONE -> done(s, ui, x, y);
        }
    }

    private static void heading(Ui6Context ui, String title, @Nullable String sub, float x, float y) {
        WelcomeKit.text(ui, WelcomeKit.title(), title, x, y, 32.0F, 26.0F, WelcomeKit.color("ink"));
        if (sub != null) {
            WelcomeKit.text(ui, WelcomeKit.body(), sub, x, y + 38.0F, 20.0F, 16.0F, WelcomeKit.color("muted"));
        }
    }

    /** A row's name and what it does, centred on {@code middle}. */
    private static void words(Ui6Context ui, String title, String text, float x, float middle, float w) {
        ui.textMiddle(WelcomeKit.title(), title, x, middle - 11.0F, 17.0F, WelcomeKit.color("ink"));
        Ui6Font body = WelcomeKit.body();
        ui.textMiddle(body, ui.canvas().fit(body, text, 14.0F, w), x, middle + 12.0F, 14.0F, WelcomeKit.color("muted"));
    }

    private static void welcome(Ui6Context ui, float x, float y) {
        WelcomeKit.spaced(ui, WelcomeKit.title(), "WHAT IS NEW IN JELLO 6", x, y + 8.0F, 14.0F,
                WelcomeKit.color("accent"));
        WelcomeKit.text(ui, WelcomeKit.title(), "Four big things, ready when you are", x, y + 23.0F, 32.0F, 26.0F,
                WelcomeKit.color("ink"));
        String[][] cards = {
                {"Jello Atlas", "New", "A full-screen map of your world, a better minimap and markers you can see in the game."},
                {"Jello Orbit", "New", "Friends, parties and cosmetics other Jello users can see. Optional, and off until you join."},
                {"Jello Studio", "New", "Instant replay, an editor and video export. Save a great moment with one key."},
                {"A new look", "Your choice", "Pick the classic Jello 5 look or the new Jello 6 look. You can switch any time."}};
        float w = (WIDE - 20.0F) * 0.5F;
        float top = y + 75.0F;
        float h = Math.round((TALL - 75.0F - 20.0F) * 0.5F);
        float r = WelcomeKit.radius("card");
        Ui6Canvas c = ui.canvas();
        for (int i = 0; i < cards.length; i++) {
            float cx = x + (i % 2) * (w + 20.0F);
            float cy = top + (i / 2) * (h + 20.0F);
            c.roundRect(cx, cy, w, h, r, WelcomeKit.color("card"));
            c.push();
            c.clip(cx, cy, w, 150.0F);
            switch (i) {
                case 0 -> WelcomeArt.atlas(ui, cx, cy, w, 150.0F, r);
                case 1 -> WelcomeArt.network(ui, cx, cy, w, 150.0F, r);
                case 2 -> WelcomeArt.studio(ui, cx, cy, w, 150.0F, r);
                default -> WelcomeArt.looks(ui, cx, cy, w, 150.0F, r);
            }

            c.pop();
            WelcomeKit.text(ui, WelcomeKit.title(), cards[i][0], cx + 22.0F, cy + 168.0F, 28.0F, 22.0F,
                    WelcomeKit.color("ink"));
            badge(ui, cards[i][1], cx + 32.0F + ui.textWidth(WelcomeKit.title(), cards[i][0], 22.0F), cy + 182.0F,
                    WelcomeKit.color("badge"), WelcomeKit.color("accent"));
            WelcomeKit.lines(ui, WelcomeKit.body(), cards[i][2], cx + 22.0F, cy + 204.0F, w - 44.0F, 15.5F, 22.5F,
                    WelcomeKit.color("muted"), 3);
        }
    }

    private static void badge(Ui6Context ui, String label, float x, float middle, int fill, int ink) {
        float w = ui.textWidth(WelcomeKit.title(), label, 12.0F) + 20.0F;
        ui.canvas().roundRect(x, middle - 12.0F, w, 24.0F, WelcomeKit.radius("button"), fill);
        ui.textMiddle(WelcomeKit.title(), label, x + w * 0.5F, middle, 12.0F, ink, Ui6Canvas.Align.CENTER);
    }

    private static void look(WelcomeScreen s, Ui6Context ui, float x, float y) {
        heading(ui, "Pick the one that feels right",
                "Both cards show the same HUD and panel. The rest of this tour will use your choice.", x, y);
        Ui6Canvas c = ui.canvas();
        float w = (WIDE - 20.0F) * 0.5F;
        float top = y + 78.0F;
        float r = WelcomeKit.radius("card");
        for (JelloUi.Style style : List.of(JelloUi.Style.JELLO5, JelloUi.Style.JELLO6)) {
            boolean six = style == JelloUi.Style.JELLO6;
            boolean picked = JelloUi.style() == style;
            float cx = x + (six ? w + 20.0F : 0.0F);
            Ui6Input.State state = ui.input.widget("look." + style.id(), cx, top, w, CARD, true);
            if (state.hovered()) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            int edge = picked ? WelcomeKit.color("accent") : state.hovered() ? WelcomeKit.color("outline") : 0;
            c.roundRect(cx, top, w, CARD, r, WelcomeKit.color("card"), 2.0F, edge);
            WelcomeKit.focusRing(ui, state, cx, top, w, CARD, r);
            WelcomeArt.look(ui, six, cx + 16.0F, top + 16.0F, w - 32.0F);

            float middle = top + 409.0F;
            int ring = picked ? WelcomeKit.color("accent") : 0xFF9AA1AC;
            c.ring(cx + 34.0F, middle, 11.0F, 2.0F, ring);
            if (picked) {
                c.circle(cx + 34.0F, middle, 6.0F, ring);
            }

            float left = cx + 60.0F;
            WelcomeKit.text(ui, WelcomeKit.title(), style.label(), left, top + 382.0F, 30.0F, 24.0F,
                    WelcomeKit.color("ink"));
            float after = left + ui.textWidth(WelcomeKit.title(), style.label(), 24.0F) + 10.0F;
            if (six) {
                badge(ui, "Default", after, top + 397.0F, picked ? WelcomeKit.color("badge") : 0xFFE2E2E2,
                        picked ? WelcomeKit.color("accent") : 0xFF555555);
            } else if (picked) {
                badge(ui, "Selected", after, top + 397.0F, WelcomeKit.color("badge"), WelcomeKit.color("accent"));
            }

            WelcomeKit.lines(ui, WelcomeKit.body(), six ? "The new look. Soft glass, rounded shapes and smooth motion."
                            : "The classic 5.1 look. Flat, sharp-edged and light.", left, top + 416.0F, w - 76.0F, 15.0F,
                    21.0F, WelcomeKit.color("muted"), 2);
            if (state.clicked()) {
                s.pickStyle(style);
            }
        }

        float row = top + CARD + 20.0F;
        c.roundRect(x, row, WIDE, 68.0F, WelcomeKit.radius("row"), WelcomeKit.color("tile"));
        WelcomeKit.tile(ui, x + 20.0F, row + 12.0F, 44.0F);
        c.gradientV(x + 30.0F, row + 22.0F, 24.0F, 24.0F, WelcomeKit.radius("tile") > 0.0F ? 7.0F : 0.0F,
                Ui6Color.withAlpha(WelcomeKit.color("accent"), 0.25F),
                Ui6Color.withAlpha(WelcomeKit.color("accent"), 0.75F));
        words(ui, "Glass Tinted", "Gives panels a soft blue tint. Works in both looks.", x + 80.0F, row + 34.0F, 700.0F);
        boolean tinted = WelcomeKit.toggle(ui, "look.tinted", JelloUi.isGlassTinted(), x + WIDE - 20.0F, row + 34.0F);
        if (tinted != JelloUi.isGlassTinted()) {
            JelloUi.setGlassTinted(tinted);
        }
    }

    // ------------------------------------------------------------------------------------------------ the setup

    private static void setup(WelcomeScreen s, Ui6Context ui, float x, float y) {
        SetupImport.Found older = s.facts.older();
        boolean picking = older != null && s.imported == null;
        SetupImport.Found setup = older != null ? older : s.facts.kept();
        if (setup == null) {
            return;
        }

        List<SetupImport.Item> items = new ArrayList<>(s.imported != null ? s.imported : setup.items());
        String count = COUNTS[items.size()].toLowerCase(Locale.ROOT);
        if (picking) {
            boolean all = s.chosen.size() == items.size();
            heading(ui, "What should come with you?", all
                    ? "All " + count + " are ticked. Untick anything you want to start fresh."
                    : SetupImport.plural(s.chosen.size(), "item") + " ticked.", x, y);
            if (WelcomeKit.link(ui, "setup.all", s.chosen.isEmpty() ? "Select all" : "Select none", x + WIDE, y + 16.0F,
                    15.0F, true)) {
                if (s.chosen.isEmpty()) {
                    s.chosen.addAll(items);
                } else {
                    s.chosen.clear();
                }
            }
        } else {
            heading(ui, older != null ? "Your setup came with you" : "Everything is where you left it",
                    older != null ? "These were copied from your Jello 5.1 setup."
                            : "Jello keeps these in the same place, so the update changed none of them.", x, y);
        }

        float top = y + 76.0F;
        for (SetupImport.Item item : items) {
            WelcomeKit.card(ui, x, top, WIDE, 66.0F);
            float left = x + 20.0F;
            if (picking) {
                boolean ticked = s.chosen.contains(item);
                boolean next = Ui6Controls.checkbox(ui, "setup." + item.name(), ticked, left + 3.0F, top + 24.0F);
                if (next != ticked) {
                    if (next) {
                        s.chosen.add(item);
                    } else {
                        s.chosen.remove(item);
                    }
                }
            } else {
                Ui6Icon.CHECK.draw(ui.canvas(), left + 12.0F, top + 33.0F, 22.0F, 0xFF2E9E52);
            }

            WelcomeKit.tile(ui, x + 60.0F, top + 12.0F, 42.0F, switch (item) {
                case MODULES -> Ui6Icon.LAYERS;
                case BINDS -> Ui6Icon.GEAR;
                case HUD -> Ui6Icon.HOME;
                case WAYPOINTS -> Ui6Icon.PIN;
                case FRIENDS -> Ui6Icon.USERS;
            });
            words(ui, item.label, setup.describe(item), x + 118.0F, top + 33.0F, WIDE - 140.0F);
            top += 76.0F;
        }

        WelcomeKit.text(ui, WelcomeKit.body(), older != null
                        ? "Your old files are only read. Account sign-ins are never imported."
                        : "Account sign-ins stay with your launcher.", x, y + TALL - 20.0F, 20.0F, 14.0F,
                WelcomeKit.color("muted"));
    }

    // ------------------------------------------------------------------------------------------------ the HUD

    private static void hud(WelcomeScreen s, Ui6Context ui, float x, float y) {
        boolean kept = s.keptHud();
        heading(ui, kept ? "Your HUD stays exactly as it is" : "Pick your HUD pieces",
                kept ? "Turn the new pieces on or off. Everything else keeps its place."
                        : "Turn the new pieces on or off. You can change them at any time.", x, y);
        WelcomeDraft d = s.draft;
        float top = y + 76.0F;
        d.miniMap = piece(ui, "minimap", 1, "MiniMap 2",
                kept ? "The old minimap spot, top left." : "A live map, top left.", d.miniMap, x, top);
        d.compass = piece(ui, "compass", 2, "Compass strip",
                kept ? "The old compass spot, top centre." : "Directions, top centre.", d.compass, x, top + 84.0F);
        d.markers = piece(ui, "markers", 3, "World markers", "Waypoint tags in the world.", d.markers, x, top + 168.0F);
        d.party = piece(ui, "party", 4, "Party panel", "Your party, beside the screen.", d.party, x, top + 252.0F);
        d.pill = piece(ui, "pill", 5, "Replay pill", "A small light by the watermark.", d.pill, x, top + 336.0F);

        float right = x + WIDE - 552.0F;
        WelcomeArt.hud(ui, right, top, d.miniMap, d.compass, d.markers, d.party, d.pill, saveKey(s), s.facts.party());
        Ui6Canvas c = ui.canvas();
        float legend = top + 334.0F;
        c.roundRect(right, legend - 6.0F, 16.0F, 12.0F, 3.0F, 0x9E0E141E, 1.0F, 0xFF9AA1AC);
        String first = kept ? "Kept from 5.1, untouched" : "Already there";
        ui.textMiddle(WelcomeKit.body(), first, right + 24.0F, legend, 14.0F, WelcomeKit.color("muted"));
        float second = right + 46.0F + ui.textWidth(WelcomeKit.body(), first, 14.0F);
        c.polyline(new float[]{second, legend - 6.0F, second + 16.0F, legend - 6.0F, second + 16.0F, legend + 6.0F,
                second, legend + 6.0F, second, legend - 6.0F}, 2.0F, 4.0F, 3.0F, 0xFF3D99F6);
        ui.textMiddle(WelcomeKit.body(), "New, fills a spot", second + 24.0F, legend, 14.0F, WelcomeKit.color("muted"));

        float box = legend + 24.0F;
        WelcomeKit.card(ui, right, box, 552.0F, 180.0F);
        ui.textMiddle(WelcomeKit.title(), kept ? "Kept exactly as it was" : "Yours to arrange", right + 20.0F,
                box + 24.0F, 16.0F, WelcomeKit.color("ink"));
        List<String> lines = kept
                ? List.of("Watermark and coords", "TabGUI and module list (top right)", "Keystrokes",
                "Every position, size and colour you set")
                : List.of("Turn any piece on or off in the ClickGUI", "Drag and resize pieces in the HUD editor",
                "Switch the whole look in Jello Options", "Nothing here changes how you play");
        for (int i = 0; i < lines.size(); i++) {
            float row = box + 52.0F + i * 24.0F;
            Ui6Icon.CHECK.draw(c, right + 28.0F, row, 15.0F, 0xFF2E9E52);
            ui.textMiddle(WelcomeKit.body(), lines.get(i), right + 46.0F, row, 14.5F, WelcomeKit.color("muted"));
        }

        ui.textMiddle(WelcomeKit.body(), "Move or resize anything later in the HUD editor.", right + 20.0F,
                box + 158.0F, 13.5F, WelcomeKit.color("muted"));
    }

    private static boolean piece(Ui6Context ui, String id, int number, String name, String text, boolean on, float x,
                                 float y) {
        WelcomeKit.card(ui, x, y, 360.0F, 76.0F);
        Ui6Canvas c = ui.canvas();
        c.circle(x + 31.0F, y + 38.0F, 13.0F, on ? WelcomeKit.color("accent") : WelcomeKit.color("dotIdle"));
        ui.textMiddle(WelcomeKit.title(), String.valueOf(number), x + 31.0F, y + 38.0F, 13.0F, 0xFFFFFFFF,
                Ui6Canvas.Align.CENTER);
        words(ui, name, text, x + 58.0F, y + 38.0F, 226.0F);
        return WelcomeKit.toggle(ui, "hud." + id, on, x + 342.0F, y + 38.0F);
    }

    // ------------------------------------------------------------------------------------------------ the Network

    private static void network(WelcomeScreen s, Ui6Context ui, float x, float y) {
        WelcomeDraft d = s.draft;
        boolean able = d.joined || s.facts.signIn();
        heading(ui, d.joined ? "You are in Orbit" : "Choose what you share",
                "Change any of these later in the Jello launcher, under Orbit.", x, y);
        Ui6Canvas c = ui.canvas();
        c.push();
        if (!able) {
            c.opacity(0.5F);
        }

        float top = y + 76.0F;
        d.appearOffline = share(ui, "offline", Ui6Icon.BLOCK, "Appear offline",
                "Friends see you as offline. You still see them.", d.appearOffline, able, x, top);
        d.showServer = share(ui, "server", Ui6Icon.HOME, "Show my server to friends",
                "Friends see your server and dimension, never your coordinates.", d.showServer, able, x, top + 84.0F);
        d.sharePosition = share(ui, "position", Ui6Icon.PIN, "Share my position with my party",
                "Only your party sees where you are, and only while you are in it.", d.sharePosition, able, x,
                top + 168.0F);
        d.cosmetics = share(ui, "cosmetics", Ui6Icon.STAR, "Show my cosmetics to Jello users",
                "Wings, capes and emotes. Everyone else sees your normal skin.", d.cosmetics, able, x, top + 252.0F);
        c.pop();

        float box = y + TALL - 76.0F;
        c.roundRect(x, box, WIDE, 76.0F, WelcomeKit.radius("row"), 0, 1.0F, WelcomeKit.color("line"));
        String first = d.joined ? "Your switches are saved when you press Done."
                : "Nothing is sent until you press Join.";
        WelcomeKit.text(ui, WelcomeKit.title(), first, x + 18.0F, box + 15.0F, 22.0F, 14.5F, WelcomeKit.color("ink"));
        WelcomeKit.text(ui, WelcomeKit.body(),
                "Orbit keeps your Minecraft name and your choices. It never keeps passwords, tokens or chat from servers.",
                x + 18.0F, box + 39.0F, 22.0F, 14.5F, WelcomeKit.color("muted"));
    }

    private static boolean share(Ui6Context ui, String id, Ui6Icon icon, String name, String text, boolean on,
                                 boolean able, float x, float y) {
        WelcomeKit.card(ui, x, y, WIDE, 74.0F);
        WelcomeKit.tile(ui, x + 20.0F, y + 14.0F, 46.0F, icon);
        words(ui, name, text, x + 82.0F, y + 37.0F, WIDE - 170.0F);
        if (!able) {
            return on;
        }

        return WelcomeKit.toggle(ui, "network." + id, on, x + WIDE - 20.0F, y + 37.0F);
    }

    // ------------------------------------------------------------------------------------------------ instant replay

    private static void replay(WelcomeScreen s, Ui6Context ui, float x, float y) {
        WelcomeDraft d = s.draft;
        heading(ui, "Turn it on if you want it", null, x, y);
        float top = y + 48.0F;
        WelcomeKit.card(ui, x, top, WIDE, 84.0F);
        WelcomeKit.tile(ui, x + 22.0F, top + 18.0F, 48.0F);
        WelcomeArt.replay(ui.canvas(), x + 46.0F, top + 42.0F, WelcomeKit.color("accent"));
        words(ui, "Always-on replay buffer",
                "Keeps the last " + span(d.bufferSeconds) + " in memory while you play. Everything stays on this computer.",
                x + 86.0F, top + 42.0F, WIDE - 180.0F);
        d.buffer = WelcomeKit.toggle(ui, "replay.buffer", d.buffer, x + WIDE - 22.0F, top + 42.0F);

        float row = top + 90.0F;
        setting(ui, "Buffer length", "From 15 seconds to 5 minutes.", x, row, true);
        int length = 0;
        for (int i = 0; i < LENGTHS.length; i++) {
            if (Math.abs(LENGTHS[i] - d.bufferSeconds) < Math.abs(LENGTHS[length] - d.bufferSeconds)) {
                length = i;
            }
        }

        int picked = Ui6Controls.segmented(ui, "replay.length", LENGTH_LABELS, length, x + WIDE - 384.0F, row + 16.0F,
                380.0F, 44.0F);
        if (picked != length) {
            d.bufferSeconds = LENGTHS[picked];
        }

        row += 76.0F;
        setting(ui, "Quality", "60 frames per second either way.", x, row, true);
        int quality = "720p".equals(d.quality) ? 0 : "match".equals(d.quality) ? 2 : 1;
        int chosen = Ui6Controls.segmented(ui, "replay.quality", QUALITY_LABELS, quality, x + WIDE - 384.0F,
                row + 16.0F, 380.0F, 44.0F);
        if (chosen != quality) {
            d.quality = QUALITIES[chosen];
        }

        row += 76.0F;
        setting(ui, "Save key", "One press saves the buffer as a replay.", x, row, true);
        String change = s.capturingKey ? "Cancel" : "Change";
        float cw = WelcomeKit.buttonWidth(ui, change, Button.OUTLINE, 100.0F, false);
        float right = x + WIDE - 4.0F;
        if (WelcomeKit.button(ui, "replay.key", change, right - cw, row + 16.0F, cw, Button.OUTLINE, false)) {
            s.capturingKey = !s.capturingKey;
        }

        String key = s.capturingKey ? "Press a key" : saveKey(s);
        WelcomeKit.keycap(ui, key, right - cw - 14.0F - WelcomeKit.keycapWidth(ui, key, 15.0F), row + 39.0F, 15.0F);

        row += 78.0F;
        setting(ui, "Saved to", StudioPaths.display(StudioPaths.replays()), x, row, false);
        float ow = WelcomeKit.buttonWidth(ui, "Open folder", Button.OUTLINE, 130.0F, false);
        if (WelcomeKit.button(ui, "replay.folder", "Open folder", right - ow, row + 16.0F, ow, Button.OUTLINE, false)) {
            StudioPaths.ensure();
            Blaze3D.openPath(StudioPaths.replays());
        }

        float boxes = row + 96.0F;
        float half = (WIDE - 16.0F) * 0.5F;
        WelcomeKit.card(ui, x, boxes, half, 72.0F);
        WelcomeKit.lines(ui, WelcomeKit.body(),
                "Memory use grows with length and quality. Menus and the pause screen are not recorded.", x + 18.0F,
                boxes + 14.0F, half - 36.0F, 14.5F, 21.0F, WelcomeKit.color("muted"), 2);
        ui.canvas().roundRect(x + half + 16.0F, boxes, half, 72.0F, WelcomeKit.radius("row"),
                WelcomeKit.color("badge"));
        WelcomeKit.lines(ui, WelcomeKit.body(),
                "Open Jello Studio later from the pause menu to cut your replays and change these.", x + half + 34.0F,
                boxes + 14.0F, half - 36.0F, 14.5F, 21.0F, 0xFF1B1E23, 2);
    }

    private static void setting(Ui6Context ui, String name, String text, float x, float y, boolean line) {
        words(ui, name, text, x + 4.0F, y + 38.0F, 480.0F);
        if (line) {
            ui.canvas().rect(x, y + 75.0F, WIDE, 1.0F, WelcomeKit.color("line"));
        }
    }

    private static String length(int seconds) {
        return seconds < 120 ? seconds + " s" : seconds % 60 == 0 ? seconds / 60 + " min"
                : seconds / 60 + ":" + String.format(Locale.ROOT, "%02d", seconds % 60);
    }

    private static String span(int seconds) {
        return seconds == 60 ? "minute" : seconds < 120 ? seconds + " seconds" : seconds % 60 == 0
                ? seconds / 60 + " minutes" : seconds + " seconds";
    }

    // ------------------------------------------------------------------------------------------------ keys

    /** The key that opens a screen as bound now, or null. "Alt" alone for the left Alt key. */
    static @Nullable String bound(String screen) {
        String key = Client.getInstance().moduleManager.getKeyManager().getKeybindFor(screen);
        return "key.keyboard.left.alt".equals(key) ? "Alt" : PaletteIndex.keyLabel(key);
    }

    private static String saveKey(WelcomeScreen s) {
        return s.draft.saveKey != null ? s.draft.saveKey.getDisplayName().getString() : StudioEntry.saveKeyName();
    }

    private static void shortcuts(WelcomeScreen s, Ui6Context ui, float x, float y) {
        heading(ui, "Six keys worth knowing", null, x, y);
        String spotlight = bound(KeyManager.SPOTLIGHT_SCREEN);
        String unbound = "No key yet. Bind it in the Keybind Manager.";
        float top = y + 48.0F;
        top = shortcut(ui, "ClickGUI", "Modules and their settings.", bound(KeyManager.CLICK_GUI_SCREEN), unbound, x,
                top);
        top = shortcut(ui, "Spotlight", "`".equals(spotlight) ? "Search anything. The key left of 1 (backtick)."
                : "Search anything.", spotlight, unbound, x, top);
        top = shortcut(ui, "Atlas map", "Open the full-screen map.", bound(KeyManager.MAPS_SCREEN), unbound, x, top);
        if (s.steps.contains(Step.REPLAY)) {
            top = shortcut(ui, "Save replay", "Keep the last " + span(s.draft.bufferSeconds) + " of play.", saveKey(s),
                    unbound, x, top);
        }
        top = shortcut(ui, "HUD editor", "Move and resize your HUD.", null, "No key yet. Type .hud in chat.", x, top);
        top = shortcut(ui, "Jello settings", "Screens, notifications, visuals and About.", null,
                "No key yet. Main menu, Jello Settings.", x, top);

        float middle = top + 24.0F;
        ui.textMiddle(WelcomeKit.title(), "Also handy", x, middle, 14.0F, WelcomeKit.color("ink"));
        float at = x + ui.textWidth(WelcomeKit.title(), "Also handy", 14.0F) + 22.0F;
        if (s.steps.contains(Step.NETWORK)) {
            at = handy(ui, NetworkEntry.friendsKeyLabel(), "Friends", at, middle);
        }
        InputConstants.Key wheel = KeyMappingHelper.getBoundKeyOf(EmoteWheel.KEY);
        handy(ui, EmoteWheel.KEY.isUnbound() ? "" : wheel.getDisplayName().getString(), "Emote wheel", at, middle);
    }

    private static float shortcut(Ui6Context ui, String name, String text, @Nullable String key, String none, float x,
                                  float y) {
        WelcomeKit.card(ui, x, y, WIDE, 78.0F);
        words(ui, name, text, x + 24.0F, y + 39.0F, 560.0F);
        if (key == null) {
            ui.textMiddle(WelcomeKit.body(), none, x + WIDE - 24.0F, y + 39.0F, 14.0F, WelcomeKit.color("muted"),
                    Ui6Canvas.Align.RIGHT);
        } else {
            WelcomeKit.keycap(ui, key, x + WIDE - 24.0F - WelcomeKit.keycapWidth(ui, key, 16.0F), y + 39.0F, 16.0F);
        }

        return y + 87.0F;
    }

    private static float handy(Ui6Context ui, String key, String name, float x, float middle) {
        if (key.isEmpty()) {
            return x;
        }

        float at = x + WelcomeKit.keycap(ui, key, x, middle, 14.0F) + 8.0F;
        ui.textMiddle(WelcomeKit.body(), name, at, middle, 14.0F, WelcomeKit.color("muted"));
        return at + ui.textWidth(WelcomeKit.body(), name, 14.0F) + 22.0F;
    }

    // ------------------------------------------------------------------------------------------------ done

    private record Line(Step step, String name, String summary, @Nullable Ui6Icon icon) {
    }

    private static void done(WelcomeScreen s, Ui6Context ui, float x, float y) {
        heading(ui, "Here is what you picked", "Press Change on any line to go back to that step.", x, y);
        WelcomeDraft d = s.draft;
        List<Line> lines = new ArrayList<>();
        lines.add(new Line(Step.LOOK, "Look",
                JelloUi.style().label() + ", Glass Tinted " + (JelloUi.isGlassTinted() ? "on" : "off"), null));
        if (s.steps.contains(Step.SETUP)) {
            lines.add(new Line(Step.SETUP, "Setup", setupSummary(s), Ui6Icon.DOWNLOAD));
        }

        lines.add(new Line(Step.HUD, "HUD", hudSummary(d), Ui6Icon.LAYERS));
        if (s.steps.contains(Step.NETWORK)) {
            lines.add(new Line(Step.NETWORK, "Jello Orbit", networkSummary(s), Ui6Icon.USERS));
        }
        if (s.steps.contains(Step.REPLAY)) {
            lines.add(new Line(Step.REPLAY, "Instant replay", d.buffer
                    ? "On, last " + length(d.bufferSeconds) + ", " + ("match".equals(d.quality) ? "game size" : d.quality)
                    + ", saved with " + saveKey(s)
                    : "Off. Nothing is recorded.", null));
        }

        float top = y + 76.0F;
        for (Line line : lines) {
            WelcomeKit.card(ui, x, top, WIDE, 66.0F);
            if (line.icon() != null) {
                WelcomeKit.tile(ui, x + 22.0F, top + 12.0F, 42.0F, line.icon());
            } else {
                WelcomeKit.tile(ui, x + 22.0F, top + 12.0F, 42.0F);
                if (line.step() == Step.LOOK) {
                    WelcomeArt.palette(ui.canvas(), x + 43.0F, top + 33.0F, WelcomeKit.color("accent"));
                } else {
                    WelcomeArt.replay(ui.canvas(), x + 43.0F, top + 33.0F, WelcomeKit.color("accent"));
                }
            }
            words(ui, line.name(), line.summary(), x + 80.0F, top + 33.0F, WIDE - 190.0F);
            if (WelcomeKit.link(ui, "change." + line.step(), "Change", x + WIDE - 22.0F, top + 33.0F, 14.5F, true)) {
                s.go(line.step());
                return;
            }

            top += 75.0F;
        }

        Ui6Canvas c = ui.canvas();
        float box = y + TALL - 72.0F;
        c.roundRect(x, box, WIDE, 72.0F, WelcomeKit.radius("card"), WelcomeKit.color("dark"));
        c.roundRect(x + 18.0F, box + 16.0F, 40.0F, 40.0F, WelcomeKit.radius("tile"), 0x24FFFFFF);
        Ui6Icon.SEARCH.draw(c, x + 38.0F, box + 36.0F, 22.0F, 0xFFFFFFFF);
        Ui6Font font = WelcomeKit.title();
        String spotlight = bound(KeyManager.SPOTLIGHT_SCREEN);
        float middle = box + 36.0F;
        float at = x + 72.0F;
        if (spotlight == null) {
            ui.textMiddle(font, "Bind a key to Spotlight in the Keybind Manager to search anything", at, middle, 19.0F,
                    0xFFFFFFFF);
            return;
        }

        ui.textMiddle(font, "Press", at, middle, 21.0F, 0xFFFFFFFF);
        at += ui.textWidth(font, "Press", 21.0F) + 10.0F;
        at += WelcomeKit.keycap(ui, spotlight, at, middle, 16.0F) + 10.0F;
        ui.textMiddle(font, "to search anything with Spotlight", at, middle, 21.0F, 0xFFFFFFFF);
    }

    private static String setupSummary(WelcomeScreen s) {
        if (s.facts.older() == null) {
            return "Kept from Jello 5.1: nothing moved, nothing lost";
        }

        Set<SetupImport.Item> imported = s.imported;
        if (imported == null || imported.isEmpty()) {
            return "Starting fresh";
        }

        List<String> names = new ArrayList<>();
        for (SetupImport.Item item : imported) {
            names.add(item == SetupImport.Item.HUD ? "HUD layout" : item.label.toLowerCase(Locale.ROOT));
        }

        return "Brought from Jello 5.1: " + String.join(", ", names);
    }

    private static String hudSummary(WelcomeDraft d) {
        List<String> on = new ArrayList<>();
        if (d.miniMap) {
            on.add("MiniMap 2");
        }

        if (d.compass) {
            on.add("compass strip");
        }

        if (d.markers) {
            on.add("world markers");
        }

        if (d.party) {
            on.add("party panel");
        }

        if (d.pill) {
            on.add("replay pill");
        }

        if (on.isEmpty()) {
            return "All five new pieces off";
        }

        String last = on.removeLast();
        String names = on.isEmpty() ? last : String.join(", ", on) + " and " + last;
        return Character.toUpperCase(names.charAt(0)) + names.substring(1) + " on";
    }

    private static String networkSummary(WelcomeScreen s) {
        WelcomeDraft d = s.draft;
        if (!d.join) {
            return "Not joined. Nothing is sent.";
        }

        String shared = d.showServer && d.sharePosition ? "server and party position shared"
                : d.showServer ? "server shared, party position hidden"
                : d.sharePosition ? "party position shared, server hidden" : "server and party position hidden";
        return (d.joined ? "Joined as " : "Joining as ") + s.facts.account() + ". "
                + Character.toUpperCase(shared.charAt(0)) + shared.substring(1) + ", cosmetics "
                + (d.cosmetics ? "shown" : "hidden") + ", appear offline " + (d.appearOffline ? "on" : "off");
    }
}
