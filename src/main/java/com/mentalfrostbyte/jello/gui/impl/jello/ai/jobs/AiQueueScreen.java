package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Queue and history (board 11): what runs now and next, dragged into order, and the jobs that ran in this world with
 * their outcome; any of them can run again.
 */
public final class AiQueueScreen extends AiScreen {
    private static final float X = 160.0F;
    private static final float Y = 196.0F;
    private static final float W = 1600.0F;
    private static final float H = 724.0F;
    private static final int MAX_QUEUE_ROWS = 6;

    private int filter;
    private long dragging = -1L;
    private float dragGrab;
    private boolean addMenu;

    public AiQueueScreen(@Nullable Screen parent) {
        super("Queue and history", parent);
    }

    @Override
    public HubPage hubPage() {
        return HubPage.JOBS;
    }

    @Override
    public String hubTitle() {
        return AiWords.t("ai.queue.word", "Queue");
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        JelloAi ai = JelloAi.get();
        float x = this.ox + X;
        float y = this.oy + Y;
        if (AiReportsScreen.header(ui, x, y, W, H, false)) {
            this.open(new AiReportsScreen(this.parent, null));
            return;
        }

        float after = this.queue(ui, ai, x, y);
        AiKit.divV(ui, x + 664.0F, y + 24.0F, H - 48.0F);
        this.history(ui, ai, x, y);
        if (this.addMenu) {
            String[] kinds = {AiWords.t("ai.tile.goto", "Go to"), AiWords.t("ai.tile.mine", "Mine"), AiWords.t("ai.tile.area", "Area"),
                    AiWords.t("ai.tile.follow", "Follow")};
            int picked = AiKit.menu(ui, "add_menu", x + 30.0F, after + 52.0F, 220.0F, kinds, null, -1);
            if (picked >= 0) {
                this.addMenu = false;
                switch (picked) {
                    case 0 -> AiScreens.goTo(this, true);
                    case 1 -> AiScreens.mine(this, true);
                    case 2 -> AiScreens.area(this, true);
                    default -> AiScreens.follow(this, true);
                }
            } else if (picked == AiKit.MENU_CLOSED) {
                this.addMenu = false;
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ queue

    /** Returns the y under the queue's rows, where its buttons go. */
    private float queue(Ui6Context ui, JelloAi ai, float x, float y) {
        AiKit.sect(ui, AiWords.t("ai.queue.queue", "Queue"), x + 30.0F, y + 28.0F);
        AiStatus st = ai.status();
        Ui6Canvas c = ui.canvas();
        float ry = y + 54.0F;
        List<QueuedJob> queued = ai.queue();
        if (st.active() && st.job() != null) {
            this.nowRow(ui, ai, st, x + 20.0F, ry);
            ry += 108.0F;
        } else if (queued.isEmpty()) {
            AiKit.dashedBox(ui, x + 20.0F, ry, 620.0F, 150.0F, AiLook.rTile(), 1.5F, AiLook.divider());
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.hub.nothing_queued", "Nothing queued"), x + 330.0F, ry + 60.0F, 16.0F, AiLook.ink(),
                    Ui6Canvas.Align.CENTER);
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.queue.empty_sub", "Add a job, or shift-click a start tile in the Hub."), x + 330.0F,
                    ry + 86.0F, 13.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
            ry += 162.0F;
        } else {
            ry += 8.0F;
        }

        // queued jobs; drag a row by its handle to reorder
        int shown = Math.min(MAX_QUEUE_ROWS, queued.size());
        float rowTop = ry;
        int dropAt = -1;
        if (this.dragging >= 0L && !ui.input.isPointerDown()) {
            int from = indexOf(queued, this.dragging);
            int to = (int) Math.floor((ui.input.pointerY() - rowTop + 35.0F) / 70.0F);
            if (from >= 0) {
                ai.moveQueued(this.dragging, Math.max(0, Math.min(queued.size() - 1, to)));
            }

            this.dragging = -1L;
            queued = ai.queue();
        } else if (this.dragging >= 0L) {
            dropAt = Math.max(0, Math.min(shown - 1, (int) Math.floor((ui.input.pointerY() - this.dragGrab - rowTop + 35.0F) / 70.0F)));
        }

        for (int i = 0; i < shown; i++) {
            QueuedJob q = queued.get(i);
            boolean dragged = q.id() == this.dragging;
            float qy = rowTop + i * 70.0F;
            if (dragged) {
                qy = ui.input.pointerY() - this.dragGrab;
            } else if (dropAt >= 0) {
                int from = indexOf(queued, this.dragging);
                if (from >= 0 && from < i && i <= dropAt) {
                    qy -= 70.0F;
                } else if (from >= 0 && from > i && i >= dropAt) {
                    qy += 70.0F;
                }
            }

            this.queuedRow(ui, ai, q, i + (st.active() ? 2 : 1), x + 20.0F, qy, dragged);
        }

        ry = rowTop + shown * 70.0F;
        if (queued.size() > shown) {
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.queue.more", "and {0} more", queued.size() - shown), x + 36.0F, ry + 8.0F, 13.0F,
                    AiLook.muted());
            ry += 22.0F;
        }

        AiKit.Flow flow = new AiKit.Flow(x + 30.0F, ry + 10.0F, 10.0F);
        if (flow.button(ui, "add", Btn.SEC, AiWords.t("ai.queue.add", "Add a job"), AiIcon.PLUS)) {
            this.addMenu = true;
        }

        List<JobSpec> specs = new ArrayList<>();
        if (st.active() && st.job() != null) {
            specs.add(st.job());
        }

        queued.forEach(q -> specs.add(q.spec()));
        if (flow.button(ui, "routine", Btn.GHOST, AiWords.t("ai.hub.save_routine", "Save as routine"), null, true, !specs.isEmpty())) {
            AiActions.saveQueueAsRoutine(specs);
        }

        float oy = ry + 80.0F;
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.queue.ends", "When the queue ends"), x + 30.0F, oy + 3.0F, 16.0F, AiLook.ink());
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.queue.ends_sub", "What Jello does after the last job"), x + 30.0F, oy + 23.0F, 12.5F,
                AiLook.muted());
        String[] ends = {AiWords.t("ai.queue.stay", "Stay"), AiWords.t("ai.queue.go_home", "Go home"), AiWords.t("ai.queue.log_out", "Log out")};
        AiSettings settings = ai.settings();
        float sw = AiKit.segWidth(ui, ends, 14.0F);
        int on = settings.queueEnd().ordinal();
        int picked = AiKit.seg(ui, "ends", x + 630.0F - sw, oy + 4.0F, ends, on);
        if (picked != on) {
            settings.setQueueEnd(AiSettings.QueueEnd.values()[picked]);
        }

        return ry;
    }

