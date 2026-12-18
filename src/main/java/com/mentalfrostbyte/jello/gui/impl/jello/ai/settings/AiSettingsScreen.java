package com.mentalfrostbyte.jello.gui.impl.jello.ai.settings;

import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.EngineCard;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKeysText;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.settings.BaritoneSettingsScreen;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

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

    private static final float X = 200.0F;
    private static final float Y = 196.0F;
    private static final float W = 1520.0F;
    private static final float H = 724.0F;
    private static final float NAV_W = 286.0F;
    private static final AiIcon[] ICONS = {AiIcon.GEAR, AiIcon.NAV, AiIcon.SHIELD, AiIcon.BOX, AiIcon.EYE, AiIcon.KEYBOARD, AiIcon.LOCK};

    private int page;
    private final Ui6TextModel search = new Ui6TextModel().maxLength(40);

    public AiSettingsScreen(@Nullable Screen parent, int page) {
        super("Settings", parent);
        this.page = Math.max(0, Math.min(RULES, page));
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
            "look path world colour beam break place",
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
        switch (this.page) {
            case ENGINE -> this.engine(ui, cx, y);
            case MOVEMENT, SAFETY -> this.safety(ui, cx, y);
            case KEYS -> this.keys(ui, cx, y);
            default -> this.waiting(ui, cx, y);
        }
    }

    // ------------------------------------------------------------------------------------------------ nav

    private void nav(Ui6Context ui, float x, float y) {
        AiKit.sect(ui, AiWords.t("ai.set.section", "Jello AI"), x + 30.0F, y + 28.0F);
        String[] names = names();
        String query = this.search.text().trim().toLowerCase(Locale.ROOT);
        Ui6Canvas c = ui.canvas();
        for (int i = 0; i < names.length; i++) {
            float ry = y + 56.0F + i * 52.0F;
            boolean on = i == this.page;
            boolean match = query.isEmpty() || names[i].toLowerCase(Locale.ROOT).contains(query) || WORDS[i].contains(query);
            Ui6Input.State st = AiKit.row(ui, AiKit.part("nav", i), x + 18.0F, ry, 248.0F, 48.0F, on, true);
            if (st.clicked()) {
                this.page = i;
            }

            c.push();
            if (!match) {
                c.opacity(0.35F);
            }

            int color = on ? AiLook.accent() : AiLook.muted();
            ICONS[i].draw(c, x + 30.0F, ry + 14.0F, 20.0F, color);
            ui.textMiddle(AiLook.ui(), names[i], x + 62.0F, ry + 24.0F, 16.0F, on ? AiLook.accent() : AiLook.ink());
            c.pop();
        }

        AiKit.field(ui, "search", this.search, x + 18.0F, y + H - 70.0F, 248.0F, 38.0F,
                AiWords.t("ai.set.search", "Search settings"), AiIcon.SEARCH);
        if (this.search.submitted() && !query.isEmpty()) {
            for (int i = 0; i < names.length; i++) {
                if (names[i].toLowerCase(Locale.ROOT).contains(query) || WORDS[i].contains(query)) {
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
            case AUTO -> AiWords.t("ai.set.engine_auto", "Auto uses Jello AI, and hands a job to Baritone only when Jello AI can’t do it yet");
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
                : e.state() == EngineCard.State.NOT_INSTALLED ? AiWords.t("ai.engine.addon_off", "Add-on, switch it on in the launcher")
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

    // ------------------------------------------------------------------------------------------------ pages without boards

    private void waiting(Ui6Context ui, float x, float y) {
        AiKit.h2(ui, names()[this.page], x, y + 26.0F, Ui6Canvas.Align.LEFT);
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.set.waiting", "This page comes in a later beta 5 build."), x, y + 80.0F, 15.0F, AiLook.muted());
    }
}
