package com.mentalfrostbyte.jello.gui.impl.jello.ai.settings;

import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.EngineCard;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiHooks;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKeysText;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiPlaces;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.settings.BaritoneSettingsScreen;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Settings › Jello AI (boards 12 to 14): Engine, Movement and safety, Keys and commands. Mining rules, Look and path
 * and Server rules wait for their boards.
 */
public final class AiSettingsScreen extends AiScreen {
    public static final int ENGINE = 0;
    public static final int MOVEMENT = 1;
    public static final int SAFETY = 2;
    public static final int MINING = 3;
    public static final int LOOK = 4;
    public static final int KEYS = 5;
    public static final int RULES = 6;
    /** Another lane's page after Server rules ({@link AiHooks#settingsPage()}): Tell Jello. */
    public static final int EXTRA = 7;

    private static final float X = 200.0F;
    private static final float Y = 196.0F;
    private static final float W = 1520.0F;
    private static final float H = 724.0F;
    private static final float NAV_W = 286.0F;
    private static final AiIcon[] ICONS = {AiIcon.GEAR, AiIcon.NAV, AiIcon.SHIELD, AiIcon.BOX, AiIcon.EYE, AiIcon.KEYBOARD, AiIcon.LOCK};

    private int page;
    private final Ui6TextModel search = new Ui6TextModel().maxLength(40);
    /** The open list on Mining rules: "stash" or "junk". */
    private @Nullable String menu;

    public AiSettingsScreen(@Nullable Screen parent, int page) {
        super("Settings", parent);
        this.page = Math.max(0, Math.min(pages() - 1, page));
    }

    private static int pages() {
        return AiHooks.settingsPage() != null ? EXTRA + 1 : RULES + 1;
    }

    private static String pageName(int i) {
        AiHooks.SettingsPage extra = AiHooks.settingsPage();
        return i == EXTRA && extra != null ? extra.name() : names()[i];
    }

    private static String pageWords(int i) {
        AiHooks.SettingsPage extra = AiHooks.settingsPage();
        return i == EXTRA && extra != null ? extra.words() : WORDS[i];
    }

    private static String[] names() {
        return new String[]{AiWords.t("ai.set.engine", "Engine"), AiWords.t("ai.set.movement", "Movement"),
                AiWords.t("ai.set.safety", "Safety"), AiWords.t("ai.set.mining", "Mining rules"), AiWords.t("ai.set.look", "Look and path"),
                AiWords.t("ai.set.keys", "Keys and commands"), AiWords.t("ai.set.rules", "Server rules")};
    }

    /** Words each page holds, for the search field. */
    private static final String[] WORDS = {
            "engine auto jello ai baritone prefer installed farm schematics elytra console",
            "movement break place blocks parkour jumps drop doors gates trapdoors swim sprint turning human quick",
            "safety low health eat hunger lava seal hostile mobs pause move damage tool containers",
            "mining rules full stash junk fortune silk torches when done",
            "look path waymarks ribbon world beam break place preview card toasts chat",
            "keys commands bind hub go mine pause stop next chat .ai",
            "server rules allow ask bots auto walking mining"};

