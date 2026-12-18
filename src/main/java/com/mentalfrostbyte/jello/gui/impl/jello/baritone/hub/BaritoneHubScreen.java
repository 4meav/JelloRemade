package com.mentalfrostbyte.jello.gui.impl.jello.baritone.hub;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainRunner;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainStep;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.Chains;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.Routines;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.ActionButton;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloCardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.Tile;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.mine.MineScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.settings.BaritoneSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.target.GotoScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.impl.AutoWaypoints;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Baritone Hub: what the pathfinder is doing right now, the controls for it, and the way into every other
 * Baritone screen. Left column: state pill, goal, progress ring, ETA / distance / segment, Pause and Stop.
 * Right column: Goto, Mine, Maps, Settings tiles and the last goals (click to go again).
 * Without Baritone it stays useful: Goto and Maps work (Guide mode), Mine and Settings explain why they are off.
 */
public class BaritoneHubScreen extends JelloCardScreen {
    public static final int WIDTH = 660;
    public static final int HEIGHT = 430;
    /** Width of the status column; the divider sits here. */
    public static final int SPLIT = 330;
    private static final long FORCE_STOP_AFTER_MS = 1500L;

    private final ActionButton pauseButton;
    private final ActionButton stopButton;
    private final TextButton forceStopButton;
    private final Tile mineTile;
    private final Tile settingsTile;
    private long stopClickedAt;