    private static int indexOf(List<QueuedJob> list, long id) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id() == id) {
                return i;
            }
        }

        return -1;
    }

    private void nowRow(Ui6Context ui, JelloAi ai, AiStatus st, float x, float y) {
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, 620.0F, 96.0F, AiLook.rRow(), AiLook.selected());
        JobSpec job = st.job();
        AiKit.item(ui, AiWords.jobIcon(job), x + 16.0F, y + 14.0F, 40.0F);
        float tw = AiKit.textFit(ui, AiLook.ui(), AiWords.jobName(job), x + 70.0F, y + 12.4F, 17.0F, AiLook.ink(), 380.0F);
        AiKit.chipSmall(ui, AiWords.t("ai.hub.now", "Now"), Chip.AC, false, x + 70.0F + tw + 8.0F, y + 12.0F);
        List<String> parts = new ArrayList<>();
        float frac = 0.0F;
        if (job instanceof JobSpec.Mine m) {
            parts.add(AiWords.mineHow(m));
            if (st.mining() != null && st.mining().wanted() > 0) {
                parts.add(AiWords.t("ai.queue.n_of", "{0} of {1}", st.mining().gained(), st.mining().wanted()));
                frac = st.mining().gained() / (float) st.mining().wanted();
            }
        } else {
            parts.add(AiWords.phase(st));
            RouteView route = ai.route();
            if (!route.path().isEmpty()) {
                frac = route.index() / (float) route.path().size();
            }

            if (st.etaTicks() > 0) {
                parts.add(AiWords.t("ai.hub.left", "{0} left", AiWords.eta(st.etaTicks())));
            }
        }

        if (st.startedAtMs() > 0L) {
            parts.add(AiWords.clock(System.currentTimeMillis() - st.startedAtMs()));
        }

        AiKit.textFit(ui, AiLook.ui(), String.join(" · ", parts), x + 70.0F, y + 34.0F, 13.0F, AiLook.muted(), 446.0F);
        AiKit.bar(ui, x + 70.0F, y + 64.0F, 446.0F, Math.max(0.0F, Math.min(1.0F, frac)));
        boolean paused = st.phase() == AiStatus.Phase.PAUSED;
        if (AiKit.button(ui, "now_pause", x + 620.0F - 16.0F - 34.0F - 6.0F - 34.0F, y + 14.0F, Btn.SEC, "",
                paused ? AiIcon.PLAY : AiIcon.PAUSE, true, true)) {
            ai.togglePause();
        }

        if (AiKit.button(ui, "now_stop", x + 620.0F - 16.0F - 34.0F, y + 14.0F, Btn.DAN, "", AiIcon.STOP, true, true)) {
            ai.stop();
        }
    }

    private void queuedRow(Ui6Context ui, JelloAi ai, QueuedJob q, int number, float x, float y, boolean dragged) {
        Ui6Canvas c = ui.canvas();
        Object id = AiKit.part("queued", q.id());
        Ui6Input.State st = dragged ? null : AiKit.row(ui, id, x, y, 620.0F, 64.0F, false, false);
        if (dragged) {
            c.shadow(x, y, 620.0F, 64.0F, AiLook.rRow(), AiLook.menuShadow());
            c.roundRect(x, y, 620.0F, 64.0F, AiLook.rRow(), AiLook.card());
        }

        ui.textMiddle(AiLook.ui(), Integer.toString(number), x + 24.0F, y + 32.0F, 15.0F, AiLook.faint(), Ui6Canvas.Align.CENTER);
        JobSpec job = q.spec();
        AiPlaces.Place home = AiPlaces.home();
        if (job instanceof JobSpec.GoTo g && (home != null && g.pos().equals(home.pos()) || "home".equalsIgnoreCase(g.label()))) {
            AiIcon.HOME.draw(c, x + 47.0F, y + 18.0F, 28.0F, AiLook.accent());
        } else if (job instanceof JobSpec.Stash) {
            AiIcon.BOX.draw(c, x + 47.0F, y + 18.0F, 28.0F, AiLook.accent());
        } else if (job instanceof JobSpec.Mine) {
            AiKit.item(ui, "minecraft:iron_pickaxe", x + 46.0F, y + 17.0F, 30.0F);
        } else {
            AiKit.item(ui, AiWords.jobIcon(job), x + 46.0F, y + 17.0F, 30.0F);
        }

        AiKit.textFit(ui, AiLook.ui(), AiWords.jobName(job), x + 90.0F, y + 12.4F, 16.0F, AiLook.ink(), 440.0F);
        AiKit.textFit(ui, AiLook.ui(), this.queuedDetail(job), x + 90.0F, y + 33.4F, 13.0F, AiLook.muted(), 440.0F);

        boolean hovered = st != null && st.hovered();
        if (hovered || dragged) {
            Ui6Input.State remove = ui.input.widget(AiKit.part("remove", q.id()), x + 548.0F, y + 18.0F, 28.0F, 28.0F, true);
            if (remove.hovered()) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            AiIcon.X.draw(c, x + 553.0F, y + 23.0F, 18.0F, remove.hovered() ? AiLook.danger() : AiLook.faint());
            if (remove.clicked()) {
                ai.removeQueued(q.id());
            }
        }

        Ui6Input.State handle = ui.input.widget(AiKit.part("handle", q.id()), x + 580.0F, y + 10.0F, 36.0F, 44.0F, true);
        if (handle.hovered() || dragged) {
            ui.cursor(CursorTypes.RESIZE_NS);
        }

        if (handle.pressedNow() && this.dragging < 0L) {
            this.dragging = q.id();
            this.dragGrab = ui.input.pressY() - y;
        }

        if (dragged) {
            ui.input.ownDrag(AiKit.part("handle", q.id()));
        }

        AiIcon.DRAG.draw(c, x + 589.0F, y + 23.0F, 18.0F, AiLook.faint());
    }

    private String queuedDetail(JobSpec job) {
        if (job instanceof JobSpec.GoTo g) {
            return switch (g.precision()) {
                case EXACT -> AiWords.t("ai.queue.exact", "The exact block");
                case NEAR -> AiWords.t("ai.queue.within", "Within {0} blocks", Math.max(1, g.radius()));
                case COLUMN -> AiWords.t("ai.queue.column", "The column, any height");
            };
        }

        if (job instanceof JobSpec.Stash s && s.items().isEmpty() && !s.take()) {
            return AiWords.t("ai.queue.stash_keeps", "Keeps tools, food and torches");
        }

        if (job instanceof JobSpec.Explore e && e.limit() > 0) {
            return AiWords.t("ai.queue.explore_until", "Until {0} blocks walked", AiWords.num(e.limit()));
        }

        if (job instanceof JobSpec.Mine m && m.facing() != null) {
            return AiWords.mineHow(m) + " · " + AiWords.t("ai.queue.facing", "facing {0}", m.facing().getName());
        }

        return AiWords.jobDetail(job);
    }

    // ------------------------------------------------------------------------------------------------ history

    private void history(Ui6Context ui, JelloAi ai, float x, float y) {
        AiKit.sect(ui, AiWords.t("ai.queue.history", "History · this world"), x + 692.0F, y + 28.0F);
        String[] filters = {AiWords.t("ai.queue.all", "All"), AiWords.outcome(JobRecord.Outcome.DONE),
                AiWords.outcome(JobRecord.Outcome.STOPPED), AiWords.outcome(JobRecord.Outcome.FAILED)};
        float fw = AiKit.segWidth(ui, filters, 14.0F);
        this.filter = AiKit.seg(ui, "filter", x + W - 30.0F - fw, y + 20.0F, filters, this.filter);

        List<JobRecord> rows = new ArrayList<>();
        for (JobRecord r : ai.history()) {
            if (this.filter == 0 || r.outcome().ordinal() == this.filter - 1) {
                rows.add(r);
            }
        }

        float top = y + 66.0F;
        float height = H - 66.0F - 70.0F;
        if (rows.isEmpty()) {
            ui.textMiddle(AiLook.ui(), ai.history().isEmpty() ? AiWords.t("ai.queue.no_history", "No jobs in this world yet.")
                    : AiWords.t("ai.queue.no_match", "No jobs like that."), x + 694.0F, top + 30.0F, 15.0F, AiLook.muted());
        } else {
            Ui6Scroll scroll = Ui6Scroll.of(ui, "history");
            float off = scroll.begin(ui, "history", x + 678.0F, top, 900.0F, height, rows.size() * 66.0F);
            for (int i = 0; i < rows.size(); i++) {
                float ry = top + i * 66.0F - off;
                if (ry + 62.0F < top || ry > top + height) {
                    continue;
                }

                this.historyRow(ui, ai, rows.get(i), x + 682.0F, ry);
            }

            scroll.end(ui);
        }

        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.queue.keeps", "Jello keeps the last 100 jobs per world. Click one to see its route on the Atlas."),
                x + 692.0F, y + H - 52.0F, 13.0F, AiLook.muted());
    }

    private void historyRow(Ui6Context ui, JelloAi ai, JobRecord r, float x, float y) {
        Object id = AiKit.part("record", r.id());
        Ui6Input.State st = AiKit.row(ui, id, x, y, 888.0F, 62.0F, false, true);
        AiKit.textFit(ui, AiLook.ui(), AiWords.when(r.startedAtMs()), x + 12.0F, y + 23.4F, 13.0F, AiLook.muted(), 84.0F);
        AiKit.item(ui, AiWords.jobIcon(r.spec()), x + 112.0F, y + 16.0F, 30.0F);
        AiKit.textFit(ui, AiLook.ui(), this.historyTitle(r), x + 156.0F, y + 12.4F, 16.0F, AiLook.ink(), 330.0F);
        AiKit.textFit(ui, AiLook.ui(), this.historyDetail(r), x + 156.0F, y + 33.4F, 13.0F, AiLook.muted(), 330.0F);
        boolean safety = r.outcome() == JobRecord.Outcome.DONE && r.safetyStops() > 0;
        AiKit.chip(ui, safety ? AiWords.t("ai.hub.safety_stop", "Safety stop") : AiWords.outcome(r.outcome()),
                safety ? Chip.WA : AiWords.outcomeChip(r.outcome()), false, x + 500.0F, y + 19.0F, 24.0F, 12.0F);
        ui.textMiddle(AiLook.ui(), AiWords.clock(r.durationMs()), x + 634.0F, y + 31.0F, 14.0F, AiLook.muted());
        String again = AiWords.t("ai.hub.run_again", "Run again");
        float aw = AiKit.buttonWidth(ui, Btn.GHOST, again, AiIcon.RETRY, true);
        boolean ran = AiKit.button(ui, AiKit.part("again", r.id()), x + 888.0F - 12.0F - aw, y + 15.0F, Btn.GHOST, again, AiIcon.RETRY,
                true, true);
        if (ran) {
            AiActions.handle(() -> ai.runAgain(r.id()), r.spec());
        } else if (st.clicked()) {
            BlockPos at = !r.route().isEmpty() ? r.route().getLast() : goal(r.spec());
            if (r.dimension() != null && r.route().size() > 1) {
                AtlasEntry.way(r.dimension(), r.route());
            } else if (at != null) {
                AtlasEntry.show(r.dimension(), at.getX() + 0.5, at.getZ() + 0.5);
            }
        }
    }

    private String historyTitle(JobRecord r) {
        if (r.spec() instanceof JobSpec.GoTo g && r.outcome() == JobRecord.Outcome.DONE) {
            return AiWords.t("ai.queue.went", "Went to {0}", g.label());
        }

        return AiWords.jobName(r.spec());
    }

    private String historyDetail(JobRecord r) {
        if (r.reason() != null && !r.reason().isEmpty()) {
            return r.reason();
        }

        return switch (r.spec()) {
            case JobSpec.GoTo g -> AiWords.distance(r.walked());
            case JobSpec.Mine m -> {
                String how = r.dimension() != null && !r.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                        ? AiWords.dimension(r.dimension()) : AiWords.pattern(m.pattern());
                yield r.mining() != null && r.mining().wanted() > 0
                        ? how + " · " + AiWords.t("ai.queue.n_of", "{0} of {1}", r.mining().gained(), r.mining().wanted()) : how;
            }
            case JobSpec.Area a -> AiWords.t("ai.area.blocks", "{0} blocks", AiWords.num(a.volume()));
            default -> AiWords.jobDetail(r.spec());
        };
    }

    private static @Nullable BlockPos goal(JobSpec spec) {
        return switch (spec) {
            case JobSpec.GoTo g -> g.pos();
            case JobSpec.Area a -> a.corner1();
            case JobSpec.Fill f -> f.corner1();
            case JobSpec.Stash s -> s.place().pos();
            case JobSpec.Fly f -> f.pos();
            default -> null;
        };
    }
}