    @Override
    protected void drawBoard(Ui6Context ui) {
        float x = this.ox + X;
        float y = this.oy + Y;
        AiKit.engineFrame(ui, AiWords.t("ai.set.title", "Settings"), x, y, W, H);
        this.nav(ui, x, y);
        AiKit.divV(ui, x + NAV_W, y + 24.0F, H - 48.0F);
        float cx = x + NAV_W + 34.0F;
        if (this.page >= pages()) {
            this.page = ENGINE;
        }

        AiHooks.SettingsPage extra = AiHooks.settingsPage();
        switch (this.page) {
            case ENGINE -> this.engine(ui, cx, y);
            case MOVEMENT, SAFETY -> this.safety(ui, cx, y);
            case MINING -> this.mining(ui, cx, y);
            case LOOK -> this.look(ui, cx, y);
            case KEYS -> this.keys(ui, cx, y);
            case RULES -> this.serverRules(ui, cx, y);
            default -> {
                if (extra != null) {
                    extra.draw(ui, cx, y, 1160.0F, H);
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ nav

    private void nav(Ui6Context ui, float x, float y) {
        AiKit.sect(ui, AiWords.t("ai.set.section", "Jello AI"), x + 30.0F, y + 28.0F);
        String query = this.search.text().trim().toLowerCase(Locale.ROOT);
        Ui6Canvas c = ui.canvas();
        int pages = pages();
        for (int i = 0; i < pages; i++) {
            float ry = y + 56.0F + i * 52.0F;
            boolean on = i == this.page;
            String name = pageName(i);
            boolean match = query.isEmpty() || name.toLowerCase(Locale.ROOT).contains(query) || pageWords(i).contains(query);
            Ui6Input.State st = AiKit.row(ui, AiKit.part("nav", i), x + 18.0F, ry, 248.0F, 48.0F, on, true);
            if (st.clicked()) {
                this.page = i;
                this.menu = null;
            }

            c.push();
            if (!match) {
                c.opacity(0.35F);
            }

            int color = on ? AiLook.accent() : AiLook.muted();
            AiHooks.SettingsPage extra = AiHooks.settingsPage();
            if (i == EXTRA && extra != null) {
                extra.icon(c, x + 30.0F, ry + 14.0F, 20.0F, color);
            } else {
                ICONS[i].draw(c, x + 30.0F, ry + 14.0F, 20.0F, color);
            }

            ui.textMiddle(AiLook.ui(), name, x + 62.0F, ry + 24.0F, 16.0F, on ? AiLook.accent() : AiLook.ink());
            c.pop();
        }

        AiKit.field(ui, "search", this.search, x + 18.0F, y + H - 70.0F, 248.0F, 38.0F,
                AiWords.t("ai.set.search", "Search settings"), AiIcon.SEARCH);
        if (this.search.submitted() && !query.isEmpty()) {
            for (int i = 0; i < pages; i++) {
                if (pageName(i).toLowerCase(Locale.ROOT).contains(query) || pageWords(i).contains(query)) {
                    this.page = i;
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ rows

    private static void row(Ui6Context ui, float x, float y, float w, String title, String sub) {
        AiKit.text(ui, AiLook.ui(), title, x, y + 3.0F, 16.0F, AiLook.ink());
        if (!sub.isEmpty()) {
            AiKit.textFit(ui, AiLook.ui(), sub, x, y + 23.0F, 12.5F, AiLook.muted(), w - 150.0F);
        }
    }

    private static boolean toggleRow(Ui6Context ui, Object id, float x, float y, float w, String title, String sub, boolean on) {
        row(ui, x, y, w, title, sub);
        return AiKit.toggle(ui, id, x + w - 46.0F, y + 8.5F, on, true);
    }

    private static int segRow(Ui6Context ui, Object id, float x, float y, float w, String title, String sub, String[] options, int on) {
        row(ui, x, y, w, title, sub);
        float sw = AiKit.segWidth(ui, options, 14.0F);
        return AiKit.seg(ui, id, x + w - sw, y + 4.0F, options, on);
    }

    // ------------------------------------------------------------------------------------------------ Engine (board 12)

    private void engine(Ui6Context ui, float x, float y) {
        JelloAi ai = JelloAi.get();
        AiSettings s = ai.settings();
        AiKit.h2(ui, AiWords.t("ai.set.engine", "Engine"), x, y + 26.0F, Ui6Canvas.Align.LEFT);
        String[] engines = {AiWords.t("ai.engine.auto", "Auto"), AiWords.t("ai.engine.jello", "Jello AI"), AiWords.t("ai.engine.baritone", "Baritone")};
        String sub = switch (s.engine()) {
            case AUTO -> W2Services.hasBaritone()
                    ? AiWords.t("ai.set.engine_auto", "Auto uses Jello AI, and hands a job to Baritone only when Jello AI can’t do it yet")
                    : AiWords.t("ai.set.engine_auto_alone", "Auto uses Jello AI; Baritone isn’t running, so it takes no jobs");
            case JELLO_AI -> AiWords.t("ai.set.engine_jello", "Jello AI does every job it can; the rest wait for Baritone");
            case BARITONE -> AiWords.t("ai.set.engine_baritone", "Baritone does every job while its add-on is on; Jello AI steps in when it is off");
        };
        int engine = segRow(ui, "engine", x, y + 76.0F, 1160.0F, AiWords.t("ai.set.engine", "Engine"), sub, engines, s.engine().ordinal());
        if (engine != s.engine().ordinal()) {
            s.setEngine(AiSettings.Engine.values()[engine]);
        }

        boolean prefer = toggleRow(ui, "prefer", x, y + 134.0F, 1160.0F, AiWords.t("ai.set.prefer", "Prefer Baritone when installed"),
                AiWords.t("ai.set.prefer_sub", "In Auto, Baritone does everything it can while its add-on is on; Jello AI does the rest"),
                s.preferBaritone());
        if (prefer != s.preferBaritone()) {
            s.setPreferBaritone(prefer);
        }

        List<EngineCard> cards = ai.engines();
        for (int i = 0; i < Math.min(2, cards.size()); i++) {
            this.card(ui, cards.get(i), x + i * 592.0F, y + 196.0F);
        }

        AiKit.sect(ui, AiWords.t("ai.set.who", "Who does what in Auto"), x, y + 362.0F);
        float hy = y + 386.0F;
        ui.textMiddle(AiLook.ui(), AiWords.t("ai.set.col_job", "JOB"), x, hy + 8.0F, 12.0F, AiLook.muted());
        ui.textMiddle(AiLook.ui(), AiWords.t("ai.set.col_engine", "ENGINE"), x + 340.0F, hy + 8.0F, 12.0F, AiLook.muted());
        ui.textMiddle(AiLook.ui(), AiWords.t("ai.set.col_without", "WITHOUT BARITONE"), x + 540.0F, hy + 8.0F, 12.0F, AiLook.muted());
        EngineCard.Capability[] caps = EngineCard.Capability.values();
        float ry = hy + 24.0F;
        for (EngineCard.Capability cap : caps) {
            AiKit.divH(ui, x, ry, 1160.0F);
            ui.textMiddle(AiLook.ui(), capability(cap), x, ry + 18.0F, 15.0F, AiLook.ink());
            EngineCard.Assignment a = ai.assignment(cap);
            AiKit.chip(ui, doer(a.now()), a.now() == EngineCard.Doer.JELLO_AI ? Chip.AC : Chip.NEU, false, x + 340.0F, ry + 7.0F, 22.0F, 12.0F);
            ui.textMiddle(AiLook.ui(), without(cap, a.withoutBaritone()), x + 540.0F, ry + 18.0F, 14.0F, AiLook.muted());
            ry += 35.0F;
        }

        AiIcon.SHIELD.draw(ui.canvas(), x, ry + 10.0F, 16.0F, AiLook.muted());
        ui.textMiddle(AiLook.ui(), AiWords.t("ai.set.legit_note", "Jello Legit always uses Jello AI with Legit limits; Baritone stays off there."),
                x + 24.0F, ry + 18.0F, 13.0F, AiLook.muted());
    }

    private void card(Ui6Context ui, EngineCard e, float x, float y) {
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, 568.0F, 142.0F, AiLook.rTile(), AiLook.tile());
        String title = e.version() != null ? e.name() + " " + e.version() : e.name();
        float tw = AiKit.h3(ui, title, x + 20.0F, y + 16.0F);
        String state;
        Chip kind;
        switch (e.state()) {
            case IN_USE -> {
                state = AiWords.t("ai.engine.in_use", "In use");
                kind = Chip.AC;
            }
            case READY -> {
                state = AiWords.t("ai.engine.ready", "Ready");
                kind = Chip.OK;
            }
            case STANDBY -> {
                state = AiWords.t("ai.engine.installed", "Installed");
                kind = Chip.NEU;
            }
            case NOT_INSTALLED -> {
                state = AiWords.t("ai.engine.not_installed", "Not installed");
                kind = Chip.NEU;
            }
            default -> {
                state = AiWords.t("ai.engine.off_here", "Off in Jello Legit");
                kind = Chip.WA;
            }
        }

        AiKit.chip(ui, state, kind, true, x + 20.0F + tw + 10.0F, y + 17.0F, 22.0F, 12.0F);
        String sub = e.builtIn() ? AiWords.t("ai.engine.built_in", "Built in")
                : e.state() == EngineCard.State.NOT_INSTALLED ? AiWords.t("ai.engine.addon_not_running", "Add-on, not running")
                : AiWords.t("ai.engine.addon", "Add-on, switched on in the launcher");
        AiKit.text(ui, AiLook.ui(), sub, x + 20.0F, y + 39.0F, 13.0F, AiLook.muted());
        String[] lines;
        if (e.builtIn()) {
            String plan = e.lastPlanMs() >= 0L && e.lastPlanBlocks() > 0
                    ? AiWords.t("ai.engine.plans", "Plans on its own thread · {0} s for {1} m", String.format(Locale.ROOT, "%.2f", e.lastPlanMs() / 1000.0),
                    AiWords.num(e.lastPlanBlocks()))
                    : AiWords.t("ai.engine.plans_none", "Plans on its own thread");
            String memory = AiWords.t("ai.engine.memory", "Path memory {0} MB · {1} chunks", Math.max(1L, Math.round(e.memoryBytes() / 1048576.0)),
                    AiWords.num(e.chunks()));
            lines = new String[]{plan, memory, AiWords.t("ai.engine.both", "Works in Jello and Jello Legit")};
        } else if (e.state() == EngineCard.State.NOT_INSTALLED) {
            lines = new String[]{AiWords.t("ai.engine.would", "Would take schematics, farming and elytra in Auto"),
                    AiWords.t("ai.engine.never_legit", "Never used in Jello Legit")};
        } else {
            lines = new String[]{AiWords.t("ai.engine.used_for", "Used in Auto for schematics, farming and elytra"),
                    AiWords.t("ai.engine.never_legit", "Never used in Jello Legit"),
                    AiWords.t("ai.engine.own_settings", "Its own settings: Baritone settings ›")};
        }

        for (int i = 0; i < lines.length; i++) {
            float ly = y + 71.0F + i * 21.0F;
            AiIcon.CHECK.draw(c, x + 20.0F, ly - 7.0F, 14.0F, AiLook.accent());
            boolean link = !e.builtIn() && i == 2;
            float lw = ui.textMiddle(AiLook.ui(), lines[i], x + 42.0F, ly, 14.0F, AiLook.ink());
            if (link) {
                Ui6Input.State st = ui.input.widget("baritone_settings", x + 42.0F, ly - 10.0F, lw, 20.0F, true);
                if (st.hovered()) {
                    ui.cursor(CursorTypes.POINTING_HAND);
                    c.rect(x + 42.0F, ly + 8.0F, lw, 1.0F, AiLook.ink());
                }

                if (st.clicked()) {
                    com.mentalfrostbyte.Client.getInstance().guiManager.handleScreen(new BaritoneSettingsScreen());
                }
            }
        }
    }

    private static String capability(EngineCard.Capability cap) {
        return switch (cap) {
            case GOTO -> AiWords.t("ai.cap.goto", "Go to, follow, explore");
            case MINE -> AiWords.t("ai.cap.mine", "Mine, strip, branch, tunnel");
            case AREA -> AiWords.t("ai.cap.area", "Area and quarry");
            case FARM -> AiWords.t("ai.cap.farm", "Farm");
            case BUILD -> AiWords.t("ai.cap.build", "Build schematics");
            case ELYTRA -> AiWords.t("ai.cap.elytra", "Fly with elytra");
            case CONSOLE -> AiWords.t("ai.cap.console", ".b console");
        };
    }

    private static String doer(EngineCard.Doer doer) {
        return switch (doer) {
            case JELLO_AI -> AiWords.t("ai.engine.jello", "Jello AI");
            case BARITONE -> AiWords.t("ai.engine.baritone", "Baritone");
            case GUIDE -> AiWords.t("ai.doer.guide", "Guide");
            case PRINTER -> AiWords.t("ai.doer.printer", "Printer");
            case NOBODY -> "—";
        };
    }

    private static String without(EngineCard.Capability cap, EngineCard.Doer doer) {
        return switch (cap) {
            case GOTO -> AiWords.t("ai.without.goto", "Guide arrow when nothing can walk");
            case FARM -> AiWords.t("ai.without.farm", "AutoFarm walks with Jello AI · Jello AI farming in a later beta");
            case BUILD -> AiWords.t("ai.without.build", "Jello’s own printer places what is in reach");
            case ELYTRA, CONSOLE -> AiWords.t("ai.without.none", "Not available");
            default -> doer == EngineCard.Doer.NOBODY ? AiWords.t("ai.without.none", "Not available") : "—";
        };
    }

    // ------------------------------------------------------------------------------------------------ Movement and safety (board 13)

    private void safety(Ui6Context ui, float x, float y) {
        AiSettings s = JelloAi.get().settings();
        AiKit.h2(ui, AiWords.t("ai.set.safety_title", "Movement and safety"), x, y + 26.0F, Ui6Canvas.Align.LEFT);
        AiKit.sect(ui, AiWords.t("ai.set.movement", "Movement"), x, y + 76.0F);
        float w = 560.0F;
        float ry = y + 100.0F;
        boolean v = toggleRow(ui, "break", x, ry, w, AiWords.t("ai.set.break", "Break blocks"),
                AiWords.t("ai.set.break_sub", "Digs through when it is faster or the only way"), s.breakBlocks());
        if (v != s.breakBlocks()) {
            s.setBreakBlocks(v);
        }

        v = toggleRow(ui, "place", x, ry += 58.0F, w, AiWords.t("ai.set.place", "Place blocks"),
                AiWords.t("ai.set.place_sub", "Bridges and pillars with cobblestone, dirt or netherrack"), s.placeBlocks());
        if (v != s.placeBlocks()) {
            s.setPlaceBlocks(v);
        }

        v = toggleRow(ui, "parkour", x, ry += 58.0F, w, AiWords.t("ai.set.parkour", "Parkour jumps"),
                AiWords.t("ai.set.parkour_sub", "Gaps up to 3 blocks; off is steadier"), s.parkour());
        if (v != s.parkour()) {
            s.setParkour(v);
        }

        String[] drops = {"2", "3", "4", "5"};
        int drop = segRow(ui, "drop", x, ry += 58.0F, w, AiWords.t("ai.set.drop", "Highest drop"),
                AiWords.t("ai.set.drop_sub", "Without water to land in"), drops, Math.max(0, Math.min(3, s.maxDrop() - 2)));
        if (drop + 2 != s.maxDrop()) {
            s.setMaxDrop(drop + 2);
        }

        v = toggleRow(ui, "doors", x, ry += 58.0F, w, AiWords.t("ai.set.doors", "Doors, gates and trapdoors"),
                AiWords.t("ai.set.doors_sub", "Opens them, and closes them behind you"), s.doors());
        if (v != s.doors()) {
            s.setDoors(v);
        }

        v = toggleRow(ui, "swim", x, ry += 58.0F, w, AiWords.t("ai.set.swim", "Swim"),
                AiWords.t("ai.set.swim_sub", "Only when there is no dry way"), s.swim());
        if (v != s.swim()) {
            s.setSwim(v);
        }

        v = toggleRow(ui, "sprint", x, ry += 58.0F, w, AiWords.t("ai.set.sprint", "Sprint"),
                AiWords.t("ai.set.sprint_sub", "When hunger is above 6"), s.sprint());
        if (v != s.sprint()) {
            s.setSprint(v);
        }

        String[] turns = {AiWords.t("ai.set.human", "Human"), AiWords.t("ai.set.quick", "Quick")};
        int turn = segRow(ui, "turning", x, ry += 58.0F, w, AiWords.t("ai.set.turning", "Turning"),
                AiWords.t("ai.set.turning_sub", "Jello Legit always turns at a human pace"), turns, s.turning().ordinal());
        if (turn != s.turning().ordinal()) {
            s.setTurning(AiSettings.Turning.values()[turn]);
        }

        AiKit.divV(ui, x + 592.0F, y + 76.0F, 560.0F);
        float rx = x + 624.0F;
        w = 540.0F;
        AiKit.sect(ui, AiWords.t("ai.set.stops", "Safety stops"), rx, y + 76.0F);
        ry = y + 100.0F;
        String[] hearts = {"4", "6", "8"};
        int heart = segRow(ui, "health", rx, ry, w, AiWords.t("ai.set.health", "Low health"),
                AiWords.t("ai.set.health_sub", "Stops and walks away from danger below {0} hearts", s.lowHealthHearts()), hearts,
                Math.max(0, Math.min(2, (s.lowHealthHearts() - 4) / 2)));
        if (heart * 2 + 4 != s.lowHealthHearts()) {
            s.setLowHealthHearts(heart * 2 + 4);
        }

        v = toggleRow(ui, "eat", rx, ry += 58.0F, w, AiWords.t("ai.set.eat", "Eat"),
                AiWords.t("ai.set.eat_sub", "Below {0} hunger, from your food", s.eatBelow()), s.eat());
        if (v != s.eat()) {
            s.setEat(v);
        }

        String[] lava = {AiWords.t("ai.set.seal", "Seal"), AiWords.t("ai.set.around", "Go around"), AiWords.t("ai.set.stop", "Stop")};
        int l = segRow(ui, "lava", rx, ry += 58.0F, w, AiWords.t("ai.set.lava", "Lava"),
                AiWords.t("ai.set.lava_sub", "What to do when lava shows up ahead"), lava, s.lava().ordinal());
        if (l != s.lava().ordinal()) {
            s.setLava(AiSettings.LavaAction.values()[l]);
        }

        String[] mobs = {AiWords.t("ai.set.pause", "Pause"), AiWords.t("ai.set.keep_going", "Keep going")};
        int m = segRow(ui, "hostiles", rx, ry += 58.0F, w, AiWords.t("ai.set.hostiles", "Hostile mobs close"),
                AiWords.t("ai.set.hostiles_sub", "Within {0} blocks", s.hostileRange()), mobs, s.hostiles().ordinal());
        if (m != s.hostiles().ordinal()) {
            s.setHostiles(AiSettings.HostileAction.values()[m]);
        }

        v = toggleRow(ui, "on_move", rx, ry += 58.0F, w, AiWords.t("ai.set.on_move", "Pause when I move"),
                AiWords.t("ai.set.on_move_sub", "WASD, jump or sneak pauses; {0} resumes", AiKeysText.pause()), s.pauseOnInput());
        if (v != s.pauseOnInput()) {
            s.setPauseOnInput(v);
        }

        v = toggleRow(ui, "on_damage", rx, ry += 58.0F, w, AiWords.t("ai.set.on_damage", "Pause when I take damage"),
                AiWords.t("ai.set.on_damage_sub", "Not for a fall Jello planned"), s.pauseOnDamage());
        if (v != s.pauseOnDamage()) {
            s.setPauseOnDamage(v);
        }

        v = toggleRow(ui, "tool", rx, ry += 58.0F, w, AiWords.t("ai.set.tool", "Never break a tool"),
                AiWords.t("ai.set.tool_sub", "Swaps at {0} uses left", s.toolFloor()), s.neverBreakTool());
        if (v != s.neverBreakTool()) {
            s.setNeverBreakTool(v);
        }

        ry += 58.0F;
        row(ui, rx, ry, w, AiWords.t("ai.set.containers", "Never mine containers"),
                AiWords.t("ai.set.containers_sub", "Chests, shulkers, beds, spawners, signs"));
        AiIcon.LOCK.draw(ui.canvas(), rx + w - 46.0F - 24.0F, ry + 14.0F, 16.0F, AiLook.faint());
        AiKit.toggleLocked(ui, "containers", rx + w - 46.0F, ry + 8.5F, s.neverMineContainers());
    }

    // ------------------------------------------------------------------------------------------------ Keys and commands (board 14)

    private void keys(Ui6Context ui, float x, float y) {
        AiKit.h2(ui, AiWords.t("ai.set.keys", "Keys and commands"), x, y + 26.0F, Ui6Canvas.Align.LEFT);
        AiKit.sect(ui, AiWords.t("ai.set.keys_section", "Keys"), x, y + 76.0F);
        String[][] keys = {
                {AiWords.t("ai.key.hub", "Open Jello AI"), AiWords.t("ai.key.hub_sub", "The Hub"), AiKeysText.hub()},
                {AiWords.t("ai.key.go", "Go to what I look at"), AiWords.t("ai.key.go_sub", "Shows the path; press again to go, Esc to cancel"), AiKeysText.go()},
                {AiWords.t("ai.key.mine", "Mine this kind of block"), AiWords.t("ai.key.mine_sub", "Sets up mining for the block you look at"), AiKeysText.mine()},
                {AiWords.t("ai.key.pause", "Pause or resume"), "", AiKeysText.pause()},
                {AiWords.t("ai.key.stop", "Stop"), AiWords.t("ai.key.stop_sub", "Also ends the queue"), AiKeysText.stop()},
                {AiWords.t("ai.key.path", "Show the path in the world"), AiWords.t("ai.key.path_sub", "On while a job runs"), AiKeysText.path()},
                {AiWords.t("ai.key.next", "Next job"), AiWords.t("ai.key.next_sub", "Skips to the next job in the queue"), AiKeysText.next()}};
        float ry = y + 100.0F;
        for (String[] k : keys) {
            if (k[1].isEmpty()) {
                ui.textMiddle(AiLook.ui(), k[0], x, ry + 24.0F, 16.0F, AiLook.ink());
            } else {
                row(ui, x, ry, 520.0F, k[0], k[1]);
            }

            this.keyCaps(ui, k[2], x + 520.0F, ry + 12.0F);
            ry += 56.0F;
        }

        AiKit.para(ui, AiWords.t("ai.key.note", "These are Minecraft key binds as well (Options › Controls › Jello AI). Jello warns when one clashes with another bind."),
                x, ry + 8.0F, 520.0F, 13.0F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());

        AiKit.divV(ui, x + 552.0F, y + 76.0F, 560.0F);
        float cx = x + 584.0F;
        AiKit.sect(ui, AiWords.t("ai.set.chat", "Chat commands"), cx, y + 76.0F);
        String[][] cmds = {
                {".ai goto Village", AiWords.t("ai.cmd.goto", "a place, “x z”, “x y z” or “here”")},
                {".ai mine diamond 32 branch", AiWords.t("ai.cmd.mine", "blocks, how many, and nearest · branch · strip · tunnel")},
                {".ai area 100 60 -200 112 49 -188", AiWords.t("ai.cmd.area", "two corners, or “sel” for the Atlas box")},
                {".ai follow KaitoDev", AiWords.t("ai.cmd.follow", "a player, or “mob zombie”")},
                {".ai explore north", AiWords.t("ai.cmd.explore", "a direction, or nothing for outward")},
                {".ai pause   .ai resume   .ai stop", ""},
                {".ai queue", AiWords.t("ai.cmd.queue", "list · next · clear")},
                {".ai engine auto", AiWords.t("ai.cmd.engine", "auto · jello · baritone")},
                {".ai mine iron 64 then goto Home", AiWords.t("ai.cmd.then", "“then” queues the next job")}};
        float cy = y + 100.0F;
        for (String[] cmd : cmds) {
            ui.textMiddle(AiLook.ui(), cmd[0], cx, cy + 10.0F, 15.0F, AiLook.accent());
            if (!cmd[1].isEmpty()) {
                ui.textMiddle(AiLook.ui(), cmd[1], cx, cy + 28.0F, 13.0F, AiLook.muted());
            }

            cy += 50.0F;
        }

        float bw = ui.textMiddle(AiLook.medium(), ".b", cx, cy + 16.0F, 13.0F, AiLook.ink());
        ui.textMiddle(AiLook.ui(), " " + AiWords.t("ai.cmd.b", "still reaches Baritone’s own console while Baritone is the engine."),
                cx + bw, cy + 16.0F, 13.0F, AiLook.muted());
    }

    private void keyCaps(Ui6Context ui, String key, float right, float y) {
        if (key.isEmpty()) {
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.key.not_set", "Not set"), right, y + 13.0F, 14.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
            return;
        }

        String[] parts = key.split(" ");
        float w = 0.0F;
        for (String p : parts) {
            w += AiKit.keycapWidth(ui, p) + 4.0F;
        }

        float at = right - w + 4.0F;
        for (String p : parts) {
            at += AiKit.keycap(ui, p, at, y) + 4.0F;
        }
    }

    // ------------------------------------------------------------------------------------------------ Mining rules (m06)

    /** Silk Touch's blocks when its switch is on: the ones that break into nothing without it. */
    private static final List<String> SILK = List.of("minecraft:glass", "minecraft:glass_pane", "minecraft:ice", "minecraft:packed_ice",
            "minecraft:blue_ice", "minecraft:ender_chest", "minecraft:glowstone", "minecraft:sea_lantern");
    /** What Junk's Edit list offers. */
    private static final List<String> JUNK = List.of("minecraft:cobblestone", "minecraft:cobbled_deepslate", "minecraft:dirt",
            "minecraft:gravel", "minecraft:tuff", "minecraft:diorite", "minecraft:granite", "minecraft:andesite", "minecraft:netherrack",
            "minecraft:flint", "minecraft:sand", "minecraft:calcite", "minecraft:blackstone");

    private void mining(Ui6Context ui, float x, float y) {
        JelloAi ai = JelloAi.get();
        AiSettings s = ai.settings();
        Rules r = new Rules(s.mineRules());
        AiKit.h2(ui, names()[MINING], x, y + 26.0F, Ui6Canvas.Align.LEFT);
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.set.mining_sub", "Every new mining job starts with these; Mine setup can change them for one job."),
                x, y + 60.0F, 14.0F, AiLook.muted());

        float w = 560.0F;
        AiKit.sect(ui, AiWords.t("ai.set.inventory", "Inventory"), x, y + 98.0F);
        float ry = y + 122.0F;
        String[] full = {AiWords.t("ai.mine.stash", "Stash"), AiWords.t("ai.mine.drop_junk", "Drop junk"), AiWords.t("ai.mine.stop", "Stop")};
        r.whenFull = MineRules.FullRule.values()[segRow(ui, "full", x, ry, w, AiWords.t("ai.mine.full", "When the inventory is full"),
                AiWords.t("ai.mine.full_sub", "With {0} slots left", r.slotsLeft), full, r.whenFull.ordinal())];

        ry += 58.0F;
        row(ui, x, ry, w, AiWords.t("ai.set.stash_at", "Stash at"), AiWords.t("ai.set.stash_at_sub", "A chest, barrel or shulker box at a place"));
        this.stashAt(ui, r, x + w, ry);

        ry += 58.0F;
        row(ui, x, ry, w, AiWords.t("ai.set.slots", "Slots left"), AiWords.t("ai.set.slots_sub", "How full is full"));
        r.slotsLeft = AiKit.stepper(ui, "slots", x + w - AiKit.STEPPER_W, ry + 4.0F, r.slotsLeft, 1, 9, Integer.toString(r.slotsLeft));

        ry += 56.0F;
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.set.junk", "Junk"), x, ry + 3.0F, 16.0F, AiLook.ink());
        AiKit.para(ui, AiWords.t("ai.set.junk_sub", "Dropped first: {0}", junkWords(r.junk)), x, ry + 23.0F, w - 110.0F, 12.5F, 16.0F,
                AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        if (link(ui, "junk_edit", AiWords.t("ai.set.edit", "Edit"), x + w - 10.0F, ry + 26.0F)) {
            this.menu = "junk";
        }

        ry += 64.0F;
        String[] done = {AiWords.t("ai.set.done_stay", "Stay"), AiWords.t("ai.set.done_home", "Go home"), AiWords.t("ai.set.done_next", "Next job")};
        r.whenDone = MineRules.WhenDone.values()[segRow(ui, "done", x, ry, w, AiWords.t("ai.mine.when_done", "When done"),
                AiWords.t("ai.set.when_done_sub", "After the last block"), done, r.whenDone.ordinal())];

        AiKit.divV(ui, x + 592.0F, y + 98.0F, 534.0F);
        float rx = x + 624.0F;
        w = 540.0F;
        AiKit.sect(ui, AiWords.t("ai.set.tools", "Tools and light"), rx, y + 98.0F);
        ry = y + 122.0F;
        r.fortune = toggleRow(ui, "fortune", rx, ry, w, AiWords.t("ai.set.fortune", "Fortune on ores"),
                AiWords.t("ai.set.fortune_sub", "Swaps to a Fortune pickaxe for ores that drop more"), r.fortune);
        boolean silk = toggleRow(ui, "silk", rx, ry += 58.0F, w, AiWords.t("ai.set.silk", "Silk touch"),
                AiWords.t("ai.set.silk_sub", "For glass, ice, ender chests and the blocks you list"), !r.silk.isEmpty());
        if (silk != !r.silk.isEmpty()) {
            r.silk = silk ? SILK : List.of();
        }

        r.neverBreak = toggleRow(ui, "never_break", rx, ry += 58.0F, w, AiWords.t("ai.set.tool", "Never break a tool"),
                AiWords.t("ai.set.tool_mine_sub", "Swaps at {0} uses left · out of pickaxes: go home", r.toolFloor), r.neverBreak);
        ry += 58.0F;
        if (ai.legit()) {
            row(ui, rx, ry, w, AiWords.t("ai.set.hotbar", "Tools from the hotbar only"), AiWords.t("ai.set.hotbar_sub", "Always on in Jello Legit"));
            AiIcon.LOCK.draw(ui.canvas(), rx + w - 46.0F - 24.0F, ry + 14.0F, 16.0F, AiLook.faint());
            AiKit.toggleLocked(ui, "hotbar", rx + w - 46.0F, ry + 8.5F, true);
        } else {
            r.hotbar = toggleRow(ui, "hotbar", rx, ry, w, AiWords.t("ai.set.hotbar", "Tools from the hotbar only"),
                    AiWords.t("ai.set.hotbar_sub", "Always on in Jello Legit"), r.hotbar);
        }

        r.torches = toggleRow(ui, "torches", rx, ry += 58.0F, w, AiWords.t("ai.mine.torches", "Torches"),
                AiWords.t("ai.set.torches_sub", "One when the light reaches 0"), r.torches);
        r.eat = toggleRow(ui, "eat", rx, ry += 58.0F, w, AiWords.t("ai.set.eat", "Eat"),
                AiWords.t("ai.set.eat_sub", "Below {0} hunger, from your food", r.eatBelow), r.eat);

        this.miningMenu(ui, r, x + 560.0F, y + 122.0F);
        MineRules built = r.build();
        if (!built.equals(s.mineRules())) {
            s.setMineRules(built);
        }
    }

    /** Stash at's right side: the place, what it is and how far, or why there is none. */
    private void stashAt(Ui6Context ui, Rules r, float right, float y) {
        Ui6Canvas c = ui.canvas();
        if (AiPlaces.stashes().isEmpty()) {
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.set.no_places", "No saved places yet"), right, y + 20.0F, 14.0F, AiLook.muted(),
                    Ui6Canvas.Align.RIGHT);
            return;
        }

        JobSpec.Place stash = r.stash;
        String name = stash != null ? stash.name() : AiWords.t("ai.mine.pick_stash", "Pick where to stash");
        String words = stash != null ? stashWords(stash) : "";
        float nw = AiLook.medium().width(name, 15.0F);
        float ww = words.isEmpty() ? 0.0F : AiLook.ui().width(words, 13.0F) + 8.0F;
        float left = right - 22.0F - ww - nw - (stash != null ? 26.0F : 0.0F);
        Ui6Input.State st = ui.input.widget("stash_at", left - 8.0F, y + 2.0F, right - left + 8.0F, 36.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        float at = left;
        if (stash != null) {
            AiPlaces.Place place = AiPlaces.all().stream().filter(p -> p.pos().equals(stash.pos())).findFirst().orElse(null);
            AiIcon.PIN.draw(c, at, y + 11.0F, 18.0F, place != null ? place.color() : AiLook.accent());
            at += 26.0F;
        }

        at += ui.textMiddle(AiLook.medium(), name, at, y + 20.0F, 15.0F, stash != null ? AiLook.ink() : AiLook.muted()) + 8.0F;
        if (!words.isEmpty()) {
            ui.textMiddle(AiLook.ui(), words, at, y + 20.0F, 13.0F, AiLook.muted());
        }

        AiIcon.CHEVRON.draw(c, right - 16.0F, y + 12.0F, 16.0F, st.hovered() ? AiLook.muted() : AiLook.faint());
        if (st.clicked()) {
            this.menu = "stash";
        }
    }

    private static String stashWords(JobSpec.Place stash) {
        String dist = AiWords.distance(W2Services.distanceTo(stash.pos(), stash.dimension(), true));
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.dimension().equals(stash.dimension()) && mc.level.isLoaded(stash.pos())
                && mc.level.getBlockEntity(stash.pos()) instanceof net.minecraft.world.Container) {
            return mc.level.getBlockState(stash.pos()).getBlock().getName().getString().toLowerCase(Locale.ROOT) + " · " + dist;
        }

        return dist;
    }

    private static String junkWords(List<String> junk) {
        if (junk.isEmpty()) {
            return AiWords.t("ai.set.junk_none", "nothing");
        }

        StringBuilder out = new StringBuilder();
        for (String id : junk) {
            if (!out.isEmpty()) {
                out.append(", ");
            }

            out.append(AiKit.itemName(id).toLowerCase(Locale.ROOT));
        }

        return out.toString();
    }

    /** The stash list, or Junk's list where each pick puts a block in or takes it out (it stays open). Drawn last. */
    private void miningMenu(Ui6Context ui, Rules r, float right, float top) {
        if ("stash".equals(this.menu)) {
            List<AiPlaces.Place> places = AiPlaces.stashes();
            int n = Math.min(8, places.size());
            String[] items = new String[n];
            String[] subs = new String[n];
            int selected = -1;
            for (int i = 0; i < n; i++) {
                AiPlaces.Place p = places.get(i);
                items[i] = p.name();
                subs[i] = AiWords.coords(p.pos(), p.yKnown()) + " · " + AiWords.distance(W2Services.distanceTo(p.pos(), p.dim(), p.yKnown()));
                if (r.stash != null && r.stash.pos().equals(p.pos())) {
                    selected = i;
                }
            }

            int picked = AiKit.menu(ui, "stash_menu", right - 360.0F, top + 58.0F + 42.0F, 360.0F, items, subs, selected);
            if (picked >= 0) {
                r.stash = places.get(picked).spec();
                this.menu = null;
            } else if (picked == AiKit.MENU_CLOSED) {
                this.menu = null;
            }
        } else if ("junk".equals(this.menu)) {
            String[] items = new String[JUNK.size()];
            for (int i = 0; i < items.length; i++) {
                items[i] = AiKit.itemName(JUNK.get(i));
            }

            float mx = right - 300.0F;
            float my = top + 58.0F * 3.0F - 2.0F + 42.0F;
            my = Math.min(my, this.oy + AiKit.BOARD_H - 12.0F - 12.0F - items.length * 38.0F);
            int picked = AiKit.menu(ui, "junk_menu", mx, my, 300.0F, items, null, -1);
            for (int i = 0; i < items.length; i++) {
                if (r.junk.contains(JUNK.get(i))) {
                    AiIcon.CHECK.draw(ui.canvas(), mx + 300.0F - 34.0F, my + 6.0F + i * 38.0F + 19.0F - 8.0F, 16.0F, AiLook.accent());
                }
            }

            if (picked >= 0) {
                List<String> junk = new ArrayList<>(r.junk);
                if (!junk.remove(JUNK.get(picked))) {
                    junk.add(JUNK.get(picked));
                }

                r.junk = junk;
            } else if (picked == AiKit.MENU_CLOSED) {
                this.menu = null;
            }
        }
    }

    /** {@link MineRules}, one field at a time. */
    private static final class Rules {
        MineRules.FullRule whenFull;
        int slotsLeft;
        JobSpec.@Nullable Place stash;
        List<String> junk;
        boolean fortune;
        List<String> silk;
        boolean neverBreak;
        final int toolFloor;
        boolean hotbar;
        boolean torches;
        boolean eat;
        final int eatBelow;
        MineRules.WhenDone whenDone;

        Rules(MineRules r) {
            this.whenFull = r.whenFull();
            this.slotsLeft = r.slotsLeft();
            this.stash = r.stash();
            this.junk = r.junk();
            this.fortune = r.fortune();
            this.silk = r.silkTouch();
            this.neverBreak = r.neverBreakTool();
            this.toolFloor = r.toolFloor();
            this.hotbar = r.hotbarOnly();
            this.torches = r.torches();
            this.eat = r.eat();
            this.eatBelow = r.eatBelow();
            this.whenDone = r.whenDone();
        }

        MineRules build() {
            return new MineRules(this.whenFull, this.slotsLeft, this.stash, this.junk, this.fortune, this.silk, this.neverBreak,
                    this.toolFloor, this.hotbar, this.torches, this.eat, this.eatBelow, this.whenDone);
        }
    }

    // ------------------------------------------------------------------------------------------------ Look and path (m07)

    /** One switch: its words, and where it reads and writes. */
    private record Switch(String id, String title, String sub, BooleanSupplier on, Consumer<Boolean> set) {
    }

    /**
     * "In the world" (round 2 boards {@code r2-s1/s2-settings-look-*}): Path look first, then the switches, their
     * sub-lines saying what the chosen look draws.
     */
    private static void pathRows(Ui6Context ui, AiSettings s, float x, float y, float w) {
        String[] looks = {AiWords.t("ai.look.waymarks", "Waymarks"), AiWords.t("ai.look.ribbon", "Ribbon")};
        int look = AiLookPrefs.pathLook().ordinal();
        row(ui, x, y, w, AiWords.t("ai.look.style", "Path look"), AiWords.t("ai.look.style_sub", "How the way is drawn on the ground"));
        float sw = AiKit.segWidth(ui, looks, 14.0F);
        int picked = AiKit.seg(ui, "path_look", x + w - sw, y + 4.0F, looks, look, 14.0F, true);
        if (picked != look) {
            AiLookPrefs.setPathLook(AiLookPrefs.PathLook.values()[picked]);
        }

        switches(ui, pathSwitches(s), x, y + 58.0F, w);
    }

    private static List<Switch> pathSwitches(AiSettings s) {
        String key = AiKeysText.go();
        boolean ribbon = AiLookPrefs.pathLook() == AiLookPrefs.PathLook.RIBBON;
        return List.of(
                new Switch("path", AiWords.t("ai.look.path", "Show the path"), ribbon
                        ? AiWords.t("ai.look.path_sub_ribbon", "A ribbon of light at knee height while a job runs")
                        : AiWords.t("ai.look.path_sub_waymarks", "Chevrons on the ground, turn arrows and signs while a job runs"),
                        s::showPath, s::setShowPath),
                new Switch("break_place", AiWords.t("ai.look.break_place", "Blocks to break and place"),
                        AiWords.t("ai.look.break_place_sub2", "Coral to break, mint to place, on the way"), s::showBreakPlace,
                        s::setShowBreakPlace),
                new Switch("beam", AiWords.t("ai.look.beam", "Goal beam"), AiWords.t("ai.look.beam_sub", "A light beam over the goal, seen from far"),
                        s::showGoalBeam, s::setShowGoalBeam),
                new Switch("preview", AiWords.t("ai.look.preview", "Preview before going"), key.isEmpty()
                        ? AiWords.t("ai.look.preview_sub_nokey", "The Go key shows the path first; press again to go")
                        : AiWords.t("ai.look.preview_sub", "{0} shows the path first; press again to go", key),
                        AiLookPrefs::previewFirst, AiLookPrefs::setPreviewFirst));
    }

    /** "On screen": the HUD card, toasts and chat. */
    private static List<Switch> screenSwitches() {
        boolean ribbon = AiLookPrefs.pathLook() == AiLookPrefs.PathLook.RIBBON;
        return List.of(
                new Switch("card", AiWords.t("ai.look.card", "Path card"), ribbon
                        ? AiWords.t("ai.look.card_sub_ribbon", "Progress, the route’s shape and the next step (HUD editor moves it)")
                        : AiWords.t("ai.look.card_sub_waymarks", "The next move big and the two after it (HUD editor moves it)"),
                        AiLookPrefs::pathCard, AiLookPrefs::setPathCard),
                new Switch("toasts", AiWords.t("ai.look.toasts", "Toasts"), AiWords.t("ai.look.toasts_sub", "Arrived, done, safety stops and stuck"),
                        AiLookPrefs::toasts, AiLookPrefs::setToasts),
                new Switch("chat", AiWords.t("ai.look.chat", "Chat lines"), AiWords.t("ai.look.chat_sub", "Also say it in chat"),
                        AiLookPrefs::chatLines, AiLookPrefs::setChatLines));
    }

    private void look(Ui6Context ui, float x, float y) {
        AiSettings s = JelloAi.get().settings();
        AiKit.h2(ui, names()[LOOK], x, y + 26.0F, Ui6Canvas.Align.LEFT);
        AiKit.sect(ui, AiWords.t("ai.look.world", "In the world"), x, y + 76.0F);
        pathRows(ui, s, x, y + 100.0F, 560.0F);
        AiKit.sect(ui, AiWords.t("ai.look.screen", "On screen"), x, y + 410.0F);
        switches(ui, screenSwitches(), x, y + 434.0F, 560.0F);
        AiKit.divV(ui, x + 592.0F, y + 76.0F, 560.0F);
        lookPictures(ui, x + 624.0F, y + 69.0F, 540.0F);
    }

    /**
     * The preview column: a still picture of the chosen look and one of flying, both shipped with the game (no live
     * render), each with its caption.
     */
    private static void lookPictures(Ui6Context ui, float x, float y, float w) {
        boolean ribbon = AiLookPrefs.pathLook() == AiLookPrefs.PathLook.RIBBON;
        float h = w * 0.63F;
        picture(ui, ribbon ? "look-ribbon" : "look-waymarks", ribbon ? AiWords.t("ai.look.ribbon", "Ribbon") : AiWords.t("ai.look.waymarks", "Waymarks"),
                x, y, w, h);
        String caption = ribbon
                ? AiWords.t("ai.look.ribbon_says", "Ribbon: a ribbon of light to the goal, ghost blocks for the bridge, a ring and beam on the goal.")
                : AiWords.t("ai.look.waymarks_says", "Waymarks: chevrons on the ground, a sign for the next turn and the bridge, a pin on the goal.");
        float cy = y + h + 18.0F;
        for (String line : ui.canvas().wrap(AiLook.ui(), caption, 13.0F, w, 2)) {
            ui.textMiddle(AiLook.ui(), line, x, cy, 13.0F, AiLook.muted());
            cy += 16.0F;
        }

        float fy = y + 390.0F;
        float fh = 150.0F;
        picture(ui, "look-flying", AiWords.t("ai.look.flying", "Flying"), x, fy, w, fh);
        ui.textMiddle(AiLook.ui(), AiWords.t("ai.look.flying_says", "Flying always uses the Ribbon, whatever you pick above."), x, fy + fh + 17.0F,
                13.0F, AiLook.muted());
    }

    /** One picture with its name in a dark pill at the top left; a plain tile while the picture is missing. */
    private static void picture(Ui6Context ui, String file, String name, float x, float y, float w, float h) {
        Ui6Canvas c = ui.canvas();
        float r = AiLook.rTile();
        Ui6Texture picture = LookPictures.get(file);
        if (picture != null) {
            c.image(picture, x, y, w, h, r, Ui6Canvas.Fit.COVER, 0xFFFFFFFF);
        } else {
            AiKit.tile(ui, x, y, w, h);
        }

        float pw = ui.textWidth(AiLook.medium(), name, 13.0F) + 22.0F;
        c.roundRect(x + 14.0F, y + 12.0F, pw, 25.0F, 12.5F, 0xB3141820, 0.0F, 0);
        ui.textMiddle(AiLook.medium(), name, x + 25.0F, y + 24.5F, 13.0F, 0xFFFFFFFF);
    }

    private static void switches(Ui6Context ui, List<Switch> list, float x, float y, float w) {
        float ry = y;
        for (Switch sw : list) {
            boolean on = sw.on().getAsBoolean();
            if (toggleRow(ui, sw.id(), x, ry, w, sw.title(), sw.sub(), on) != on) {
                sw.set().accept(!on);
            }

            ry += 58.0F;
        }
    }

    // ------------------------------------------------------------------------------------------------ Server rules (m08)

    private void serverRules(Ui6Context ui, float x, float y) {
        AiSettings s = JelloAi.get().settings();
        Minecraft mc = Minecraft.getInstance();
        Ui6Canvas c = ui.canvas();
        float w = 1160.0F;
        AiKit.h2(ui, names()[RULES], x, y + 26.0F, Ui6Canvas.Align.LEFT);

        // this server
        float top = y + 76.0F;
        ServerData data = mc.getCurrentServer();
        boolean online = data != null && !mc.isLocalServer() && !data.isLan() && data.ip != null && !data.ip.isEmpty();
        boolean inWorld = mc.level != null;
        String host = online ? data.ip : null;
        AiKit.tile(ui, x, top, w, inWorld ? 150.0F : 100.0F);
        float tx = x + 24.0F;
        String title = online ? host : !inWorld ? AiWords.t("ai.srv.no_world", "Not in a world")
                : data != null && data.isLan() ? AiWords.t("ai.srv.lan", "LAN world") : AiWords.t("ai.srv.single", "Singleplayer");
        float hw = ui.textMiddle(AiLook.medium(), title, tx, top + 33.0F, 19.0F, AiLook.ink());
        if (online) {
            AiKit.chip(ui, AiWords.t("ai.srv.this", "This server"), Chip.NEU, false, tx + hw + 12.0F, top + 21.0F, 24.0F, 12.0F);
        }

        ServerRules.Server onFile = online ? ServerRules.server(host) : null;
        String from = !inWorld ? AiWords.t("ai.srv.no_world_sub", "Join a server to see what its rules let Jello AI do.")
                : !online ? AiWords.t("ai.srv.local_sub", "No server rules here")
                : onFile != null ? AiWords.t("ai.srv.listed", "{0} · from Jello’s server list, revision {1}", onFile.name(), ServerRules.book().revision)
                : AiWords.t("ai.srv.unlisted", "Not on Jello’s server list, so its rules weren’t checked");
        ui.textMiddle(AiLook.ui(), from, tx, top + 58.0F, 13.0F, AiLook.muted());
        if (inWorld) {
            this.ruleRow(ui, s, tx, top + 92.0F, AiWords.t("ai.srv.walk", "Bots and auto walking"),
                    online ? ServerLocks.aiVerdict("JelloAiWalk") : null, online, false, host);
            this.ruleRow(ui, s, tx, top + 122.0F, AiWords.t("ai.srv.mine", "Auto mining"),
                    online ? ServerLocks.aiVerdict("JelloAiMine") : null, online, true, host);
        }

        // your answers
        float ay = top + (inWorld ? 150.0F : 100.0F) + 28.0F;
        AiKit.sect(ui, AiWords.t("ai.srv.answers", "Your answers"), x, ay);
        TreeSet<String> hosts = new TreeSet<>(s.serverAnswers().keySet());
        hosts.addAll(s.rulesAcknowledged().keySet());
        float ry = ay + 25.0F;
        if (hosts.isEmpty()) {
            AiKit.divH(ui, x, ry, w);
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.srv.no_answers", "None yet. Jello asks on a server whose rules don’t say."),
                    x, ry + 24.0F, 14.0F, AiLook.muted());
            ry += 48.0F;
        }

        int shown = 0;
        for (String h : hosts) {
            if (shown == 6) {
                AiKit.divH(ui, x, ry, w);
                ui.textMiddle(AiLook.ui(), AiWords.t("ai.srv.more", "and {0} more", hosts.size() - shown), x, ry + 24.0F, 14.0F, AiLook.muted());
                ry += 48.0F;
                break;
            }

            AiKit.divH(ui, x, ry, w);
            ui.textMiddle(AiLook.ui(), h, x, ry + 24.0F, 15.0F, AiLook.ink());
            ui.textMiddle(AiLook.ui(), answerWords(s, h), x + 300.0F, ry + 24.0F, 14.0F, AiLook.muted());
            if (link(ui, AiKit.part("forget", h), AiWords.t("ai.srv.forget", "Forget"), x + w - 10.0F, ry + 24.0F)) {
                s.forgetServerAnswer(h);
                s.forgetRulesAcknowledged(h);
            }

            ry += 48.0F;
            shown++;
        }

        AiIcon.SHIELD.draw(c, x + 2.0F, ry + 16.0F, 16.0F, AiLook.muted());
        ui.textMiddle(AiLook.ui(), AiWords.t("ai.srv.note", "Singleplayer and LAN have no rules; Jello AI always works there."),
                x + 26.0F, ry + 24.0F, 13.0F, AiLook.muted());
    }

    /** One activity on the card: its name, a chip for what the rules say, and what that means here. */
    private void ruleRow(Ui6Context ui, AiSettings s, float x, float cy, String title, ServerRules.@Nullable Verdict verdict, boolean online,
                         boolean mining, @Nullable String host) {
        ui.textMiddle(AiLook.ui(), title, x, cy, 15.0F, AiLook.ink());
        String chip;
        Chip kind;
        String words;
        if (!online) {
            chip = AiWords.t("ai.srv.allowed", "Allowed");
            kind = Chip.OK;
            words = AiWords.t("ai.srv.local", "Jello AI always works here");
        } else if (verdict != null && verdict.kind() == ServerRules.Kind.ALLOWED) {
            chip = AiWords.t("ai.srv.allowed", "Allowed");
            kind = Chip.OK;
            words = AiWords.t("ai.srv.rules_allow", "Its rules allow it");
        } else if (verdict != null && verdict.locks()) {
            chip = AiWords.t("ai.srv.banned", "Banned");
            kind = Chip.BAD;
            words = mining ? AiWords.t("ai.srv.banned_mine", "Jello Legit: off · Jello mode: warns")
                    : AiWords.t("ai.srv.banned_walk", "Jello Legit: guide only · Jello mode: warns");
            if (host != null && s.rulesAcknowledged().containsKey(host)) {
                words += AiWords.t("ai.srv.read", " · you read the rules");
            }
        } else {
            chip = AiWords.t("ai.srv.asks", "Asks");
            kind = Chip.WA;
            Boolean answer = host != null ? s.serverAnswers().get(host) : null;
            words = answer == null ? AiWords.t("ai.srv.asks_first", "Jello Legit asks you the first time")
                    : answer ? AiWords.t("ai.srv.you_allowed", "You allowed it here") : AiWords.t("ai.srv.you_guide", "You chose Guide only here");
        }

        float cw = AiKit.chip(ui, chip, kind, false, x + 272.0F, cy - 11.0F, 22.0F, 12.0F);
        ui.textMiddle(AiLook.ui(), words, x + 272.0F + cw + 12.0F, cy, 13.0F, AiLook.muted());
    }

    private static String answerWords(AiSettings s, String host) {
        List<String> parts = new ArrayList<>();
        Boolean allow = s.serverAnswers().get(host);
        if (allow != null) {
            parts.add(allow ? AiWords.t("ai.srv.answer_allow", "Allowed automation") : AiWords.t("ai.srv.answer_no", "Said no"));
        }

        Boolean dontAsk = s.rulesAcknowledged().get(host);
        if (dontAsk != null) {
            parts.add(dontAsk ? AiWords.t("ai.srv.answer_read_quiet", "Rules read · don’t show again") : AiWords.t("ai.srv.answer_read", "Rules read"));
        }

        return String.join(" · ", parts);
    }

    // ------------------------------------------------------------------------------------------------ links

    /** Accent words that act as a button ("Edit", "Forget"), right-aligned at {@code right}, centred on {@code cy}. */
    private static boolean link(Ui6Context ui, Object id, String text, float right, float cy) {
        float w = AiLook.ui().width(text, 14.0F);
        Ui6Input.State st = ui.input.widget(id, right - w - 6.0F, cy - 14.0F, w + 12.0F, 28.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        int color = st.hovered() ? Ui6Color.darken(AiLook.accent(), 0.12F) : AiLook.accent();
        ui.textMiddle(AiLook.ui(), text, right, cy, 14.0F, color, Ui6Canvas.Align.RIGHT);
        return st.clicked();
    }
}