    public BaritoneHubScreen() {
        super("BaritoneHub", "Baritone", WIDTH, HEIGHT, SPLIT);
        PathingService service = W2Services.pathing();
        this.card.subtitle = service.isAvailable() ? service.backendName() : JelloText.t("pathing.screen.hub.guideMode", "Guide mode");
        int w = this.card.getWidthA();
        int h = this.card.getHeightA();

        this.card.addToList(new StatusView(this.card, "status", 0, 0, SPLIT, h - 84));
        // top right of the status column: chains ("Then..." while a job runs)
        this.card.addToList(new ChainButton(this.card, "chain", SPLIT - 30 - 150, 20, 150, 30));
        this.card.addToList(this.pauseButton = new ActionButton(this.card, "pause", 30, h - 74, 130, 44, ActionButton.ORANGE, JelloText.t("pathing.screen.hub.pause", "Pause")));
        this.pauseButton.onClick((screen, button) -> {
            PathingService pathing = W2Services.pathing();
            if (pathing.isPaused()) {
                pathing.resume();
            } else {
                pathing.pause();
            }
        });
        this.card.addToList(this.stopButton = new ActionButton(this.card, "stop", 170, h - 74, 130, 44, ActionButton.RED, JelloText.t("pathing.screen.hub.stop", "Stop")));
        this.stopButton.onClick((screen, button) -> {
            W2Services.stopPathing();
            this.stopClickedAt = System.currentTimeMillis();
        });
        String force = JelloText.t("pathing.screen.hub.forceStop", "Force stop");
        this.card.addToList(this.forceStopButton = new TextButton(this.card, "forceStop",
                170, h - 26, GuiUx.width(ResourceRegistry.JelloLightFont14, force), 20,
                new ColorHelper(ClientColors.PALE_YELLOW.getColor()), force, ResourceRegistry.JelloLightFont14));
        this.forceStopButton.onClick((screen, button) -> W2Services.pathing().forceStop());
        this.forceStopButton.setSelfVisible(false);

        // Right column: a 2×2 grid of tiles, then recent goals.
        int left = SPLIT + 30;
        int gap = 12;
        int tileW = (w - left - 30 - gap) / 2;
        int tileH = 96;
        int top = 62;
        this.card.addToList(new Tile(this.card, "gotoTile", left, top, tileW, tileH, new ItemStack(Items.COMPASS),
                W2Services.gotoLabel(), service.isAvailable() ? JelloText.t("pathing.screen.hub.anyTarget", "Any target") : JelloText.t("pathing.screen.hub.arrowGuide", "Arrow guide"),
                () -> this.navigate(new GotoScreen())));
        this.card.addToList(this.mineTile = new Tile(this.card, "mineTile", left + tileW + gap, top, tileW, tileH, new ItemStack(Items.DIAMOND_PICKAXE),
                JelloText.t("pathing.screen.hub.mine", "Mine"), JelloText.t("pathing.screen.hub.oresAndBlocks", "Ores and blocks"), () -> this.navigate(new MineScreen())));
        this.card.addToList(new Tile(this.card, "mapsTile", left, top + tileH + gap, tileW, tileH, new ItemStack(Items.FILLED_MAP),
                JelloText.t("pathing.screen.hub.maps", "Maps"), JelloText.t("pathing.screen.hub.waypoints", "Waypoints"), com.mentalfrostbyte.jello.atlas.AtlasEntry::open));
        this.card.addToList(this.settingsTile = new Tile(this.card, "settingsTile", left + tileW + gap, top + tileH + gap, tileW, tileH,
                new ItemStack(Items.COMPARATOR), JelloText.t("pathing.screen.hub.settings", "Settings"), JelloText.t("pathing.screen.hub.allOptions", "All options"), () -> this.navigate(new BaritoneSettingsScreen())));
        if (!service.isAvailable()) {
            this.mineTile.setEnabled(false, JelloText.t("pathing.screen.hub.needsBaritone", "Needs Baritone"));
            this.settingsTile.setEnabled(false, JelloText.t("pathing.screen.hub.needsBaritone", "Needs Baritone"));
        } else if (service.settings() == null) {
            this.settingsTile.setEnabled(false, JelloText.t("pathing.screen.hub.notAvailable", "Not available"));
        }

        int recentTop = top + 2 * tileH + gap + 22;
        this.card.addToList(new RecentGoals(this.card, "recent", left - 10, recentTop, w - left - 20, h - recentTop - 20));
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        PathStatus status = W2Services.displayStatus();
        boolean baritoneRun = status.state() == PathStatus.State.PLANNING || status.state() == PathStatus.State.PATHING
                || status.state() == PathStatus.State.PAUSED || status.state() == PathStatus.State.PORTAL_TRANSIT;
        if (status.state() == PathStatus.State.PAUSED) {
            this.pauseButton.restyle(JelloText.t("pathing.screen.hub.resume", "Resume"), ActionButton.BLUE);
        } else {
            this.pauseButton.restyle(JelloText.t("pathing.screen.hub.pause", "Pause"), ActionButton.ORANGE);
        }
        this.pauseButton.setEnabled(baritoneRun);
        boolean chain = ChainRunner.get().isRunning();
        this.stopButton.setEnabled(status.isActive() || chain);
        if (!status.isActive()) {
            this.stopClickedAt = 0L;
        }
        // Force stop only shows when a Stop did not take within 1.5 s (Baritone finishing a jump or a block break).
        this.forceStopButton.setSelfVisible(status.isActive() && this.stopClickedAt > 0L
                && System.currentTimeMillis() - this.stopClickedAt > FORCE_STOP_AFTER_MS);
    }

    /** Left column: pill, goal, ring, stats and the one-line message. Draws only; the buttons sit under it. */
    private static class StatusView extends Element {
        StatusView(CustomGuiScreen parent, String name, int x, int y, int width, int height) {
            super(parent, name, x, y, width, height, false);
        }

