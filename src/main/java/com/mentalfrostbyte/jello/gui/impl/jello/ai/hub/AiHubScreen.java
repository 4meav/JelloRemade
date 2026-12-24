package com.mentalfrostbyte.jello.gui.impl.jello.ai.hub;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.ai.render.AiHudWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainRunner;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.report.AiReports;
import com.mentalfrostbyte.jello.ai.report.AwaySummary;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiFarmWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiGoalWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiHooks;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKeysText;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiMap;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiReportWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.Routines;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Avatar;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.impl.AutoWaypoints;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Jello AI Hub (boards 01 to 06, and board 15's guide-only variant): what runs now and its answers on the left, the
 * start tiles in the middle, the queue, recent places and the engines on the right. Replaces the Baritone hub.
 */
public final class AiHubScreen extends AiScreen {
    private static final float CX = 260.0F;
    private static final float CY = 214.0F;
    private static final float CW = 1400.0F;
    private static final float CH = 708.0F;
    private static final float COL_A = 486.0F;
    private static final float COL_B = 966.0F;
    private static final int[] PIN_COLORS = {0xFF3D99F6, 0xFF34C759, 0xFFF5A524, 0xFFAF52DE};

    /** The safety-stop or stuck answer picked in the list; reset when the question changes. */
    private int picked;
    private @Nullable Object pickedFor;
    /** "While you were away", until it was read or put off. */
    private @Nullable AwaySummary away;
    private int reports;
    private long readAt;
    private long readChanges = -1L;
    /** In the Jello Hub: everything about the running job instead of the short card. */
    private boolean details;
    /** The queued job being dragged there, or -1. */
    private long dragged = -1L;

    public AiHubScreen(@Nullable Screen parent) {
        super("Jello AI", parent);
    }

    @Override
    public HubPage hubPage() {
        return HubPage.JOBS;
    }

    @Override
    protected Board board() {
        return new Board(0.0F, 0.0F, JelloHub.PANE_W, JelloHub.PANE_H);
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        if (this.inHub()) {
            this.jobsPage(ui);
            return;
        }

        JelloAi ai = JelloAi.get();
        AiStatus st = ai.status();
        float cx = this.ox + CX;
        float cy = this.oy + CY;

        this.readReports();
        // Back after a job ran: the card first, what the job itself has to say after it.
        boolean back = this.away != null && !st.active();
        this.header(ui, ai, st, cx, cy);
        AiKit.card(ui, cx, cy, CW, CH);
        AiKit.divV(ui, cx + COL_A, cy + 28.0F, CH - 56.0F);
        AiKit.divV(ui, cx + COL_B, cy + 28.0F, CH - 56.0F);

        if (back) {
            this.idle(ui, ai, cx, cy);
        } else {
            this.columnA(ui, ai, st, cx, cy);
        }

        AiStatus.GoalRun goal = back ? null : st.goal();
        if (goal != null) {
            // Board G2: a goal's steps and the night's log, also once it is done (to read in the morning).
            AiGoalHub.steps(ui, goal, cx + COL_A, cy, COL_B - COL_A, CH);
            AiGoalHub.log(ui, goal, cx + COL_B, cy, CW - COL_B, CH);
        } else {
            this.columnB(ui, ai, cx + COL_A, cy);
            this.columnC(ui, ai, st, cx + COL_B, cy);
        }

        AiHooks.HubBox box = AiHooks.hubBox();
        String[] boxKey = box != null ? box.footerKey() : null;
        AiKit.footerKeys(ui, cx + 4.0F, cy + CH + 22.0F,
                boxKey != null ? boxKey[0] : "", boxKey != null ? boxKey[1] : "",
                AiKeysText.go(), AiWords.t("ai.hub.key_go", "Go to what you look at"),
                AiKeysText.pause(), AiWords.t("ai.hub.key_pause", "Pause or resume"),
                AiKeysText.stop(), AiWords.t("ai.hub.key_stop", "Stop"),
                AiKeysText.spotlight(), AiWords.t("ai.hub.key_spotlight", "Spotlight: “mine diamonds”"),
                "Esc", AiWords.t("ai.hub.key_close", "Close"));
    }

    /** How many reports there are, and the away card: looked at once a second, and when one changed. */
    private void readReports() {
        AiReports all = AiReports.get();
        long now = System.currentTimeMillis();
        if (all == null || all.changes() == this.readChanges && now - this.readAt < 1000L) {
            return;
        }

        this.readChanges = all.changes();
        this.readAt = now;
        this.reports = all.reports().size();
        this.away = all.awayCard();
    }

    // ------------------------------------------------------------------------------------------------ the Jello Hub's page

    /** Board S2, the Jello Hub's Jobs: what can start on the left, what runs now and next on the right. */
    private void jobsPage(Ui6Context ui) {
        JelloAi ai = JelloAi.get();
        AiStatus st = ai.status();
        this.readReports();
        boolean back = this.away != null && !st.active();
        boolean asks = st.phase() == AiStatus.Phase.SAFETY_STOP || st.phase() == AiStatus.Phase.STUCK;
        boolean done = !back && st.phase() == AiStatus.Phase.DONE;
        boolean whole = back || asks || done || this.details && st.active();
        float x = this.ox;
        float y = this.oy;
        float rx = x + JelloHub.PANE_W - COL_A;
        float left = JelloHub.PANE_W - COL_A - 28.0F;
        AiStatus.GoalRun goal = back ? null : st.goal();
        if (goal != null && whole) {
            // Board G2: a goal's steps and the night's log, also once it is done (to read in the morning).
            AiKit.tile(ui, x, y, left, CH);
            AiKit.divV(ui, x + COL_B - COL_A, y + 28.0F, CH - 56.0F);
            AiGoalHub.steps(ui, goal, x, y, COL_B - COL_A, CH);
            AiGoalHub.log(ui, goal, x + COL_B - COL_A, y, left - (COL_B - COL_A), CH);
        } else {
            this.start(ui, ai, x, y, left);
        }

        if (whole) {
            AiKit.tile(ui, rx, y, COL_A, CH);
            if (back) {
                this.idle(ui, ai, rx, y);
            } else {
                this.columnA(ui, ai, st, rx, y);
            }

            if (done || this.details && !asks) {
                Ui6Input.State close = ui.input.widget("detailsClose", rx + COL_A - 48.0F, y + 32.0F, 32.0F, 32.0F, true);
                AiIcon.X.draw(ui.canvas(), rx + COL_A - 41.0F, y + 39.0F, 18.0F, close.hovered() || close.focusVisible() ? AiLook.ink() : AiLook.muted());
                if (close.hovered()) {
                    ui.cursor(CursorTypes.POINTING_HAND);
                }

                if (close.clicked()) {
                    this.details = false;
                    if (done) {
                        ai.dismiss();
                    }
                }
            }

            return;
        }

        this.now(ui, ai, st, rx, y);
        this.next(ui, ai, rx, y + 278.0F);
        this.hubPlaces(ui, ai, rx, y + 506.0F);
    }

    private void start(Ui6Context ui, JelloAi ai, float x, float y, float w) {
        AiKit.sect(ui, AiWords.t("ai.hub.start_job", "Start a job"), x, y);
        boolean guide = guideOnly(ai);
        boolean mineOff = ai.permission(Permission.Activity.MINE).value() == Permission.Value.OFF;
        Permission.Value farming = ai.permission(Permission.Activity.FARM).value();
        boolean farmOff = farming == Permission.Value.OFF;
        boolean farmGuide = farming == Permission.Value.GUIDE_ONLY;
        String off = AiWords.t("ai.hub.off_here", "Off on this server");
        float tw = (w - 28.0F) / 3.0F;
        float ty = y + 26.0F;
        this.jobTile(ui, 0, x, ty, tw, "minecraft:compass", AiWords.t("ai.tile.goto", "Go to"),
                guide ? AiWords.t("ai.tile.goto_guide", "Shows the route") : AiWords.t("ai.tile.goto_short", "Place, player or spot"),
                guide ? "guide" : null, true, () -> AiScreens.goTo(this, shift()));
        this.jobTile(ui, 1, x, ty, tw, "minecraft:diamond_pickaxe", AiWords.t("ai.tile.mine", "Mine"),
                mineOff ? off : AiWords.t("ai.tile.mine_short", "Ores, strip or branch"), mineOff ? "lock" : null, !mineOff,
                () -> AiScreens.mine(this, shift()));
        this.jobTile(ui, 2, x, ty, tw, "minecraft:wheat", AiWords.t("ai.farming.title", "Farm"),
                farmOff ? off : farmGuide ? AiWords.t("ai.tile.farm_guide", "Marks the ripe crops") : AiWords.t("ai.tile.farm_short", "Harvest and replant"),
                farmOff ? "lock" : farmGuide ? "guide" : null, !farmOff, () -> AiScreens.farm(this, shift()));
        this.jobTile(ui, 3, x, ty, tw, "minecraft:diamond_shovel", AiWords.t("ai.tile.area", "Area"),
                mineOff ? off : AiWords.t("ai.tile.area_short", "Clear, fill or wall a box"), mineOff ? "lock" : null, !mineOff,
                () -> AiScreens.area(this, shift()));
        this.jobTile(ui, 4, x, ty, tw, null, AiWords.t("ai.tile.follow", "Follow"),
                guide ? off : AiWords.t("ai.tile.follow_sub", "A player or a mob"), guide ? "lock" : null, !guide,
                () -> AiScreens.follow(this, shift()));
        this.jobTile(ui, 5, x, ty, tw, "minecraft:filled_map", AiWords.t("ai.tile.explore", "Explore"),
                guide ? off : AiWords.t("ai.tile.explore_sub", "Walk into new chunks"), guide ? "lock" : null, !guide,
                () -> AiActions.run(new JobSpec.Explore(null, 0, AiWords.t("ai.tile.explore", "Explore")), shift()));

        float at = y + 262.0F;
        AiHooks.HubBox box = AiHooks.hubBox();
        if (box != null) {
            AiKit.sect(ui, AiWords.t("ai.hub.say", "Or say it"), x, at);
            box.draw(ui, x, at + 26.0F, w, 58.0F);
            at += 112.0F;
        }

        this.routines(ui, x, at, w);
    }

    /** {@code item} null: the player's own face. */
    private void jobTile(Ui6Context ui, int i, float left, float top, float w, @Nullable String item, String title, String sub,
                         @Nullable String badge, boolean enabled, Runnable action) {
        float x = left + (i % 3) * (w + 14.0F);
        float y = top + (i / 3) * 112.0F;
        Ui6Canvas c = ui.canvas();
        c.push();
        if (!enabled) {
            c.opacity(0.5F);
        }

        Ui6Input.State st = AiKit.tileButton(ui, AiKit.part("job", i), x, y, w, 98.0F, enabled);
        if (item != null) {
            AiKit.item(ui, item, x + 22.0F, y + 30.0F, 38.0F);
        } else if (this.minecraft.player != null) {
            Ui6Avatar.head(ui, this.minecraft.player.getSkin().body().texturePath(), x + 22.0F, y + 30.0F, 38.0F);
        }

        float room = w - 98.0F;
        if ("guide".equals(badge)) {
            String text = AiWords.t("ai.hub.guide_chip", "Guide");
            float cw = AiKit.chipWidth(ui, text, false, 11.5F);
            AiKit.chip(ui, text, Chip.AC, false, x + w - 12.0F - cw, y + 12.0F, 20.0F, 11.5F);
            room -= cw;
        } else if ("lock".equals(badge)) {
            AiIcon.LOCK.draw(c, x + w - 28.0F, y + 12.0F, 16.0F, AiLook.faint());
            room -= 16.0F;
        }

        AiKit.textFit(ui, AiLook.ui(), title, x + 78.0F, y + 29.0F, 18.0F, AiLook.ink(), room);
        AiKit.textFit(ui, AiLook.ui(), sub, x + 78.0F, y + 53.0F, 14.0F, AiLook.muted(), w - 92.0F);
        c.pop();
        if (st.clicked()) {
            action.run();
        }
    }

    private void routines(Ui6Context ui, float x, float y, float w) {
        AiKit.sect(ui, AiWords.t("ai.hub.routines", "Routines"), x, y);
        if (hubLink(ui, "newRoutine", AiWords.t("ai.hub.routine_new", "New routine"), true, x + w, y)) {
            ChainScreen.open(true);
        }

        List<Routines.Routine> all = Routines.all();
        float top = y + 26.0F;
        if (all.isEmpty()) {
            AiKit.dashedBox(ui, x, top, w, 96.0F, AiLook.rTile(), 1.5F, 0x29000000);
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.hub.routines_none", "Chain jobs and run them on a trigger"), x + w * 0.5F, top + 48.0F,
                    15.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
            return;
        }

        float h = this.oy + JelloHub.PANE_H - top;
        Ui6Scroll scroll = Ui6Scroll.of(ui, "routines");
        float at = top - scroll.begin(ui, "routines", x, top, w, h, all.size() * 70.0F - 10.0F);
        for (Routines.Routine r : all) {
            if (at + 60.0F > top && at < top + h) {
                Ui6Input.State st = AiKit.tileButton(ui, AiKit.part("routine", r.name()), x, at, w, 60.0F, true);
                boolean manual = r.trigger().manual();
                float cw = 46.0F;
                boolean control = false;
                if (manual) {
                    String run = AiWords.t("ai.hub.routine_run", "Run");
                    cw = AiKit.buttonWidth(ui, Btn.SEC, run, AiIcon.PLAY, true);
                    control = AiKit.button(ui, AiKit.part("routineRun", r.name()), x + w - 20.0F - cw, at + 14.0F, Btn.SEC, run, AiIcon.PLAY, true, true);
                    if (control) {
                        String why = ChainRunner.get().run(r.name(), r.steps());
                        if (why != null) {
                            AiActions.toast(AiWords.t("ai.toast.refused", "Jello AI can't do that"), why);
                        }
                    }
                } else {
                    boolean on = AiKit.toggle(ui, AiKit.part("routineOn", r.name()), x + w - 66.0F, at + 16.5F, r.armed(), true);
                    control = on != r.armed();
                    if (control) {
                        Routines.setArmed(r.name(), on);
                    }
                }

                AiKit.textFit(ui, AiLook.ui(), r.name(), x + 20.0F, at + 12.0F, 16.0F, AiLook.ink(), w - 60.0F - cw);
                AiKit.textFit(ui, AiLook.ui(), r.sentence(), x + 20.0F, at + 33.0F, 13.5F, AiLook.muted(), w - 60.0F - cw);
                if (st.clicked() && !control) {
                    ChainScreen.openRoutine(r);
                    scroll.end(ui);
                    return;
                }
            }

            at += 70.0F;
        }

        scroll.end(ui);
    }

    /** An accent link ending at {@code right}: "+ New routine", or "Map ›". */
    private static boolean hubLink(Ui6Context ui, Object id, String text, boolean plus, float right, float y) {
        float w = ui.textWidth(AiLook.ui(), text, 15.0F) + 20.0F;
        Ui6Input.State st = ui.input.widget(id, right - w - 6.0F, y - 9.0F, w + 12.0F, 28.0F, true);
        int ink = st.hovered() ? Ui6Color.darken(AiLook.accent(), 0.12F) : AiLook.accent();
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        if (st.focusVisible()) {
            ui.canvas().roundRect(right - w - 6.0F, y - 9.0F, w + 12.0F, 28.0F, 8.0F, 0, 2.0F, AiLook.accent(0.5F));
        }

        if (plus) {
            AiIcon.PLUS.draw(ui.canvas(), right - w, y - 2.5F, 15.0F, ink);
            ui.textMiddle(AiLook.ui(), text, right - w + 20.0F, y + 5.0F, 15.0F, ink);
        } else {
            ui.textMiddle(AiLook.ui(), text, right - w, y + 5.0F, 15.0F, ink);
            AiIcon.CHEVRON.draw(ui.canvas(), right - 15.0F, y - 2.5F, 15.0F, ink);
        }

        return st.clicked();
    }

    /** What runs, in short: the card the HUD has too, with its buttons. */
    private void now(Ui6Context ui, JelloAi ai, AiStatus st, float x, float y) {
        AiKit.tile(ui, x, y, COL_A, 262.0F);
        AiKit.sect(ui, AiWords.t("ai.hub.now", "Now"), x + 22.0F, y + 20.0F);
        JobSpec job = st.job();
        AiHudWords.Card card = st.active() ? AiHudWords.card(st, ai.route(), ai.legit(), ai.permission(Permission.Activity.WALK), System.currentTimeMillis()) : null;
        if (card == null || job == null) {
            Ui6Canvas c = ui.canvas();
            c.circle(x + 50.0F, y + 82.0F, 28.0F, AiLook.accentSoft());
            AiIcon.NAV.drawCentered(c, x + 50.0F, y + 82.0F, 26.0F, AiLook.accent());
            AiKit.textFit(ui, AiLook.medium(), AiWords.t("ai.hub.nothing", "Nothing running"), x + 94.0F, y + 57.0F, 22.0F, AiLook.ink(), COL_A - 116.0F);
            String text = ai.available() ? AiWords.t("ai.hub.idle_text", "Pick something, look at a spot and press {0}, or type **.ai** in chat.", AiKeysText.go())
                    : ai.unavailableReason() != null ? ai.unavailableReason() : "";
            AiKit.para(ui, text, x + 94.0F, y + 86.0F, COL_A - 116.0F, 14.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3);
            List<JobRecord> history = ai.history();
            if (!history.isEmpty()) {
                JobRecord last = history.getFirst();
                AiKit.divH(ui, x + 22.0F, y + 166.0F, COL_A - 44.0F);
                AiKit.item(ui, AiWords.jobIcon(last.spec()), x + 24.0F, y + 194.0F, 30.0F);
                AiKit.textFit(ui, AiLook.ui(), AiWords.recordTitle(last), x + 70.0F, y + 189.0F, 16.0F, AiLook.ink(), COL_A - 92.0F);
                AiKit.textFit(ui, AiLook.ui(), AiWords.outcome(last.outcome()) + " · " + AiWords.clock(last.durationMs()) + " · " + AiWords.ago(last.endedAtMs()),
                        x + 70.0F, y + 211.0F, 13.5F, AiLook.muted(), COL_A - 92.0F);
            }

            return;
        }

        if (hubLink(ui, "details", AiWords.t("ai.hub.details", "Details"), false, x + COL_A - 22.0F, y + 20.0F)) {
            this.details = true;
        }

        AiKit.item(ui, AiWords.jobIcon(job), x + 22.0F, y + 52.0F, 44.0F);
        AiKit.textFit(ui, AiLook.medium(), card.title(), x + 84.0F, y + 51.0F, 22.0F, AiLook.ink(), COL_A - 106.0F);
        String sub = card.status().isEmpty() || card.sub().startsWith(card.status()) ? card.sub() : card.sub().isEmpty() ? card.status() : card.status() + " · " + card.sub();
        AiKit.textFit(ui, AiLook.ui(), sub, x + 84.0F, y + 79.0F, 15.0F, card.tone() == AiHudWords.Tone.WARN ? AiLook.warnInk() : AiLook.muted(), COL_A - 106.0F);
        if (card.fraction() >= 0.0F) {
            AiKit.bar(ui, x + 22.0F, y + 121.0F, COL_A - 44.0F, card.fraction());
        }

        String line = st.mining() != null && st.mining().wanted() > 0 ? AiWords.num(st.mining().gained()) + " " + AiWords.t("ai.hub.of", "of {0}", AiWords.num(st.mining().wanted()))
                : !card.facts().isEmpty() ? card.facts() : st.message() != null ? st.message() : "";
        if (st.againstRules()) {
            line = AiWords.t("ai.hub.against_rules", "Against this server’s rules");
        }

        AiKit.textFit(ui, AiLook.ui(), line, x + 22.0F, y + 140.0F, 14.5F, st.againstRules() ? AiLook.danger() : AiLook.muted(), COL_A - 44.0F);
        boolean paused = st.phase() == AiStatus.Phase.PAUSED;
        boolean guiding = st.phase() == AiStatus.Phase.GUIDING;
        List<AiKit.Button> row = new ArrayList<>();
        if (!guiding) {
            row.add(new AiKit.Button("pause", Btn.PRI, paused ? AiWords.t("ai.btn.resume", "Resume") : AiWords.t("ai.btn.pause", "Pause"),
                    paused ? AiIcon.PLAY : AiIcon.PAUSE));
        }

        row.add(new AiKit.Button("stop", Btn.SEC, guiding ? AiWords.t("ai.btn.stop_guiding", "Stop guiding") : AiWords.t("ai.btn.stop", "Stop"), null));
        Object hit = AiKit.buttons(ui, x + 22.0F, y + 198.0F, COL_A - 44.0F, 12.0F, row);
        if ("pause".equals(hit)) {
            ai.togglePause();
        } else if ("stop".equals(hit)) {
            ai.stop();
        }
    }

    /** The queue: dragged into order, the cross takes one out. */
    private void next(Ui6Context ui, JelloAi ai, float x, float y) {
        AiKit.tile(ui, x, y, COL_A, 212.0F);
        AiKit.sect(ui, AiWords.t("ai.hub.next", "Next"), x + 22.0F, y + 20.0F);
        List<QueuedJob> queue = ai.queue();
        if (hubLink(ui, "queue", queue.size() > 3 ? AiWords.t("ai.hub.next_all", "All {0} and history", queue.size()) : AiWords.t("ai.hub.next_history", "Queue and history"),
                false, x + COL_A - 22.0F, y + 20.0F)) {
            AiScreens.queue(this);
            return;
        }

        if (queue.isEmpty()) {
            this.dragged = -1L;
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.hub.nothing_queued", "Nothing queued"), x + COL_A * 0.5F, y + 106.0F, 16.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
            ui.textMiddle(AiLook.ui(), ui.canvas().fit(AiLook.ui(), AiWords.t("ai.hub.queue_short", "Shift-click a start tile to line jobs up"), 13.5F, COL_A - 44.0F),
                    x + COL_A * 0.5F, y + 131.0F, 13.5F, AiLook.muted(), Ui6Canvas.Align.CENTER);
            return;
        }

        float top = y + 46.0F;
        int shown = Math.min(3, queue.size());
        int drop = Math.clamp((int) Math.floor((ui.input.pointerY() - top) / 49.0F), 0, shown - 1);
        if (this.dragged >= 0L && !ui.input.isPointerDown()) {
            ai.moveQueued(this.dragged, drop);
            this.dragged = -1L;
            queue = ai.queue();
            shown = Math.min(3, queue.size());
        }

        for (int i = 0; i < shown; i++) {
            QueuedJob q = queue.get(i);
            boolean held = q.id() == this.dragged;
            float ry = held ? Math.clamp(ui.input.pointerY() - 24.5F, top, top + (shown - 1) * 49.0F) : top + i * 49.0F;
            float mid = ry + 24.5F;
            Ui6Input.State grip = ui.input.widget(AiKit.part("grip", q.id()), x + 14.0F, ry + 6.0F, 32.0F, 37.0F, true);
            AiIcon.DRAG.draw(ui.canvas(), x + 21.0F, mid - 9.0F, 18.0F, held || grip.hovered() ? AiLook.muted() : AiLook.faint());
            if (grip.hovered() || held) {
                ui.cursor(CursorTypes.RESIZE_NS);
            }

            if (grip.pressedNow() && this.dragged < 0L) {
                this.dragged = q.id();
            }

            AiKit.item(ui, AiWords.jobIcon(q.spec()), x + 54.0F, mid - 13.0F, 26.0F);
            AiKit.textFit(ui, AiLook.ui(), AiWords.jobName(q.spec()), x + 94.0F, mid - 9.6F, 16.0F, AiLook.ink(), COL_A - 150.0F);
            Ui6Input.State remove = ui.input.widget(AiKit.part("unqueue", q.id()), x + COL_A - 46.0F, mid - 15.0F, 30.0F, 30.0F, true);
            AiIcon.X.draw(ui.canvas(), x + COL_A - 38.0F, mid - 7.5F, 15.0F, remove.hovered() || remove.focusVisible() ? AiLook.danger() : AiLook.faint());
            if (remove.hovered()) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            if (remove.clicked()) {
                ai.removeQueued(q.id());
            }
        }
    }

    private void hubPlaces(Ui6Context ui, JelloAi ai, float x, float y) {
        float h = JelloHub.PANE_H - 506.0F;
        AiKit.tile(ui, x, y, COL_A, h);
        AiKit.sect(ui, AiWords.t("ai.hub.places", "Places"), x + 22.0F, y + 20.0F);
        if (hubLink(ui, "map", AiWords.t("ai.hub.map", "Map"), false, x + COL_A - 22.0F, y + 20.0F)) {
            UxScreens.openByName(UxScreens.MAPS);
            return;
        }

        List<Place> places = this.places(ai);
        if (places.isEmpty()) {
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.hub.places_none", "Where it goes shows up here"), x + COL_A * 0.5F, y + h * 0.5F + 6.0F, 14.0F, AiLook.muted(),
                    Ui6Canvas.Align.CENTER);
        }

        float ry = y + 44.0F;
        for (int i = 0; i < places.size(); i++, ry += 52.0F) {
            Place p = places.get(i);
            Ui6Input.State st = AiKit.row(ui, AiKit.part("place", i), x + 10.0F, ry, COL_A - 20.0F, 48.0F, false, true);
            AiIcon.PIN.draw(ui.canvas(), x + 22.0F, ry + 14.0F, 20.0F, p.color());
            double d = W2Services.distanceTo(p.pos(), p.dim(), p.yKnown());
            float dw = ui.textMiddle(AiLook.ui(), d >= 0 ? AiWords.distance(d) : AiWords.dimension(p.dim()), x + COL_A - 24.0F, ry + 24.0F, 14.0F, AiLook.muted(),
                    Ui6Canvas.Align.RIGHT);
            AiKit.textFit(ui, AiLook.ui(), p.name(), x + 56.0F, ry + 14.4F, 16.0F, AiLook.ink(), COL_A - 92.0F - dw);
            if (st.clicked()) {
                AiActions.run(new JobSpec.GoTo(p.pos(), p.dim(), p.yKnown(), p.name(), p.yKnown() ? JobSpec.Precision.NEAR : JobSpec.Precision.COLUMN, 2, false, false), shift());
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ header

    private void header(Ui6Context ui, JelloAi ai, AiStatus st, float cx, float cy) {
        AiKit.title(ui, "Jello AI", cx, cy - 80.0F);
        AiHooks.HubBox box = AiHooks.hubBox();
        if (box != null) {
            box.draw(ui, cx + 300.0F, cy - 84.0F, CW - 300.0F, 60.0F);
        } else {
            AiKit.engineLabel(ui, cx + CW, cy - 58.0F);
        }
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        AiHooks.HubBox box = AiHooks.hubBox();
        return box != null && box.keyPressed(event) || super.keyPressed(event);
    }

    // ------------------------------------------------------------------------------------------------ column A

    private void columnA(Ui6Context ui, JelloAi ai, AiStatus st, float x, float y) {
        switch (st.phase()) {
            case IDLE -> this.idle(ui, ai, x, y);
            case DONE -> this.done(ui, ai, st, x, y);
            case SAFETY_STOP -> this.safetyStop(ui, ai, st, x, y);
            case STUCK -> this.stuck(ui, ai, st, x, y);
            default -> {
                if (st.job() instanceof JobSpec.Goal g && st.goal() != null) {
                    this.goal(ui, ai, st, g, st.goal(), x, y);
                } else if (AiWords.isMining(st.job())) {
                    this.mining(ui, ai, st, x, y);
                } else if (st.job() instanceof JobSpec.Farm farm) {
                    this.farming(ui, ai, st, farm, x, y);
                } else {
                    this.walking(ui, ai, st, x, y);
                }
            }
        }
    }

    /** Board 15 panel 1: the rules here ban bots in Jello Legit. */
    private static boolean guideOnly(JelloAi ai) {
        Permission walk = ai.permission(Permission.Activity.WALK);
        return walk.value() == Permission.Value.GUIDE_ONLY;
    }

    private void rulesBanner(Ui6Context ui, JelloAi ai, float x, float y, float w) {
        String server = ai.permission(Permission.Activity.WALK).server();
        String name = server != null && !server.isEmpty() ? server : AiWords.t("ai.rules.this_server_cap", "This server");
        String text = AiWords.t("ai.hub.guide_banner", "**{0}’s rules ban bots and automatic mining.** Here Jello AI plans the way and draws it; you walk it.", name);
        float h = AiKit.paraHeight(ui, text, w - 66.0F, 14.0F, 20.0F, 4, AiLook.light()) + 28.0F;
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, w, h, AiLook.rTile(), AiLook.warnSoft());
        AiIcon.LOCK.draw(c, x + 16.0F, y + 14.0F, 22.0F, AiLook.warnInk());
        AiKit.para(ui, text, x + 50.0F, y + 14.0F, w - 66.0F, 14.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4);
    }

    private void idle(Ui6Context ui, JelloAi ai, float x, float y) {
        boolean guide = guideOnly(ai);
        AiKit.chip(ui, AiWords.t("ai.phase.idle", "Idle"), Chip.NEU, false, x + 34.0F, y + 34.0F);
        if (guide) {
            this.rulesBanner(ui, ai, x + 24.0F, y + 76.0F, 438.0F);
        }

        float circleTop = guide ? y + 190.0F : y + 110.0F;
        Ui6Canvas c = ui.canvas();
        c.circle(x + 243.0F, circleTop + 60.0F, 60.0F, AiLook.accentSoft());
        AiIcon.NAV.drawCentered(c, x + 243.0F, circleTop + 60.0F, 54.0F, AiLook.accent());
        float titleTop = circleTop + (guide ? 132.0F : 140.0F);
        AiKit.h2(ui, AiWords.t("ai.hub.nothing", "Nothing running"), x + 243.0F, titleTop, Ui6Canvas.Align.CENTER);
        String text = ai.available()
                ? AiWords.t("ai.hub.idle_text", "Pick something, look at a spot and press {0}, or type **.ai** in chat.", AiKeysText.go())
                : ai.unavailableReason() != null ? ai.unavailableReason() : "";
        AiKit.para(ui, text, x + 34.0F, titleTop + AiLook.h2() * 1.2F + 6.0F, 418.0F, 15.0F, 22.0F, AiLook.muted(),
                Ui6Canvas.Align.CENTER, 3);

        List<JobRecord> history = ai.history();
        if (this.away != null) {
            this.awayCard(ui, this.away, x + 34.0F, guide ? y + 440.0F : y + 400.0F);
        } else if (!history.isEmpty() && !guide) {
            JobRecord last = history.getFirst();
            float tx = x + 34.0F;
            float ty = y + 400.0F;
            AiKit.tile(ui, tx, ty, 418.0F, 96.0F);
            AiKit.sect(ui, AiWords.t("ai.hub.last_job", "Last job"), tx + 18.0F, ty + 16.0F);
            float chipW = AiKit.chipSmall(ui, AiWords.outcome(last.outcome()), AiWords.outcomeChip(last.outcome()), false, tx + 18.0F, ty + 41.0F);
            String when = AiWords.clock(last.durationMs()) + " · " + AiWords.ago(last.endedAtMs());
            float whenW = ui.textMiddle(AiLook.ui(), when, tx + 400.0F, ty + 52.0F, 14.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
            AiKit.textFit(ui, AiLook.ui(), AiWords.recordTitle(last), tx + 28.0F + chipW, ty + 52.0F - 9.6F, 16.0F, AiLook.ink(),
                    400.0F - whenW - 16.0F - (28.0F + chipW));
        }
    }

    /** "While you were away" (board r13): what the jobs brought, and the way to the report. */
    private void awayCard(Ui6Context ui, AwaySummary a, float x, float y) {
        AiKit.tile(ui, x, y, 418.0F, 190.0F);
        AiKit.sect(ui, AiWords.t("ai.away.title", "While you were away"), x + 18.0F, y + 18.0F);
        AiKit.item(ui, AiReportWords.awayIcon(a), x + 18.0F, y + 46.0F, 40.0F);
        AiKit.textFit(ui, AiLook.medium(), AiReportWords.awayTitle(a), x + 72.0F, y + 47.0F, 18.0F, AiLook.ink(), 328.0F);
        AiKit.textFit(ui, AiLook.ui(), AiReportWords.awaySub(a), x + 72.0F, y + 69.0F, 13.5F, AiLook.muted(), 328.0F);
        AiReports all = AiReports.get();
        AiKit.Flow flow = new AiKit.Flow(x + 18.0F, y + 123.0F, 10.0F);
        boolean see = flow.button(ui, "awaySee", Btn.PRI, AiWords.t("ai.away.see", "See the report"), null, true, true);
        boolean later = flow.button(ui, "awayLater", Btn.SEC, AiWords.t("ai.away.later", "Later"), null, true, true);
        if (all != null && (see || later)) {
            all.awaySeen(a);
            this.away = null;
            if (see) {
                AiScreens.reports(this, a.jobs().getFirst().id());
            }
        }
    }

    private void chips(Ui6Context ui, AiStatus st, float x, float y, @Nullable String second) {
        AiKit.Chip kind = st.phase() == AiStatus.Phase.PAUSED ? Chip.WA : AiWords.phaseChip(st.phase());
        float w = AiKit.chip(ui, AiWords.phase(st), kind, true, x + 34.0F, y + 34.0F);
        if (second != null && !second.isEmpty()) {
            AiKit.chip(ui, second, Chip.NEU, false, x + 34.0F + w + 8.0F, y + 34.0F);
        }

        if (st.againstRules()) {
            AiKit.chip(ui, AiWords.t("ai.hub.against_rules", "Against this server’s rules"), Chip.BAD, false,
                    x + 34.0F, y + 34.0F + 32.0F);
        }
    }

    private void titleLines(Ui6Context ui, String title, @Nullable String sub, float x, float y) {
        AiKit.textFit(ui, AiLook.medium(), title, x + 34.0F, y + 76.0F, 30.0F, AiLook.ink(), 418.0F);
        if (sub != null) {
            AiKit.textFit(ui, AiLook.ui(), sub, x + 34.0F, y + 116.0F, 15.0F, AiLook.muted(), 418.0F);
        }
    }

    /** Pause / Resume, Stop, then an optional ghost button; returns true when the ghost button was clicked. */
    private boolean runButtons(Ui6Context ui, JelloAi ai, AiStatus st, float x, float y, @Nullable String ghost) {
        boolean paused = st.phase() == AiStatus.Phase.PAUSED;
        boolean guiding = st.phase() == AiStatus.Phase.GUIDING;
        List<AiKit.Button> row = new ArrayList<>();
        if (!guiding) {
            row.add(paused ? new AiKit.Button("pause", Btn.PRI, AiWords.t("ai.btn.resume", "Resume"), AiIcon.PLAY)
                    : new AiKit.Button("pause", Btn.SEC, AiWords.t("ai.btn.pause", "Pause"), AiIcon.PAUSE));
        }

        row.add(new AiKit.Button("stop", Btn.DAN, guiding ? AiWords.t("ai.btn.stop_guiding", "Stop guiding")
                : AiWords.t("ai.btn.stop", "Stop"), AiIcon.STOP));
        if (ghost != null) {
            row.add(new AiKit.Button("ghost", Btn.GHOST, ghost, null, true, true));
        }

        Object hit = AiKit.buttons(ui, x + 34.0F, y + CH - 76.0F, 418.0F, 12.0F, row);
        if ("pause".equals(hit)) {
            if (paused) {
                ai.resume();
            } else {
                ai.pause();
            }
        } else if ("stop".equals(hit)) {
            ai.stop();
        }

        return "ghost".equals(hit);
    }

    private static String precision(JobSpec job) {
        if (job instanceof JobSpec.GoTo g) {
            return switch (g.precision()) {
                case EXACT -> AiWords.t("ai.hub.exact", "on the block");
                case NEAR -> AiWords.t("ai.hub.near", "within {0} blocks", g.radius());
                case COLUMN -> AiWords.t("ai.hub.column", "any height");
            };
        }

        return "";
    }

    private void walking(Ui6Context ui, JelloAi ai, AiStatus st, float x, float y) {
        JobSpec job = st.job();
        this.chips(ui, st, x, y, AiWords.step(st.stepKind(), st.step(), st.steps()));
        String sub = null;
        if (job instanceof JobSpec.GoTo g) {
            sub = AiWords.dimension(g.dimension()) + " · " + AiWords.coords(g.pos(), g.yKnown()) + " · " + precision(job);
        } else if (job != null) {
            sub = AiWords.jobDetail(job);
        }

        this.titleLines(ui, job != null ? AiWords.jobTitle(job, ai.route()) : AiWords.phase(st), sub, x, y);
        RouteView route = ai.route();
        AiMap.draw(ui, x + 34.0F, y + 160.0F, 418.0F, 176.0F, new AiMap.Layers(route.path(), route.rough(), List.of(),
                W2Services.inWorld() ? W2Services.playerPos() : null, route.goal(), AiLook.success()));
        float total = (float) route.distance();
        float frac = total > 0.0F && st.distanceLeft() >= 0.0 ? 1.0F - (float) st.distanceLeft() / total : 0.0F;
        AiKit.bar(ui, x + 34.0F, y + 352.0F, 418.0F, frac);
        stat(ui, x + 34.0F, y + 374.0F, AiWords.t("ai.stat.eta", "ETA"), AiWords.eta(st.etaTicks()));
        stat(ui, x + 138.0F, y + 374.0F, AiWords.t("ai.stat.left", "Left"), AiWords.distance(st.distanceLeft()));
        stat(ui, x + 252.0F, y + 374.0F, AiWords.t("ai.stat.break", "To break"), AiWords.num(st.toBreak()));
        stat(ui, x + 356.0F, y + 374.0F, AiWords.t("ai.stat.place", "To place"), AiWords.num(st.toPlace()));
        String message = st.message();
        if (st.phase() == AiStatus.Phase.GUIDING) {
            message = AiWords.t("ai.hub.guiding", "Jello plans the way and draws it; you walk it. The route avoids water and drops, like on any server.");
        } else if (message == null && route.state() == RouteView.State.READY && route.distance() > 0) {
            message = AiWords.t("ai.hub.planned", "Planned {0} in {1} s.", AiWords.distance(route.distance()),
                    JelloNumbers.decimal(route.planMillis() / 1000.0, 2));
        }

        if (message != null) {
            AiKit.para(ui, message, x + 34.0F, y + 452.0F, 418.0F, 13.0F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4);
        }

        if (this.runButtons(ui, ai, st, x, y, AiWords.t("ai.hub.preview", "Preview in world"))) {
            this.onClose();
        }
    }

    private static void stat(Ui6Context ui, float x, float y, String label, String value) {
        AiKit.text(ui, AiLook.ui(), label, x, y, 13.0F, AiLook.muted());
        AiKit.text(ui, AiLook.medium(), value, x, y + 17.6F, 24.0F, AiLook.ink());
    }

    private void mining(Ui6Context ui, JelloAi ai, AiStatus st, float x, float y) {
        JobSpec job = st.job();
        AiStatus.Mining mining = st.mining();
        this.chips(ui, st, x, y, AiWords.step(st.stepKind(), st.step(), st.steps()));
        String how = job instanceof JobSpec.Mine m ? AiWords.mineHow(m) : job != null ? AiWords.jobDetail(job) : "";
        String running = st.startedAtMs() > 0 ? AiWords.t("ai.hub.running", "running {0}", AiWords.clock(System.currentTimeMillis() - st.startedAtMs())) : null;
        this.titleLines(ui, job != null ? AiWords.jobTitle(job) : "", running != null ? how + " · " + running : how, x, y);

        // What it counts.
        float rowTop = y + 156.0F;
        String icon = job instanceof JobSpec.Mine m && !m.blocks().isEmpty() ? m.blocks().getFirst() : "minecraft:diamond_shovel";
        AiKit.item(ui, icon, x + 34.0F, rowTop, 46.0F);
        float tx = x + 94.0F;
        float tw = 358.0F;
        String label = mining != null && mining.target() != null ? AiWords.plural(AiKit.itemName(mining.target()))
                : AiWords.t("ai.hub.cleared", "Blocks cleared");
        ui.textMiddle(AiLook.ui(), label, tx, rowTop + 15.0F, 17.0F, AiLook.ink());
        if (mining != null) {
            String of = mining.wanted() > 0 ? " " + AiWords.t("ai.hub.of", "of {0}", AiWords.num(mining.wanted())) : "";
            float ofW = of.isEmpty() ? 0.0F : ui.textMiddle(AiLook.light(), of, tx + tw, rowTop + 16.0F, 15.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
            ui.textMiddle(AiLook.medium(), AiWords.num(mining.gained()), tx + tw - ofW, rowTop + 15.0F, 20.0F, AiLook.ink(), Ui6Canvas.Align.RIGHT);
            if (mining.wanted() > 0) {
                AiKit.bar(ui, tx, rowTop + 34.0F, tw, mining.gained() / (float) mining.wanted());
            }

            // Also kept.
            float kx = x + 34.0F;
            float kc = y + 237.0F;
            if (!mining.alsoKept().isEmpty()) {
                kx += ui.textMiddle(AiLook.ui(), AiWords.t("ai.hub.also_kept", "Also kept"), kx, kc, 13.0F, AiLook.muted()) + 16.0F;
                int shown = 0;
                for (Map.Entry<String, Integer> e : mining.alsoKept().entrySet()) {
                    if (shown++ >= 6) {
                        break;
                    }

                    AiKit.item(ui, e.getKey(), kx, kc - 11.0F, 22.0F);
                    kx += 26.0F + ui.textMiddle(AiLook.ui(), AiWords.num(e.getValue()), kx + 26.0F, kc, 14.0F, AiLook.ink()) + 16.0F;
                }
            }
        }

        AiStatus.Supplies sup = st.supplies();
        MineRules rules = job instanceof JobSpec.Mine m ? m.rules() : job instanceof JobSpec.Area a ? a.rules() : null;
        if (sup != null) {
            float ry = y + 274.0F;
            String stash = rules == null ? null : switch (rules.whenFull()) {
                case STASH -> rules.stash() != null
                        ? AiWords.t("ai.hub.stash_at", "Stash at {0} when {1} are left", rules.stash().name(), rules.slotsLeft())
                        : AiWords.t("ai.hub.drop_junk_at", "Drops junk when {0} are left", rules.slotsLeft());
                case DROP_JUNK -> AiWords.t("ai.hub.drop_junk_at", "Drops junk when {0} are left", rules.slotsLeft());
                case STOP -> AiWords.t("ai.hub.stop_at", "Stops when {0} are left", rules.slotsLeft());
            };
            supply(ui, x, ry, null, AiWords.t("ai.hub.inventory", "Inventory"),
                    AiWords.t("ai.hub.slots", "{0} of {1} slots", sup.usedSlots(), sup.totalSlots()),
                    sup.usedSlots() / (float) Math.max(1, sup.totalSlots()), stash, AiLook.accent());
            ry += 66.0F;
            if (sup.tool() != null) {
                String sub = sup.nextTool() != null && rules != null && rules.neverBreakTool()
                        ? AiWords.t("ai.hub.swaps", "Swaps to the {0} at {1}", AiWords.lowerName(AiKit.itemName(sup.nextTool())), rules.toolFloor())
                        : null;
                String val = sup.toolMaxUses() > 0 ? AiWords.t("ai.hub.of_n", "{0} of {1}", AiWords.num(sup.toolUsesLeft()), AiWords.num(sup.toolMaxUses())) : "";
                supply(ui, x, ry, sup.tool(), AiKit.itemName(sup.tool()), val,
                        sup.toolMaxUses() > 0 ? sup.toolUsesLeft() / (float) sup.toolMaxUses() : 1.0F, sub, AiLook.muted());
                ry += 66.0F;
            }

            if (rules == null || rules.torches()) {
                supply(ui, x, ry, "minecraft:torch", AiWords.t("ai.hub.torches", "Torches"), AiWords.num(sup.torches()),
                        sup.torches() / 64.0F, AiWords.t("ai.hub.torch_rule", "One every time light hits 0"), AiLook.muted());
                ry += 66.0F;
            }

            if (sup.food() != null && ry < y + 540.0F) {
                supply(ui, x, ry, sup.food(), AiWords.t("ai.hub.food", "Food"),
                        sup.foodCount() + " " + AiWords.lowerName(AiKit.itemName(sup.food())), sup.foodCount() / 16.0F,
                        rules != null && rules.eat() ? AiWords.t("ai.hub.eat_rule", "Eats below {0} hunger", rules.eatBelow()) : null,
                        AiLook.muted());
            }
        }

        boolean canStash = rules != null && rules.stash() != null && job instanceof JobSpec.Mine;
        if (this.runButtons(ui, ai, st, x, y, canStash ? AiWords.t("ai.hub.stash_now", "Stash now") : null)) {
            ai.stashNow();
        }
    }

    /** A running goal (board G2): how many it has, what it does when done, and what it carries for the night. */
    private void goal(Ui6Context ui, JelloAi ai, AiStatus st, JobSpec.Goal g, AiStatus.GoalRun run, float x, float y) {
        this.chips(ui, st, x, y, AiWords.step(st.stepKind(), st.step(), st.steps()));
        AiStatus.GoalStep nowStep = run.current() >= 0 && run.current() < run.steps().size() ? run.steps().get(run.current()) : null;
        String now = nowStep == null ? "" : run.planner() != null && nowStep.detail() != null ? nowStep.detail() : nowStep.label();
        String running = st.startedAtMs() > 0 ? AiWords.t("ai.hub.running", "running {0}", AiWords.clock(System.currentTimeMillis() - st.startedAtMs())) : null;
        this.titleLines(ui, AiWords.jobTitle(g), running != null ? (now.isEmpty() ? running : now + " · " + running) : now, x, y);

        float rowTop = y + 156.0F;
        if (run.item().isEmpty()) {
            // A goal with no item to count (CR-B5-AI-AGENT): the player's words instead of the bar.
            AiKit.para(ui, g.task() != null ? g.task() : g.label(), x + 34.0F, rowTop, 418.0F, 17.0F, 24.0F, AiLook.ink(),
                    Ui6Canvas.Align.LEFT, 2);
        } else {
        AiKit.item(ui, run.item(), x + 34.0F, rowTop, 46.0F);
        float tx = x + 94.0F;
        float tw = 358.0F;
        ui.textMiddle(AiLook.ui(), AiKit.itemName(run.item()), tx, rowTop + 15.0F, 17.0F, AiLook.ink());
        String of = " " + AiWords.t("ai.hub.of", "of {0}", AiWords.num(run.wanted()));
        float ofW = ui.textMiddle(AiLook.light(), of, tx + tw, rowTop + 16.0F, 15.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
        ui.textMiddle(AiLook.medium(), AiWords.num(run.have()), tx + tw - ofW, rowTop + 15.0F, 20.0F, AiLook.ink(), Ui6Canvas.Align.RIGHT);
        AiKit.bar(ui, tx, rowTop + 34.0F, tw, run.have() / (float) Math.max(1, run.wanted()));
        }

        String then = switch (run.whenDone()) {
            case LOG_OFF -> g.chest() != null ? AiWords.t("ai.goal.then.chestLogOff", "When it has them all it puts them in “{0}” and logs off.", g.chest().name())
                    : AiWords.t("ai.goal.then.logOffAll", "When it has them all it logs off.");
            case GO_HOME -> g.chest() != null ? AiWords.t("ai.goal.then.chestHome", "When it has them all it puts them in “{0}” and goes home.", g.chest().name())
                    : AiWords.t("ai.goal.then.homeAll", "When it has them all it goes home.");
            case STAY -> g.chest() != null ? AiWords.t("ai.goal.then.chestStay", "When it has them all it puts them in “{0}”.", g.chest().name())
                    : AiWords.t("ai.goal.then.stayAll", "When it has them all it stops where it is.");
        };
        if (run.planner() != null && run.current() >= 0 && run.current() + 1 < run.steps().size()) {
            // Board G5: what the model plans next.
            then = AiWords.t("ai.agent.hub.next", "Next: {0}.", run.steps().get(run.current() + 1).label()) + " " + switch (run.whenDone()) {
                case LOG_OFF -> AiWords.t("ai.agent.hub.thenLogOff", "At the end it logs off.");
                case GO_HOME -> AiWords.t("ai.agent.hub.thenHome", "At the end it goes home.");
                case STAY -> AiWords.t("ai.agent.hub.thenStay", "At the end it stops where it is.");
            };
        }
        if (run.leavingInMs() >= 0) {
            then = AiWords.t("ai.goal.leaving", "Logging off in {0} s. Pause to stay on.", (run.leavingInMs() + 999) / 1000);
        } else if (run.deaths() > 0) {
            then = (run.deaths() == 1 ? AiWords.t("ai.goal.died1", "Died once, went back for its things.")
                    : AiWords.t("ai.goal.diedN", "Died {0} times, went back for its things each time.", run.deaths())) + " " + then;
        }
        AiKit.para(ui, then, x + 34.0F, y + 226.0F, 418.0F, 15.0F, 22.0F, run.leavingInMs() >= 0 ? AiLook.danger() : AiLook.muted(),
                Ui6Canvas.Align.LEFT, 3);

        AiKit.divH(ui, x + 34.0F, y + 300.0F, 418.0F);
        AiStatus.Supplies sup = st.supplies();
        float ry = y + 326.0F;
        if (sup != null && sup.tool() != null) {
            ry = this.goalRow(ui, x, ry, AiWords.t("ai.goal.pickaxe", "Pickaxe"), AiKit.itemName(sup.tool())
                    + (sup.toolMaxUses() > 0 ? " · " + AiWords.t("ai.hub.of_n", "{0} of {1}", AiWords.num(sup.toolUsesLeft()), AiWords.num(sup.toolMaxUses())) : ""));
        }
        if (sup != null) {
            ry = this.goalRow(ui, x, ry, AiWords.t("ai.hub.food", "Food"), sup.food() != null
                    ? sup.foodCount() + " " + AiWords.lowerName(AiKit.itemName(sup.food())) : AiWords.t("ai.goal.noFood", "None yet"));
            if (run.planner() == null) {
                ry = this.goalRow(ui, x, ry, AiWords.t("ai.hub.torches", "Torches"), AiWords.num(sup.torches()));
            }
        }
        AiStatus.Planner planner = run.planner();
        if (planner != null) {
            // Board G5: how often the model was asked, and what that cost.
            String cost = planner.costKnown() ? AiWords.t("ai.agent.hub.about", "about {0}", cents(planner.dollars()))
                    : AiWords.t("ai.agent.hub.noPrice", "no price");
            String asked = planner.calls() == 1 ? AiWords.t("ai.agent.hub.asked1", "asked once")
                    : AiWords.t("ai.agent.hub.askedN", "asked {0} times", planner.calls());
            ry = this.goalRow(ui, x, ry, AiWords.t("ai.agent.hub.planner", "Planner"),
                    (planner.model().isEmpty() ? "" : planner.model() + " · ") + asked + " · " + cost);
        }
        this.goalRow(ui, x, ry, AiWords.t("ai.goal.whenDone", "When done"), AiGoalWords.whenDoneValue(run.whenDone()));
        this.runButtons(ui, ai, st, x, y, null);
    }

    /** Dollars as the Planner row reads them: "0.3 ¢", "21 ¢", "$1.20". */
    private static String cents(double dollars) {
        if (dollars >= 1.0) {
            return String.format(java.util.Locale.ROOT, "$%.2f", dollars);
        }
        double c = dollars * 100.0;
        return (c < 10.0 ? String.format(java.util.Locale.ROOT, "%.1f", c) : String.valueOf(Math.round(c))) + " ¢";
    }

    private float goalRow(Ui6Context ui, float x, float y, String label, String value) {
        ui.textMiddle(AiLook.ui(), label, x + 34.0F, y, 15.0F, AiLook.muted());
        AiKit.text(ui, AiLook.ui(), ui.canvas().fit(AiLook.ui(), value, 15.0F, 310.0F), x + 452.0F, y - 9.0F, 15.0F, AiLook.ink(),
                Ui6Canvas.Align.RIGHT);
        return y + 30.0F;
    }

    /** A running farm: how much of the round is in, what it cut so far, and the seeds and room it has left. */
    private void farming(Ui6Context ui, JelloAi ai, AiStatus st, JobSpec.Farm farm, float x, float y) {
        AiStatus.Farming f = st.farming();
        this.chips(ui, st, x, y, f != null && farm.keep() ? AiWords.t("ai.farming.round", "Round {0}", f.round()) : null);
        String how = AiWords.jobDetail(farm);
        String running = st.startedAtMs() > 0 ? AiWords.t("ai.hub.running", "running {0}", AiWords.clock(System.currentTimeMillis() - st.startedAtMs())) : null;
        this.titleLines(ui, AiWords.jobTitle(farm), running != null ? how + " · " + running : how, x, y);

        float rowTop = y + 156.0F;
        float tx = x + 94.0F;
        float tw = 358.0F;
        boolean waiting = f != null && f.stage() == AiStatus.Farming.Stage.WAITING;
        JobSpec.Crop now = f == null ? null : waiting ? f.waitCrop() : f.crop();
        AiKit.item(ui, now != null ? AiFarmWords.item(now) : AiWords.jobIcon(farm), x + 34.0F, rowTop, 46.0F);
        if (waiting) {
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.farming.nothing_ripe", "Nothing ripe yet"), tx, rowTop + 14.0F, 17.0F, AiLook.ink());
            if (f.waitTicks() >= 0) {
                ui.textMiddle(AiLook.medium(), AiWords.about(f.waitTicks()), tx + tw, rowTop + 14.0F, 20.0F, AiLook.ink(), Ui6Canvas.Align.RIGHT);
            }

            if (f.waitCrop() != null) {
                ui.textMiddle(AiLook.ui(), AiWords.t("ai.farming.next", "Next: {0}", com.mentalfrostbyte.jello.ai.jobs.AiGrammar.cropWord(f.waitCrop())),
                        tx, rowTop + 37.0F, 14.0F, AiLook.muted());
            }
        } else {
            int in = AiFarmWords.inRound(st);
            int ripe = f == null ? 0 : Math.max(in, f.ripeFound());
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.farming.harvested_cap", "Harvested"), tx, rowTop + 15.0F, 17.0F, AiLook.ink());
            String of = ripe > 0 ? " " + AiWords.t("ai.hub.of", "of {0}", AiWords.num(ripe)) : "";
            float ofW = of.isEmpty() ? 0.0F : ui.textMiddle(AiLook.light(), of, tx + tw, rowTop + 16.0F, 15.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
            ui.textMiddle(AiLook.medium(), AiWords.num(in), tx + tw - ofW, rowTop + 15.0F, 20.0F, AiLook.ink(), Ui6Canvas.Align.RIGHT);
            AiKit.bar(ui, tx, rowTop + 34.0F, tw, ripe > 0 ? in / (float) ripe : 0.0F);
        }

        if (f != null && !f.byCrop().isEmpty()) {
            float kx = x + 34.0F;
            float kc = y + 237.0F;
            kx += ui.textMiddle(AiLook.ui(), AiWords.t("ai.farming.so_far", "So far"), kx, kc, 13.0F, AiLook.muted()) + 14.0F;
            for (Map.Entry<JobSpec.Crop, Integer> e : AiFarmWords.most(f.byCrop())) {
                String n = AiWords.num(e.getValue());
                float w = 26.0F + ui.textWidth(AiLook.ui(), n, 14.0F);
                if (kx + w > x + 452.0F) {
                    break;
                }

                AiKit.item(ui, AiFarmWords.item(e.getKey()), kx, kc - 11.0F, 22.0F);
                ui.textMiddle(AiLook.ui(), n, kx + 26.0F, kc, 14.0F, AiLook.ink());
                kx += w + 14.0F;
            }
        }

        AiStatus.Supplies sup = st.supplies();
        float ry = y + 274.0F;
        boolean guide = st.phase() == AiStatus.Phase.GUIDING; // the player does the work (board f07)
        if (guide) {
            ry += 16.0F + AiKit.para(ui, AiWords.t("ai.hub.guiding_farm", "Jello marks the ripe crops, the row to take first and the spots to plant back. You harvest and plant."),
                    x + 34.0F, ry, 418.0F, 14.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4);
        }

        if (sup != null) {
            String stores = f != null && f.stage() == AiStatus.Farming.Stage.STORING && f.chest() != null
                    ? AiWords.t("ai.farming.taking_to", "Taking the harvest to {0}", AiFarmWords.theChest(f.chest()))
                    + (f.chestDistance() >= 0 ? " · " + AiWords.distance(f.chestDistance()) : "")
                    : !farm.store() ? AiWords.t("ai.farming.stays", "The harvest stays with you")
                    : farm.chest() != null && farm.keep()
                    ? AiWords.t("ai.farming.stores_rounds", "Stores in {0} after every round", AiFarmWords.theChest(farm.chest()))
                    : farm.chest() != null ? AiWords.t("ai.farming.stores_in", "Stores in {0} with 1 slot left", AiFarmWords.theChest(farm.chest()))
                    : AiWords.t("ai.farming.stores_nearest", "Stores in the nearest chest with 1 slot left");
            supply(ui, x, ry, null, AiWords.t("ai.hub.inventory", "Inventory"),
                    AiWords.t("ai.hub.slots", "{0} of {1} slots", sup.usedSlots(), sup.totalSlots()),
                    sup.usedSlots() / (float) Math.max(1, sup.totalSlots()), stores, AiLook.accent());
            ry += 66.0F;
        }

        Item seed = AiFarmWords.seed(farm, now != null ? now : AiFarmWords.seedCrop(f));
        if (seed != null) {
            int n = AiFarmWords.carried(seed);
            String id = BuiltInRegistries.ITEM.getKey(seed).toString();
            supply(ui, x, ry, id, AiKit.itemName(id), AiWords.num(n), n / 64.0F, f != null && f.replantsLeft() > 0
                    ? f.replantsLeft() == 1 ? AiWords.t("ai.farming.left_one", "1 spot to plant back")
                    : AiWords.t("ai.farming.left_n", "{0} spots to plant back", AiWords.num(f.replantsLeft()))
                    : guide ? null : AiWords.t("ai.farming.keeps_stack", "Always keeps a stack to replant"), AiLook.muted());
            ry += 66.0F;
        }

        if (farm.boneMeal() && !guide) {
            int n = AiFarmWords.boneMeal();
            supply(ui, x, ry, "minecraft:bone_meal", AiWords.t("ai.farming.bone_meal", "Bone meal"), AiWords.num(n), n / 64.0F,
                    AiWords.t("ai.farming.bone_meal_on", "On young crops so they ripen now"), AiLook.muted());
            ry += 66.0F;
        }

        if (sup != null && sup.food() != null) {
            AiSettings set = ai.settings();
            supply(ui, x, ry, sup.food(), AiWords.t("ai.hub.food", "Food"),
                    sup.foodCount() + " " + AiWords.lowerName(AiKit.itemName(sup.food())), sup.foodCount() / 16.0F,
                    set.eat() ? AiWords.t("ai.hub.eat_rule", "Eats below {0} hunger", set.eatBelow()) : null, AiLook.muted());
        }

        this.runButtons(ui, ai, st, x, y, null);
    }

    private static void supply(Ui6Context ui, float x, float top, @Nullable String item, String label, String value, float frac,
                               @Nullable String sub, int barColor) {
        float lx = x + 34.0F + 38.0F;
        float w = 418.0F - 38.0F;
        if (item != null) {
            AiKit.item(ui, item, x + 34.0F, top + 12.0F, 24.0F);
        } else {
            AiIcon.BOX.draw(ui.canvas(), x + 34.0F, top + 12.0F, 24.0F, AiLook.muted());
        }

        ui.textMiddle(AiLook.ui(), label, lx, top + 9.0F, 15.0F, AiLook.ink());
        ui.textMiddle(AiLook.ui(), value, lx + w, top + 9.0F, 14.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
        AiKit.bar(ui, lx, top + 24.0F, w, frac, barColor);
        if (sub != null) {
            ui.textMiddle(AiLook.ui(), sub, lx, top + 24.0F + AiLook.barHeight() + 11.0F, 12.0F, AiLook.faint());
        }
    }

    private int pick(Object question, int count) {
        if (!question.equals(this.pickedFor)) {
            this.pickedFor = question;
            this.picked = 0;
        }

        return Math.max(0, Math.min(this.picked, count - 1));
    }

    private void safetyStop(Ui6Context ui, JelloAi ai, AiStatus st, float x, float y) {
        AiStatus.SafetyStop stop = st.safetyStop();
        JobSpec job = st.job();
        String second = job != null ? AiWords.t("ai.hub.paused_job", "{0} · paused", AiWords.jobName(job)) : null;
        this.chips(ui, st, x, y, second);
        if (stop == null) {
            return;
        }

        AiKit.textFit(ui, AiLook.medium(), AiWords.safetyTitle(stop.reason()), x + 34.0F, y + 76.0F, 30.0F, AiLook.ink(), 418.0F);
        AiKit.body(ui, AiWords.safetyBody(stop, st), x + 34.0F, y + 120.0F, 418.0F);

        List<AiChoice> options = new ArrayList<>();
        for (AiChoice choice : st.choices()) {
            if (choice != AiChoice.STOP && options.size() < 3) {
                options.add(choice);
            }
        }

        int sel = this.pick(st.jobId() + ":" + stop, options.size());
        float ry = y + 196.0F;
        for (int i = 0; i < options.size(); i++) {
            AiChoice choice = options.get(i);
            Ui6Input.State row = AiKit.row(ui, AiKit.part("choice", i), x + 24.0F, ry, 438.0F, 62.0F, i == sel, true);
            if (row.clicked()) {
                this.picked = i;
            }

            if (row.doubleClicked()) {
                ai.choose(choice);
            }

            AiKit.check(ui, x + 36.0F, ry + 20.0F, i == sel);
            AiKit.textFit(ui, AiLook.ui(), AiWords.choice(choice, st), x + 72.0F, ry + 13.6F, 16.0F, AiLook.ink(), 380.0F);
            AiKit.textFit(ui, AiLook.ui(), AiWords.choiceDetail(choice, st), x + 72.0F, ry + 32.8F, 13.0F, AiLook.muted(), 380.0F);
            ry += 68.0F;
        }

        AiStatus.Mining mining = st.mining();
        if (mining != null && mining.target() != null) {
            AiKit.item(ui, mining.target(), x + 34.0F, y + 410.0F, 22.0F);
            String line = AiWords.plural(AiKit.itemName(mining.target())) + " " + AiWords.num(mining.gained())
                    + (mining.wanted() > 0 ? " " + AiWords.t("ai.hub.of", "of {0}", AiWords.num(mining.wanted())) : "")
                    + " · " + AiWords.t("ai.hub.safety_count", "safety stops in this job: {0}", mining.safetyStops());
            ui.textMiddle(AiLook.ui(), line, x + 66.0F, y + 421.0F, 13.0F, AiLook.muted());
        }

        AiKit.Flow flow = new AiKit.Flow(x + 34.0F, y + CH - 76.0F, 12.0F);
        if (!options.isEmpty()) {
            AiChoice choice = options.get(sel);
            if (flow.button(ui, "answer", Btn.PRI, AiWords.choiceAction(choice), AiIcon.PLAY)) {
                ai.choose(choice);
            }
        }

        if (flow.button(ui, "stop", Btn.DAN, AiWords.t("ai.btn.stop", "Stop"), AiIcon.STOP)) {
            if (!ai.choose(AiChoice.STOP)) {
                ai.stop();
            }
        }
    }

    private void stuck(Ui6Context ui, JelloAi ai, AiStatus st, float x, float y) {
        AiStatus.Stuck stuck = st.stuck();
        JobSpec job = st.job();
        this.chips(ui, st, x, y, stuck != null && stuck.walkOnly() ? AiWords.t("ai.hub.walk_only", "Walk only") : null);
        String label = job != null ? job.label() : "";
        boolean farm = job instanceof JobSpec.Farm;
        AiKit.textFit(ui, AiLook.medium(), farm ? AiWords.t("ai.farming.cant_reach", "Can’t reach some crops")
                        : AiWords.t("ai.hub.cant_reach", "Can’t reach {0}", label), x + 34.0F, y + 76.0F, 30.0F,
                AiLook.ink(), 418.0F);
        if (stuck == null) {
            return;
        }

        String body = stuck.walkOnly() ? AiWords.sentences(stuck.reason(), AiWords.t("ai.hub.walk_only_body", "This trip is set to walk only."))
                : stuck.reason();
        AiKit.body(ui, body, x + 34.0F, y + 120.0F, 418.0F);

        List<String> steps = new ArrayList<>();
        for (AiStatus.Stuck.Attempt attempt : stuck.tried()) {
            steps.add(AiWords.attempt(attempt));
        }

        String question = st.choices().contains(AiChoice.ALLOW_BREAKING) ? AiWords.t("ai.hub.allow_q", "Allow breaking blocks for this trip?")
                : st.choices().contains(AiChoice.SKIP_THEM) ? AiWords.t("ai.farming.skip_q", "Skip them until the next round?")
                : st.choices().contains(AiChoice.GUIDE_ME) ? AiWords.t("ai.hub.guide_q", "Let Jello guide you there?") : null;
        int keep = question != null ? 3 : 4;
        List<String> shown = steps.size() > keep ? steps.subList(steps.size() - keep, steps.size()) : steps;
        Ui6Canvas c = ui.canvas();
        float sy = y + 210.0F;
        for (String text : shown) {
            c.circle(x + 46.0F, sy + 12.0F, 12.0F, AiLook.field());
            AiIcon.CHECK.drawCentered(c, x + 46.0F, sy + 12.0F, 15.0F, AiLook.muted());
            AiKit.textFit(ui, AiLook.ui(), text, x + 72.0F, sy + 2.4F, 16.0F, AiLook.muted(), 380.0F);
            sy += 44.0F;
        }

        if (question != null) {
            c.circle(x + 46.0F, sy + 12.0F, 12.0F, AiLook.accent());
            AiIcon.CHEVRON.drawCentered(c, x + 46.0F, sy + 12.0F, 14.0F, 0xFFFFFFFF);
            AiKit.textFit(ui, AiLook.ui(), question, x + 72.0F, sy + 2.4F, 16.0F, AiLook.ink(), 380.0F);
        }

        RouteView route = ai.route();
        BlockPos at = stuck.at() != null ? stuck.at() : route.blockedAt();
        AiMap.draw(ui, x + 34.0F, y + 392.0F, 418.0F, 112.0F, new AiMap.Layers(route.path(), List.of(), route.withBreaking(),
                at != null ? at : W2Services.inWorld() ? W2Services.playerPos() : null, route.goal(), AiLook.warning()));

        List<AiKit.Button> row = new ArrayList<>();
        if (st.choices().contains(AiChoice.ALLOW_BREAKING)) {
            row.add(answer(AiChoice.ALLOW_BREAKING, Btn.PRI, AiIcon.RETRY));
        } else if (st.choices().contains(AiChoice.SKIP_THEM)) {
            row.add(answer(AiChoice.SKIP_THEM, Btn.PRI, AiIcon.PLAY));
            if (st.choices().contains(AiChoice.RETRY)) {
                row.add(answer(AiChoice.RETRY, Btn.SEC, AiIcon.RETRY));
            }
        } else if (st.choices().contains(AiChoice.RETRY)) {
            row.add(answer(AiChoice.RETRY, Btn.PRI, AiIcon.RETRY));
        }

        if (st.choices().contains(AiChoice.NEXT_JOB)) {
            row.add(answer(AiChoice.NEXT_JOB, Btn.SEC, AiIcon.PLAY));
        }

        if (st.choices().contains(AiChoice.GUIDE_ME)) {
            row.add(answer(AiChoice.GUIDE_ME, Btn.SEC, AiIcon.NAV));
        }

        row.add(new AiKit.Button(AiChoice.STOP, Btn.DAN, AiWords.t("ai.btn.stop", "Stop"), null));
        if (AiKit.buttons(ui, x + 34.0F, y + CH - 76.0F, 418.0F, 10.0F, row) instanceof AiChoice choice
                && !ai.choose(choice) && choice == AiChoice.STOP) {
            ai.stop();
        }
    }

    private static AiKit.Button answer(AiChoice choice, Btn kind, AiIcon icon) {
        return new AiKit.Button(choice, kind, AiWords.choiceAction(choice), icon);
    }

    private void done(Ui6Context ui, JelloAi ai, AiStatus st, float x, float y) {
        JobRecord rec = st.finished();
        if (rec == null) {
            this.idle(ui, ai, x, y);
            return;
        }

        String second = null;
        if (rec.outcome() == JobRecord.Outcome.DONE && rec.spec() instanceof JobSpec.Mine m
                && m.rules().whenDone() == MineRules.WhenDone.GO_HOME) {
            second = AiWords.t("ai.hub.back_home", "Back at Home");
        } else if (rec.reason() != null) {
            second = rec.reason();
        }

        float w = AiKit.chip(ui, AiWords.outcome(rec.outcome()), AiWords.outcomeChip(rec.outcome()), true, x + 34.0F, y + 34.0F);
        if (second != null) {
            float max = 418.0F - w - 8.0F;
            String fit = ui.canvas().fit(AiLook.ui(), second, 13.0F, max - 22.0F);
            AiKit.chip(ui, fit, Chip.NEU, false, x + 42.0F + w, y + 34.0F);
        }

        List<String> parts = new ArrayList<>();
        String why = AiWords.shortReason(rec);
        if (why != null) {
            parts.add(why); // ended short: why, first
        }

        AiStatus.Farming farmed = rec.spec() instanceof JobSpec.Farm ? st.farming() : null;
        parts.add(AiWords.clock(rec.durationMs()));
        if (rec.spec() instanceof JobSpec.Farm f) {
            parts.add(AiWords.lowerFirst(AiFarmWords.where(f)));
        } else if (rec.spec() instanceof JobSpec.Mine m) {
            parts.add(AiWords.lowerFirst(AiWords.mineHow(m)));
            if (rec.mining() != null && rec.mining().trips() > 0 && m.rules().stash() != null) {
                parts.add(AiWords.t("ai.hub.trips", "{0} trips to {1}", rec.mining().trips(), m.rules().stash().name()));
            }
        } else {
            parts.add(AiWords.t("ai.hub.walked", "{0} walked", AiWords.distance(rec.walked())));
        }

        this.titleLines(ui, farmed != null && rec.outcome() == JobRecord.Outcome.DONE ? AiFarmWords.harvested(farmed.harvested())
                : AiWords.recordTitle(rec), String.join(" · ", parts), x, y);

        int i = 0;
        for (Map.Entry<String, Integer> e : rec.loot().entrySet()) {
            if (i >= 12) {
                break;
            }

            float tx = x + 34.0F + (i % 4) * 106.0F;
            float ty = y + 160.0F + (i / 4) * 84.0F;
            AiKit.tile(ui, tx, ty, 96.0F, 74.0F);
            AiKit.item(ui, e.getKey(), tx + 33.0F, ty + 11.0F, 30.0F);
            ui.textMiddle(AiLook.ui(), "×" + AiWords.num(e.getValue()), tx + 48.0F, ty + 54.0F, 15.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
            i++;
        }

        List<String[]> facts = new ArrayList<>();
        AiStatus.Mining mining = rec.mining();
        if (farmed != null) {
            facts.add(new String[]{AiWords.t("ai.farming.harvested_cap", "Harvested"), AiWords.num(farmed.harvested())});
            facts.add(new String[]{AiWords.t("ai.farming.replanted_cap", "Replanted"), AiWords.num(farmed.replanted())});
            facts.add(new String[]{AiWords.t("ai.farming.rounds_cap", "Rounds"), AiWords.num(farmed.round())});
            facts.add(new String[]{AiWords.t("ai.fact.time", "Time"), AiWords.clock(rec.durationMs())});
        } else if (mining != null) {
            facts.add(new String[]{AiWords.t("ai.fact.broken", "Blocks broken"), AiWords.num(mining.blocksBroken())});
            facts.add(new String[]{AiWords.t("ai.fact.torches", "Torches placed"), AiWords.num(mining.torchesPlaced())});
            facts.add(new String[]{AiWords.t("ai.fact.safety", "Safety stops"), AiWords.num(mining.safetyStops())});
            facts.add(new String[]{AiWords.t("ai.fact.swaps", "Tool swaps"), AiWords.num(mining.toolSwaps())});
        } else {
            facts.add(new String[]{AiWords.t("ai.fact.walked", "Walked"), AiWords.distance(rec.walked())});
            facts.add(new String[]{AiWords.t("ai.fact.time", "Time"), AiWords.clock(rec.durationMs())});
            facts.add(new String[]{AiWords.t("ai.fact.engine", "Engine"), rec.engine()});
        }

        float fy = rec.loot().isEmpty() ? y + 160.0F : i > 8 ? y + 456.0F : y + 372.0F; // a third row for a farm of every crop
        for (String[] fact : facts) {
            ui.textMiddle(AiLook.ui(), fact[0], x + 34.0F, fy + 9.0F, 15.0F, AiLook.muted());
            ui.textMiddle(AiLook.ui(), fact[1], x + 452.0F, fy + 9.0F, 15.0F, AiLook.ink(), Ui6Canvas.Align.RIGHT);
            fy += 32.0F;
        }

        Object hit = AiKit.buttons(ui, x + 34.0F, y + CH - 76.0F, 418.0F, 12.0F, List.of(
                new AiKit.Button("again", Btn.PRI, AiWords.t("ai.btn.run_again", "Run again"), AiIcon.RETRY),
                new AiKit.Button("routine", Btn.SEC, AiWords.t("ai.btn.save_routine", "Save as routine"), null, false,
                        AiActions.routineStep(rec.spec()) != null)));
        if ("again".equals(hit)) {
            AiActions.handle(() -> ai.runAgain(rec.id()), rec.spec());
        } else if ("routine".equals(hit)) {
            AiActions.saveAsRoutine(rec);
        }
    }

    // ------------------------------------------------------------------------------------------------ column B

    private void columnB(Ui6Context ui, JelloAi ai, float x, float y) {
        AiKit.sect(ui, AiWords.t("ai.hub.start", "Start"), x + 34.0F, y + 34.0F);
        boolean guide = guideOnly(ai);
        boolean mineOff = ai.permission(Permission.Activity.MINE).value() == Permission.Value.OFF;
        Permission.Value farming = ai.permission(Permission.Activity.FARM).value();
        boolean farmOff = farming == Permission.Value.OFF;
        boolean farmGuide = farming == Permission.Value.GUIDE_ONLY;
        String off = AiWords.t("ai.hub.off_here", "Off on this server");
        this.tile(ui, 0, x, y, "minecraft:compass", AiWords.t("ai.tile.goto", "Go to"),
                guide ? AiWords.t("ai.tile.goto_guide", "Shows the route") : AiWords.t("ai.tile.goto_short", "Place, player or spot"),
                guide ? "guide" : null, true, () -> AiScreens.goTo(this, shift()));
        this.tile(ui, 1, x, y, "minecraft:diamond_pickaxe", AiWords.t("ai.tile.mine", "Mine"),
                mineOff ? off : AiWords.t("ai.tile.mine_short", "Ores, strip or branch"), mineOff ? "lock" : null, !mineOff,
                () -> AiScreens.mine(this, shift()));
        this.tile(ui, 2, x, y, "minecraft:wheat", AiWords.t("ai.farming.title", "Farm"),
                farmOff ? off : farmGuide ? AiWords.t("ai.tile.farm_guide", "Marks the ripe crops") : AiWords.t("ai.tile.farm_short", "Harvest and replant"),
                farmOff ? "lock" : farmGuide ? "guide" : null, !farmOff,
                () -> AiScreens.farm(this, shift()));
        this.tile(ui, 3, x, y, "minecraft:diamond_shovel", AiWords.t("ai.tile.area", "Area"),
                mineOff ? off : AiWords.t("ai.tile.area_short", "Clear, fill or wall a box"), mineOff ? "lock" : null, !mineOff,
                () -> AiScreens.area(this, shift()));
        boolean noTrade = guide || ai.legit();
        this.tile(ui, 4, x, y, "minecraft:emerald", AiWords.t("ai.name.trade", "Trade"),
                guide ? off : noTrade ? AiWords.t("ai.tile.not_legit", "Not in Jello Legit") : AiWords.t("ai.tile.trade_sub", "Buy and sell with villagers"),
                noTrade ? "lock" : null, !noTrade, () -> AiScreens.trade(this, shift()));
        this.tile(ui, 5, x, y, "minecraft:chest", AiWords.t("ai.tile.storage", "Storage"), AiWords.t("ai.tile.storage_sub", "Find, sort and restock"),
                null, true, () -> AiScreens.storage(this));
        this.tile(ui, 6, x, y, null, AiWords.t("ai.tile.follow", "Follow"),
                guide ? off : AiWords.t("ai.tile.follow_sub", "A player or a mob"), guide ? "lock" : null, !guide,
                () -> AiScreens.follow(this, shift()));
        this.tile(ui, 7, x, y, "minecraft:filled_map", AiWords.t("ai.tile.explore", "Explore"),
                guide ? off : AiWords.t("ai.tile.explore_sub", "Walk into new chunks"), guide ? "lock" : null, !guide,
                () -> AiActions.run(new JobSpec.Explore(null, 0, AiWords.t("ai.tile.explore", "Explore")), shift()));

        AiKit.divH(ui, x + 34.0F, y + 416.0F, 418.0F);
        float ry = y + 426.0F;
        this.navRow(ui, "design", x, ry, AiIcon.SPARK, AiWords.t("ai.hub.design", "Design a build"),
                AiWords.t("ai.hub.design_sub", "Describe it, see it, build it"), () -> AiScreens.design(this));
        ry += NAV_ROW;
        this.navRow(ui, "build", x, ry, AiIcon.BOX, AiWords.t("ai.tile.build_sub", "Schematics"), buildLine(), AiScreens::build);
        ry += NAV_ROW;
        Runnable module = AiHooks.buildModule();
        if (module != null) {
            this.navRow(ui, "module", x, ry, AiIcon.SPARK, AiWords.t("ai.hub.module", "Build a module"),
                    AiWords.t("ai.hub.module_sub", "Jello AI writes a new module from a chat"), module);
            ry += NAV_ROW;
        }

        int routines = Routines.all().size();
        this.navRow(ui, "routines", x, ry, AiIcon.LIST, AiWords.t("ai.hub.routines", "Routines"),
                routines == 0 ? AiWords.t("ai.hub.routines_none", "Chain jobs and run them on a trigger")
                        : AiWords.t("ai.hub.routines_n", "{0} saved", routines), AiScreens::routines);
        ry += NAV_ROW;
        this.navRow(ui, "queue", x, ry, AiIcon.CLOCK, AiWords.t("ai.hub.queue_reports", "Queue, history and reports"),
                this.reports == 0 ? AiWords.t("ai.hub.reports_none", "No reports yet") : this.reports == 1 ? AiWords.t("ai.hub.reports_one", "1 report")
                        : AiWords.t("ai.hub.reports_n", "{0} reports", this.reports), () -> AiScreens.queue(this));
    }

    /** {@code item} null: the player's own face. */
    private void tile(Ui6Context ui, int i, float colX, float colY, @Nullable String item, String title, String sub, @Nullable String badge,
                      boolean enabled, Runnable action) {
        float x = colX + 34.0F + (i % 2) * 214.0F;
        float y = colY + 62.0F + (i / 2) * 86.0F;
        Ui6Canvas c = ui.canvas();
        c.push();
        if (!enabled) {
            c.opacity(0.5F);
        }

        Ui6Input.State st = AiKit.tileButton(ui, AiKit.part("tile", i), x, y, 204.0F, 76.0F, enabled);
        if (item != null) {
            AiKit.item(ui, item, x + 14.0F, y + 22.0F, 32.0F);
        } else if (this.minecraft.player != null) {
            Ui6Avatar.head(ui, this.minecraft.player.getSkin().body().texturePath(), x + 14.0F, y + 22.0F, 32.0F);
        } else {
            AiKit.item(ui, "minecraft:lead", x + 14.0F, y + 22.0F, 32.0F);
        }

        float room = 134.0F;
        if ("guide".equals(badge)) {
            String text = AiWords.t("ai.hub.guide_chip", "Guide");
            float w = AiKit.chipWidth(ui, text, false, 11.5F);
            AiKit.chip(ui, text, Chip.AC, false, x + 196.0F - w, y + 8.0F, 20.0F, 11.5F);
            room -= w;
        } else if ("lock".equals(badge)) {
            AiIcon.LOCK.draw(c, x + 180.0F, y + 9.0F, 15.0F, AiLook.faint());
            room -= 14.0F;
        }

        // the two lines sit in the middle of the tile, three when the second is long
        boolean two = ui.textWidth(AiLook.ui(), sub, 12.0F) > 134.0F;
        float top = y + (two ? 13.5F : 21.0F);
        AiKit.textFit(ui, AiLook.ui(), title, x + 58.0F, top, 16.0F, AiLook.ink(), room);
        AiKit.para(ui, sub, x + 58.0F, top + 19.0F, 134.0F, 12.0F, 15.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        c.pop();
        if (st.clicked()) {
            action.run();
        }
    }

    /** The list under the tiles: five rows between the line at 416 and the card's edge (board r13). */
    private static final float NAV_ROW = 49.0F;

    /** "Starter house, 62% built", or what the row is for with nothing loaded. */
    private static String buildLine() {
        PlacementView view = SchematicManager.get().activeView();
        if (view == null) {
            return AiWords.t("ai.hub.schematics_none", "Load one and build it");
        }

        BuildProgress progress = SchematicManager.get().progress();
        String name = view.schematic().name();
        return progress.total() == 0L ? name : AiWords.t("ai.tile.build_done", "{0}, {1}% built", name, Math.round(progress.fraction() * 100.0F));
    }

    private void navRow(Ui6Context ui, Object id, float colX, float y, AiIcon icon, String title, String sub, Runnable action) {
        float x = colX + 34.0F;
        Ui6Input.State st = AiKit.row(ui, id, x - 12.0F, y, 436.0F, 46.0F, false, true);
        icon.draw(ui.canvas(), x, y + 13.0F, 20.0F, AiLook.accent());
        AiKit.textFit(ui, AiLook.ui(), title, x + 34.0F, y + 5.5F, 16.0F, AiLook.ink(), 350.0F);
        AiKit.textFit(ui, AiLook.ui(), sub, x + 34.0F, y + 25.0F, 12.5F, AiLook.muted(), 350.0F);
        AiIcon.CHEVRON.draw(ui.canvas(), x + 396.0F, y + 15.0F, 16.0F, AiLook.faint());
        if (st.clicked()) {
            action.run();
        }
    }

    // ------------------------------------------------------------------------------------------------ column C

    private void columnC(Ui6Context ui, JelloAi ai, AiStatus st, float x, float y) {
        AiKit.sect(ui, AiWords.t("ai.hub.queue", "Queue"), x + 34.0F, y + 34.0F);
        List<QueuedJob> queue = ai.queue();
        JobSpec now = st.active() ? st.job() : null;
        if (now == null && queue.isEmpty()) {
            AiKit.dashedBox(ui, x + 34.0F, y + 62.0F, 366.0F, 120.0F, AiLook.rTile(), 1.5F, AiLook.six() ? 0x29000000 : 0x38000000);
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.hub.nothing_queued", "Nothing queued"), x + 217.0F, y + 113.0F, 16.0F,
                    AiLook.ink(), Ui6Canvas.Align.CENTER);
            AiKit.para(ui, AiWords.t("ai.hub.queue_short", "Shift-click a start tile to line jobs up"),
                    x + 50.0F, y + 127.0F, 334.0F, 13.0F, 16.0F, AiLook.muted(), Ui6Canvas.Align.CENTER, 2, AiLook.ui());
        } else {
            float ry = y + 58.0F;
            int rows = 0;
            int more = queue.size() + (now != null ? 1 : 0) - 3;
            if (more > 0) {
                AiKit.text(ui, AiLook.ui(), AiWords.t("ai.hub.queue_more", "+{0} more", more), x + 400.0F, y + 32.0F, 13.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
            }

            boolean dim = st.phase() == AiStatus.Phase.STUCK;
            if (now != null) {
                String sub = AiWords.phase(st) + (st.etaTicks() >= 0 ? " · " + AiWords.t("ai.hub.left_time", "{0} left", AiWords.eta(st.etaTicks())) : "");
                this.queueRow(ui, "now", x, ry, null, now, AiWords.jobTitle(now), sub, false);
                ry += 60.0F;
                rows++;
            }

            for (int i = 0; i < queue.size() && rows < 3; i++, rows++) {
                QueuedJob q = queue.get(i);
                this.queueRow(ui, q.id(), x, ry, String.valueOf(i + 1 + (now != null ? 1 : 0)), q.spec(), AiWords.jobName(q.spec()),
                        AiWords.jobDetail(q.spec()), dim);
                ry += 60.0F;
            }
        }

        int rows = Math.min(3, queue.size() + (now != null ? 1 : 0));
        this.recentPlaces(ui, ai, x, y + (rows == 3 ? 26.0F : 0.0F));
        Ui6Input.State settings = AiKit.row(ui, "settings", x + 24.0F, y + 626.0F, 386.0F, 40.0F, false, true);
        AiIcon.GEAR.draw(ui.canvas(), x + 34.0F, y + 636.0F, 20.0F, AiLook.accent());
        AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.hub.settings", "Settings"), x + 64.0F, y + 637.0F, 15.0F, AiLook.muted(), 330.0F);
        if (settings.clicked()) {
            AiScreens.settings(this, 0);
        }
    }

    private void queueRow(Ui6Context ui, Object id, float colX, float y, @Nullable String number, JobSpec spec, String title, String sub,
                          boolean dim) {
        float x = colX + 24.0F;
        Ui6Canvas c = ui.canvas();
        c.push();
        if (dim) {
            c.opacity(0.5F);
        }

        Ui6Input.State st = AiKit.row(ui, AiKit.part("q", id), x, y, 386.0F, 56.0F, number == null, true);
        float at = x + 10.0F;
        if (number == null) {
            at += AiKit.chipSmall(ui, AiWords.t("ai.hub.now", "Now"), Chip.AC, false, at, y + 17.0F) + 12.0F;
        } else {
            ui.textMiddle(AiLook.ui(), number, at + 11.0F, y + 28.0F, 15.0F, AiLook.faint(), Ui6Canvas.Align.CENTER);
            at += 34.0F;
        }

        AiKit.item(ui, AiWords.jobIcon(spec), at, y + 17.0F, 22.0F);
        at += 34.0F;
        float tw = x + 386.0F - 40.0F - at;
        AiKit.textFit(ui, AiLook.ui(), title, at, y + 9.0F, 16.0F, AiLook.ink(), tw);
        AiKit.textFit(ui, AiLook.ui(), sub, at, y + 29.0F, 13.0F, AiLook.muted(), tw);
        AiIcon.DRAG.draw(c, x + 386.0F - 28.0F, y + 19.0F, 18.0F, AiLook.faint());
        c.pop();
        if (st.clicked()) {
            AiScreens.queue(this);
        }
    }

    private record Place(String name, BlockPos pos, ResourceKey<Level> dim, boolean yKnown, int color) {
    }

    /** Jello AI's own recent destinations first, then the pathing service's, then the last death; four at most. */
    private List<Place> places(JelloAi ai) {
        List<Place> out = new ArrayList<>();
        if (!W2Services.inWorld()) {
            return out;
        }

        Waypoint death = AutoWaypoints.latestDeath();
        int max = death != null ? 3 : 4;
        for (JobRecord record : ai.history()) {
            if (out.size() >= max) {
                break;
            }

            if (record.spec() instanceof JobSpec.GoTo g) {
                this.addPlace(out, g.label(), g.pos(), g.dimension(), g.yKnown(), death);
            } else if (record.spec() instanceof JobSpec.Stash s) {
                this.addPlace(out, s.place().name(), s.place().pos(), s.place().dimension(), true, death);
            }
        }

        for (PathStatus.RecentGoal goal : W2Services.pathing().recentGoals()) {
            if (out.size() >= max) {
                break;
            }

            this.addPlace(out, goal.label(), goal.pos(), goal.dimension(), goal.yKnown(), death);
        }

        if (death != null) {
            out.add(new Place(death.name(), death.pos(), death.dim(), death.yKnown(), AiLook.danger()));
        }

        return out;
    }

    private void addPlace(List<Place> out, String name, BlockPos pos, ResourceKey<Level> dim, boolean yKnown, @Nullable Waypoint death) {
        if (death != null && pos.equals(death.pos()) && dim.equals(death.dim())) {
            return;
        }

        for (Place p : out) {
            if (p.pos().equals(pos) && p.dim().equals(dim)) {
                return;
            }
        }

        int color = PIN_COLORS[out.size() % PIN_COLORS.length];
        for (Waypoint w : W2Services.waypoints().all()) {
            if (w.pos().equals(pos) && w.dim().equals(dim)) {
                color = w.color() | 0xFF000000;
                break;
            }
        }

        out.add(new Place(name, pos, dim, yKnown, color));
    }

    private void recentPlaces(Ui6Context ui, JelloAi ai, float x, float y) {
        List<Place> places = this.places(ai);
        if (places.isEmpty()) {
            return;
        }

        AiKit.sect(ui, AiWords.t("ai.hub.recent", "Recent places"), x + 34.0F, y + 220.0F);
        float ry = y + 246.0F;
        for (int i = 0; i < places.size(); i++) {
            Place p = places.get(i);
            Ui6Input.State st = AiKit.row(ui, AiKit.part("place", i), x + 24.0F, ry - 4.0F, 386.0F, 46.0F, false, true);
            AiIcon.PIN.draw(ui.canvas(), x + 34.0F, ry + 8.5F, 21.0F, p.color());
            double d = W2Services.distanceTo(p.pos(), p.dim(), p.yKnown());
            String dist = d >= 0 ? AiWords.distance(d) : AiWords.dimension(p.dim());
            float dw = ui.textMiddle(AiLook.ui(), dist, x + 400.0F, ry + 19.0F, 14.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
            float tw = 400.0F - 66.0F - dw - 12.0F;
            AiKit.textFit(ui, AiLook.ui(), p.name(), x + 67.0F, ry + 1.5F, 16.0F, AiLook.ink(), tw);
            AiKit.textFit(ui, AiLook.ui(), AiWords.dimension(p.dim()), x + 67.0F, ry + 21.0F, 12.5F, AiLook.muted(), tw);
            if (st.clicked()) {
                JobSpec.GoTo spec = new JobSpec.GoTo(p.pos(), p.dim(), p.yKnown(), p.name(),
                        p.yKnown() ? JobSpec.Precision.NEAR : JobSpec.Precision.COLUMN, 2, false, false);
                AiActions.run(spec, shift());
            }

            ry += 50.0F;
        }
    }
}