        /** A chain between Baritone jobs: waiting, a countdown, or about to start the next step. */
        private void drawChainStep(ChainRunner chain, float partialTicks) {
            int x = this.xA + 30;
            int y = this.yA + 25;
            boolean countdown = chain.inCountdown();
            JelloDraw.pill(x, y, countdown ? JelloText.t("pathing.screen.chain.countdown", "Countdown") : JelloText.t("pathing.screen.chain.chain", "Chain"), countdown ? JelloDraw.RED : JelloDraw.BLUE, partialTicks);
            String title = countdown ? chain.countdownTitle() : chain.stepTitle();
            GuiUx.text(ResourceRegistry.JelloLightFont25, x, y + 36, JelloDraw.fit(ResourceRegistry.JelloLightFont25, title, this.widthA - 60),
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.8F * partialTicks));
            JelloDraw.note(x, y + 66, chain.name() != null ? chain.name() : JelloText.t("pathing.screen.chain.chain", "Chain"), partialTicks);
            float progress = countdown ? chain.countdownFraction() : chain.stepFraction();
            float cx = (float) (this.xA + this.widthA / 2);
            float cy = (float) (this.yA + 186);
            JelloDraw.ring(cx, cy, 62.0F, 7.0F, progress, countdown ? JelloDraw.RED : JelloDraw.BLUE, partialTicks);
            // the countdown's seconds, a wait's time left ("5 s"), or how many steps are done between steps
            long done = chain.slots().stream().filter(slot -> slot.state == ChainRunner.State.DONE).count();
            int waitLeft = chain.stepSecondsLeft();
            String centre = countdown ? String.valueOf(chain.countdownLeft()) : waitLeft > 0 ? ChainStep.duration(waitLeft) : done + "/" + chain.slots().size();
            GuiUx.text(ResourceRegistry.JelloLightFont25, cx, cy - 4.0F, centre,
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.8F * partialTicks), FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
            GuiUx.text(ResourceRegistry.JelloLightFont14, cx, cy + 16.0F, countdown ? JelloText.t("pathing.screen.hub.seconds", "seconds") : waitLeft > 0 ? JelloText.t("pathing.screen.hub.left", "left") : JelloText.t("pathing.screen.hub.stepsDone", "steps done"),
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.5F * partialTicks), FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
            int statsY = this.yA + 266;
            int column = (this.widthA - 60) / 3;
            JelloDraw.stat(x, statsY, JelloText.t("pathing.screen.hub.step", "Step"), chain.progressCount(), partialTicks);
            ChainRunner.Slot next = chain.next();
            JelloDraw.stat(x + column, statsY, JelloText.t("pathing.screen.hub.next", "Next"), next == null ? "-" : JelloDraw.fit(ResourceRegistry.JelloLightFont18, next.phrase(), column * 2 - 10), partialTicks);
            String line = countdown ? JelloText.t("pathing.screen.hub.countdownStay", "Move, or press Cancel in the pill, to stay") : null;
            if (line != null) {
                GuiUx.text(ResourceRegistry.JelloLightFont14, x, this.yA + this.heightA - 22, line,
                        RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.5F * partialTicks));
            }
        }

        @Override
        public void draw(float partialTicks) {
            ChainRunner chain = ChainRunner.get();
            if (chain.isRunning() && !chain.onPathStep()) {
                this.drawChainStep(chain, partialTicks);
                return;
            }
            PathStatus status = W2Services.displayStatus();
            int x = this.xA + 30;
            int y = this.yA + 25;
            // Baritone mining and building report PATHING; say what it is doing.
            BuildProgress build = W2Services.isJob(status) ? W2Services.buildProgress() : null;
            String pill = status.state() != PathStatus.State.PATHING ? JelloDraw.stateLabel(status.state())
                    : build != null ? JelloText.t("pathing.screen.hub.building", "Building")
                    : JelloDraw.isMining(status.process()) ? JelloText.t("pathing.screen.hub.mining", "Mining") : JelloDraw.stateLabel(status.state());
            int pillWidth = JelloDraw.pill(x, y, pill, JelloDraw.stateColor(status.state()), partialTicks);
            if (status.legs() > 1) {
                JelloDraw.note(x + pillWidth + 10, y + 4, JelloText.t("pathing.screen.hub.leg", "Leg {0} of {1}", status.leg(), status.legs()), partialTicks);
            }

            String goal = status.goal() != null ? status.goal() : JelloText.t("pathing.screen.hub.noGoal", "No goal");
            GuiUx.text(ResourceRegistry.JelloLightFont25, x, y + 36,
                    JelloDraw.fit(ResourceRegistry.JelloLightFont25, goal, this.widthA - 60),
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, (status.goal() != null ? 0.8F : 0.4F) * partialTicks));
            if (status.goalPos() != null) {
                JelloDraw.note(x, y + 66, W2Services.formatCoords(status.goalPos(), true) + "  ·  " + W2Services.dimensionName(status.goalDimension()), partialTicks);
            }

            // Ring: spinner while calculating or when the backend cannot tell; full on arrival.
            float progress = switch (status.state()) {
                case PLANNING -> -1.0F;
                case ARRIVED -> 1.0F;
                case IDLE, CANCELLED -> 0.0F;
                default -> build != null ? build.fraction() : status.progress() >= 0.0F ? status.progress() : -1.0F;
            };
            float cx = (float) (this.xA + this.widthA / 2);
            float cy = (float) (this.yA + 186);
            JelloDraw.ring(cx, cy, 62.0F, 7.0F, progress, JelloDraw.stateColor(status.state()), partialTicks);
            String centre = progress >= 0.0F && status.state() != PathStatus.State.IDLE ? Math.round(progress * 100.0F) + "%" : "-";
            GuiUx.text(ResourceRegistry.JelloLightFont25, cx, status.state() == PathStatus.State.IDLE ? cy : cy - 4.0F, centre,
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.8F * partialTicks), FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
            GuiUx.text(ResourceRegistry.JelloLightFont14, cx, cy + 16.0F, status.state() == PathStatus.State.IDLE ? "" : build != null ? JelloText.t("pathing.screen.hub.built", "built") : JelloDraw.processLabel(status.process()),
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.5F * partialTicks), FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);

            int statsY = this.yA + 266;
            int column = (this.widthA - 60) / 3;
            JelloDraw.stat(x, statsY, JelloText.t("pathing.screen.hub.eta", "ETA"), W2Services.formatEta(status.etaTicks()), partialTicks);
            if (build != null) {
                // a build has no distance or segment; its block count gets the room of both
                JelloDraw.stat(x + column, statsY, JelloText.t("pathing.screen.hub.blocks", "Blocks"), JelloText.t("pathing.screen.hub.blocksOf", "{0} of {1}", build.correct(), build.total()), partialTicks);
            } else {
                JelloDraw.stat(x + column, statsY, JelloText.t("pathing.screen.hub.distance", "Distance"), status.distance() >= 0 ? W2Services.formatDistance(status.distance()) : "-", partialTicks);
                JelloDraw.stat(x + column * 2, statsY, JelloText.t("pathing.screen.hub.segment", "Segment"), W2Services.formatEta(status.segmentTicks()), partialTicks);
            }

            String line;
            int color = JelloDraw.TEXT;
            if (!W2Services.hasBaritone()) {
                String reason = W2Services.pathing().unavailableReason();
                line = JelloText.t("pathing.screen.hub.notInstalled", "{0}. Goto shows an arrow instead.", reason != null ? reason : JelloText.t("pathing.screen.hub.baritoneMissing", "Baritone isn't installed"));
            } else if (status.state() == PathStatus.State.FAILED) {
                line = status.message() != null ? status.message() : JelloText.t("pathing.screen.hub.noPath", "No path to the goal");
                color = JelloDraw.RED;
            } else if (status.state() == PathStatus.State.ARRIVED) {
                line = status.goal() != null ? JelloText.t("pathing.screen.hub.arrivedAt", "Arrived at {0}", status.goal()) : JelloText.t("pathing.screen.hub.arrived", "Arrived");
            } else if (status.state() == PathStatus.State.CANCELLED) {
                line = status.message() != null ? status.message() : JelloText.t("pathing.screen.hub.stopped", "Stopped");
            } else {
                line = status.message();
            }
            ChainRunner.Slot next = chain.isRunning() ? chain.next() : null;
            if (line == null && next != null) {
                line = JelloText.t("pathing.screen.hub.then", "Then {0}", Character.toLowerCase(next.phrase().charAt(0)) + next.phrase().substring(1));
            }
            if (line != null) {
                GuiUx.text(ResourceRegistry.JelloLightFont14, x, this.yA + this.heightA - 22,
                        JelloDraw.fit(ResourceRegistry.JelloLightFont14, line, this.widthA - 60),
                        RenderUtil2.applyAlpha(color, (color == JelloDraw.TEXT ? 0.5F : 0.9F) * partialTicks));
            }
        }
    }

    /** Opens the chain builder: "Then..." while a job runs, the running chain's step, else "Chains". */
    private static class ChainButton extends Element {
        private final Spring hover = new Spring(0, Spring.FAST_OMEGA);

        ChainButton(CustomGuiScreen parent, String name, int x, int y, int width, int height) {
            super(parent, name, x, y, width, height, false);
            this.onClick((screen, button) -> {
                if (Chains.enabled()) {
                    ChainScreen.open(true);
                }
            });
        }

        private String label() {
            ChainRunner chain = ChainRunner.get();
            if (chain.isRunning()) {
                return chain.progressLabel();
            }
            return W2Services.displayStatus().isActive() ? JelloText.t("pathing.screen.chain.then", "Then...") : JelloText.t("pathing.screen.hub.chains", "Chains");
        }

        private float pillWidth() {
            return UxRender.width(UxRender.LIGHT14, this.label()) + 40;
        }

        @Override
        public void draw(float partialTicks) {
            if (!Chains.enabled()) {
                // Jello Legit: chains are Jello's
                return;
            }
            float w = this.pillWidth();
            float x = this.xA + this.widthA - w;
            float y = this.yA;
            float h = this.hover.target(this.method13298() ? 1 : 0).get();
            boolean running = ChainRunner.get().isRunning();
            UxRender.round(x, y, w, this.heightA, this.heightA / 2.0F, UxRender.alpha(UxRender.ACCENT, (running ? 0.9F + 0.1F * h : 0.1F + 0.08F * h) * partialTicks));
            int fg = running ? UxRender.WHITE : UxRender.ACCENT;
            (running ? UxIcons.GO : W2Services.displayStatus().isActive() ? UxIcons.PLUS : UxIcons.LIST)
                    .draw(x + 17, y + this.heightA / 2.0F, 11, UxRender.alpha(fg, partialTicks));
            UxRender.text(UxRender.LIGHT14, x + 29, y + (this.heightA - UxRender.height(UxRender.LIGHT14)) / 2.0F, this.label(), UxRender.alpha(fg, partialTicks));
        }
    }

    /**
     * "Recent" heading and up to four 30 px rows: "Go back" to your last death first (W1's death waypoint, so it
     * survives a restart), then the recent goals. A click goes there again.
     */
    private static class RecentGoals extends Element {
        private static final int ROW = 30;
        private static final int HEAD = 28;
        private int mouseX;
        private int mouseY;
        /** The second tab: saved chains, run in one click. */
        private boolean routines;
        private final java.util.Map<String, Spring> knobs = new java.util.HashMap<>();

        /** One row: label, coordinates, the right-hand note, what a click does, and the routine it runs (Routines tab). */
        private record Row(String label, String coords, String note, boolean death, Runnable action, Routines.@Nullable Routine routine) {
            Row(String label, String coords, String note, boolean death, Runnable action) {
                this(label, coords, note, death, action, null);
            }

            /** A routine with a trigger shows its arm switch at the right. */
            boolean armable() {
                return this.routine != null && !this.routine.trigger().manual();
            }
        }

        private static final int SWITCH_W = 30;

        RecentGoals(CustomGuiScreen parent, String name, int x, int y, int width, int height) {
            super(parent, name, x, y, width, height, false);
            this.onClick((screen, button) -> {
                if (this.mouseY - this.method13272() < HEAD) {
                    float tab = this.mouseX - this.method13271() - 10 - GuiUx.width(ResourceRegistry.JelloLightFont25, JelloText.t("pathing.screen.hub.recent", "Recent")) - 8;
                    this.routines = tab >= 0 && Chains.enabled();
                    return;
                }
                Row row = this.rowAt(this.mouseY);
                if (row != null) {
                    if (row.armable() && this.mouseX >= this.method13271() + this.widthA - 10 - SWITCH_W - 6) {
                        Chains.setArmed(row.routine(), !row.routine().armed());
                        return;
                    }
                    row.action().run();
                }
            });
        }

        private List<Row> rows() {
            int capacity = Math.max(0, (this.heightA - HEAD) / ROW);
            List<Row> rows = new ArrayList<>();
            if (this.routines && !Chains.enabled()) {
                this.routines = false;
            }
            if (this.routines) {
                for (Routines.Routine routine : Routines.all()) {
                    int steps = routine.steps().size();
                    String note = routine.trigger().manual() ? steps == 1 ? JelloText.t("pathing.screen.hub.steps.one", "{0} step", steps) : JelloText.t("pathing.screen.hub.steps.many", "{0} steps", steps) : routine.trigger().label();
                    rows.add(new Row(routine.name(), "", note, false, () -> Chains.run(routine), routine));
                }
                return rows.size() > capacity ? rows.subList(0, capacity) : rows;
            }
            Waypoint death = AutoWaypoints.latestDeath();
            if (death != null) {
                String coords = W2Services.formatCoords(death.pos(), death.yKnown());
                if (!death.dim().equals(W2Services.playerDimension())) {
                    coords = W2Services.dimensionName(death.dim()) + "  " + coords;
                }
                rows.add(new Row(JelloText.t("pathing.screen.hub.goBack", "Go back"), coords, JelloText.t("pathing.screen.hub.lastDeath", "last death"), true, () -> {
                    String failure = W2Services.gotoOrStop(death);
                    if (failure != null) {
                        StatusPill.post(UxIcons.ALERT, JelloText.t("pathing.screen.hub.cantGoBack", "Can't go back"), failure, UxRender.RED, 3200L);
                    }
                }));
            }
            for (PathStatus.RecentGoal goal : W2Services.pathing().recentGoals()) {
                if (death != null && goal.pos().equals(death.pos()) && goal.dimension().equals(death.dim())) {
                    continue;
                }
                GotoOptions.Precision precision = goal.yKnown() ? GotoOptions.Precision.NEAR : GotoOptions.Precision.XZ_ONLY;
                rows.add(new Row(goal.label(), W2Services.formatCoords(goal.pos(), goal.yKnown()), JelloDraw.ago(goal.atMs()), false,
                        () -> W2Services.pathing().goTo(goal.pos(), goal.dimension(), new GotoOptions(precision, 2, false, false, goal.label()))));
            }
            return rows.size() > capacity ? rows.subList(0, capacity) : rows;
        }

        private @Nullable Row rowAt(int mouseY) {
            int index = (mouseY - this.method13272() - HEAD) / ROW;
            List<Row> rows = this.rows();
            return mouseY - this.method13272() >= HEAD && index >= 0 && index < rows.size() ? rows.get(index) : null;
        }

        @Override
        public void updatePanelDimensions(int newHeight, int newWidth) {
            super.updatePanelDimensions(newHeight, newWidth);
            this.mouseX = newHeight;
            this.mouseY = newWidth;
        }

        @Override
        public void draw(float partialTicks) {
            if (Chains.enabled()) {
                int recentW = GuiUx.width(ResourceRegistry.JelloLightFont25, JelloText.t("pathing.screen.hub.recent", "Recent"));
                GuiUx.text(ResourceRegistry.JelloLightFont25, this.xA + 10, this.yA, JelloText.t("pathing.screen.hub.recent", "Recent"),
                        RenderUtil2.applyAlpha(JelloDraw.TEXT, (this.routines ? 0.25F : 0.6F) * partialTicks));
                GuiUx.text(ResourceRegistry.JelloLightFont25, this.xA + 10 + recentW + 16, this.yA, JelloText.t("pathing.screen.chain.routines", "Routines"),
                        RenderUtil2.applyAlpha(JelloDraw.TEXT, (this.routines ? 0.6F : 0.25F) * partialTicks));
            } else {
                // Jello Legit: no chains, so the heading is the plain "Recent" it always was
                JelloDraw.heading(this.xA + 10, this.yA, JelloText.t("pathing.screen.hub.recent", "Recent"), partialTicks);
            }
            List<Row> rows = this.rows();
            if (rows.isEmpty()) {
                JelloDraw.note(this.xA + 10, this.yA + HEAD + 6, this.routines ? JelloText.t("pathing.screen.hub.emptyRoutines", "Save a chain from Chains to run it here") : JelloText.t("pathing.screen.hub.emptyGoals", "Goals you go to show up here"), partialTicks);
                return;
            }

            int hovered = this.method13298() && this.mouseY - this.method13272() >= HEAD ? (this.mouseY - this.method13272() - HEAD) / ROW : -1;
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                int rowY = this.yA + HEAD + i * ROW;
                if (i == hovered) {
                    GuiUx.box((float) this.xA, (float) rowY, (float) this.widthA, (float) ROW,
                            RenderUtil2.applyAlpha(RenderUtil2.shiftTowardsBlack(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.03F), partialTicks));
                }
                int noteWidth = GuiUx.width(ResourceRegistry.JelloLightFont14, row.note());
                int coordsWidth = GuiUx.width(ResourceRegistry.JelloLightFont14, row.coords());
                // a triggered routine: its arm switch at the right, the trigger beside it
                int switchSpace = row.armable() ? SWITCH_W + 10 : 0;
                if (row.armable()) {
                    this.drawSwitch(this.xA + this.widthA - 10 - SWITCH_W, rowY + (ROW - 18) / 2.0F, row.routine().armed(), partialTicks);
                }
                // the death row reads as an action, in the Go blue
                int labelColor = row.death() ? RenderUtil2.applyAlpha(JelloDraw.BLUE, partialTicks)
                        : RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.7F * partialTicks);
                GuiUx.text(ResourceRegistry.JelloLightFont18, this.xA + 10, rowY + ROW / 2,
                        JelloDraw.fit(ResourceRegistry.JelloLightFont18, row.label(), Math.max(40, this.widthA - noteWidth - coordsWidth - 50 - switchSpace)),
                        labelColor, FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
                GuiUx.text(ResourceRegistry.JelloLightFont14, this.xA + this.widthA - noteWidth - 20, rowY + ROW / 2, row.coords(),
                        RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.4F * partialTicks), FontSizeAdjust.WIDTH_NEGATE, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
                GuiUx.text(ResourceRegistry.JelloLightFont14, this.xA + this.widthA - 10 - switchSpace, rowY + ROW / 2, row.note(),
                        RenderUtil2.applyAlpha(row.armable() && row.routine().armed() ? JelloDraw.BLUE : JelloDraw.TEXT, (row.armable() && row.routine().armed() ? 0.9F : 0.4F) * partialTicks),
                        FontSizeAdjust.WIDTH_NEGATE, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
            }
        }

        /** The builder's arm switch, drawn the same way here. */
        private void drawSwitch(float x, float y, boolean on, float partialTicks) {
            Spring knob = this.knobs.computeIfAbsent(x + ":" + y, k -> new Spring(on ? 1 : 0, Spring.FAST_OMEGA));
            float t = knob.target(on ? 1 : 0).get();
            UxRender.round(x, y, SWITCH_W, 18, 9, UxRender.alpha(UxRender.mix(UxRender.mix(UxRender.WHITE, UxRender.TEXT, 0.18F), UxRender.ACCENT, t), partialTicks));
            UxRender.shadow(x + 2 + 12 * t, y + 2, 14, 14, 7, 4, 1, 0.12F * partialTicks);
            UxRender.circle(x + 9 + 12 * t, y + 9, 7, UxRender.alpha(UxRender.WHITE, partialTicks));
        }
    }
}
