package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.ai.report.AiReports;
import com.mentalfrostbyte.jello.ai.report.JobReport;
import com.mentalfrostbyte.jello.ai.report.ReportWords;
import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Reports: what each job in this world did, with its pictures, what happened and where the time went. */
public final class AiReportsScreen extends AiScreen {
    private static final float X = 160.0F;
    private static final float Y = 196.0F;
    private static final float W = 1600.0F;
    private static final float H = 724.0F;
    private static final int PICTURES = 3;
    private static final int ALSO = 6;
    private static final int TIMES = 7;

    private @Nullable String selected;
    private final AiReportPictures pictures = new AiReportPictures();
    private int firstPicture;

    private List<JobReport> reports = List.of();
    private @Nullable JobReport shown;
    private List<AiReportWords.Line> happened = List.of();
    private List<JobReport.StepTime> times = List.of();
    private Map<String, Integer> also = Map.of();
    private long readAt;
    private long readChanges = -1L;

    /** @param report the one to open on, or null for the newest */
    public AiReportsScreen(@Nullable Screen parent, @Nullable String report) {
        super("Reports", parent);
        this.selected = report;
    }

    @Override
    protected boolean alwaysSix() {
        return true;
    }

    @Override
    public void removed() {
        this.pictures.release();
        super.removed();
    }

    private void read() {
        AiReports all = AiReports.get();
        long now = System.currentTimeMillis();
        long changes = all == null ? 0L : all.changes();
        if (changes == this.readChanges && now - this.readAt < 1000L) {
            return;
        }

        this.readChanges = changes;
        this.readAt = now;
        this.reports = all == null ? List.of() : all.reports();
        JobReport old = this.shown;
        this.shown = this.reports.stream().filter(r -> r.id().equals(this.selected)).findFirst().orElse(this.reports.isEmpty() ? null : this.reports.getFirst());
        JobReport r = this.shown;
        if (old != null && (r == null || !r.id().equals(old.id()))) {
            this.pictures.release();
            this.firstPicture = 0;
        }

        if (r != null) {
            this.selected = r.id();
            AiReportWords.Target target = AiReportWords.target(r);
            this.happened = AiReportWords.happened(r, target == null ? null : AiWords.lowerName(AiKit.itemName(target.item())));
            this.times = AiReportWords.times(r, TIMES);
            this.also = AiReportWords.also(r);
        }
    }

    private void select(String id) {
        this.selected = id;
        this.readChanges = -1L;
        this.read();
    }

    // ------------------------------------------------------------------------------------------------ the header

    /** The title and the card, with "Queue and history" and "Reports" on the right; true when the other one was clicked. */
    static boolean header(Ui6Context ui, float x, float y, float w, float h, boolean reports) {
        AiKit.frame(ui, AiWords.t("ai.set.section", "Jello AI"), null, x, y, w, h);
        if (AiKit.paged()) {
            return false; // the Jello Hub has a tab for each
        }

        String[] names = {AiWords.t("ai.queue.title", "Queue and history"), AiWords.t("ai.reports.title", "Reports")};
        float right = x + w;
        float middle = y - 46.0F;
        boolean clicked = false;
        for (int i = 1; i >= 0; i--) {
            boolean on = reports == (i == 1);
            Ui6Font font = on ? AiLook.medium() : AiLook.light();
            float nw = ui.textWidth(font, names[i], 20.0F);
            boolean hover = false;
            if (!on) {
                Ui6Input.State st = ui.input.widget(AiKit.part("switch", i), right - nw - 5.0F, middle - 18.0F, nw + 10.0F, 36.0F, true);
                clicked |= st.clicked();
                hover = st.hovered();
                if (hover) {
                    ui.cursor(CursorTypes.POINTING_HAND);
                }
            }

            ui.textMiddle(font, names[i], right - nw, middle, 20.0F, on || hover ? 0xFFFFFFFF : AiLook.onWorld(0.78F));
            right -= nw + 10.0F;
        }

        return clicked;
    }

    @Override
    public HubPage hubPage() {
        return HubPage.REPORTS;
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        this.read();
        float x = this.ox + X;
        float y = this.oy + Y;
        if (header(ui, x, y, W, H, true)) {
            this.open(new AiQueueScreen(this.parent));
            return;
        }

        JobReport r = this.shown;
        if (!this.inHub()) {
            AiKit.h2(ui, AiWords.t("ai.reports.title", "Reports"), x + 24.0F, y + 26.0F, Ui6Canvas.Align.LEFT);
        }

        if (r == null) {
            float cx = x + W * 0.5F;
            ui.canvas().circle(cx, y + 290.0F, 44.0F, AiLook.accentSoft());
            AiIcon.CLOCK.draw(ui.canvas(), cx - 18.0F, y + 272.0F, 36.0F, AiLook.accent());
            AiKit.h2(ui, AiWords.t("ai.reports.none", "No reports yet"), cx, y + 354.0F, Ui6Canvas.Align.CENTER);
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.reports.none_sub", "When a job has run in this world, what it did, its pictures and where the time went are kept here."),
                    cx, y + 398.0F, 14.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
            return;
        }

        this.list(ui, x, y);
        AiKit.divV(ui, x + 360.0F, y + 24.0F, H - 48.0F);
        this.middle(ui, r, x + 388.0F, y);
        AiKit.divV(ui, x + 1262.0F, y + 24.0F, H - 48.0F - 72.0F);
        this.right(ui, r, x + 1292.0F, y);
        this.buttons(ui, r, x + W - 30.0F, y + H - 72.0F);
    }

    // ------------------------------------------------------------------------------------------------ the list

    private void list(Ui6Context ui, float x, float y) {
        float top = y + 72.0F;
        float height = H - 72.0F - 24.0F;
        Ui6Scroll scroll = Ui6Scroll.of(ui, "reports");
        float off = scroll.begin(ui, "reports", x + 10.0F, top, 344.0F, height, this.reports.size() * 66.0F - 4.0F);
        String clicked = null;
        for (int i = 0; i < this.reports.size(); i++) {
            float ry = top + i * 66.0F - off;
            if (ry + 62.0F < top || ry > top + height) {
                continue;
            }

            JobReport r = this.reports.get(i);
            if (AiKit.row(ui, AiKit.part("report", r.id()), x + 14.0F, ry, 332.0F, 62.0F, r.id().equals(this.selected), true).clicked()) {
                clicked = r.id();
            }

            AiReportWords.Target target = AiReportWords.target(r);
            boolean partly = target != null && target.got() > 0 && target.missed() && (r.end() == JobReport.End.DONE || r.end() == JobReport.End.FAILED);
            String chip = partly ? AiWords.t("ai.queue.n_of", "{0} of {1}", AiWords.num(target.got()), AiWords.num(target.wanted()))
                    : r.end() == JobReport.End.GAME_CLOSED ? AiWords.t("ai.reports.closed", "Game closed")
                    : r.end() == JobReport.End.LOST_CONNECTION ? AiWords.t("ai.reports.lost_connection", "Disconnected") : ReportWords.end(r.end());
            float cw = AiKit.chipWidth(ui, chip, false, 13.0F);
            AiKit.chip(ui, chip, partly ? Chip.WA : switch (r.end()) {
                case DONE -> Chip.OK;
                case RUNNING -> Chip.AC;
                case FAILED, DIED -> Chip.BAD;
                default -> Chip.NEU;
            }, false, x + 334.0F - cw, ry + 18.0F);
            AiKit.textFit(ui, AiLook.ui(), AiWords.jobName(r.record().spec()), x + 26.0F, ry + 13.0F, 16.0F, AiLook.ink(), 296.0F - cw);
            AiKit.textFit(ui, AiLook.ui(), AiWords.when(r.startedAtMs()) + " · " + ReportWords.time(r.record().durationMs()), x + 26.0F, ry + 34.0F, 12.5F,
                    AiLook.muted(), 296.0F - cw);
        }

        scroll.end(ui);
        if (clicked != null) {
            this.select(clicked);
        }
    }

    // ------------------------------------------------------------------------------------------------ the report

    private void middle(Ui6Context ui, JobReport r, float x, float y) {
        AiKit.item(ui, AiWords.jobIcon(r.record().spec()), x, y + 28.0F, 46.0F);
        String title = AiWords.jobName(r.record().spec());
        AiKit.text(ui, AiLook.medium(), ui.canvas().fit(AiLook.medium(), title, 26.0F, 786.0F), x + 60.0F, y + 28.0F, 26.0F, AiLook.ink());
        String from = ReportWords.clock(r.startedAtMs());
        StringBuilder sub = new StringBuilder(r.running() ? AiWords.t("ai.reports.since", "Since {0}", from)
                : AiWords.t("ai.reports.from_to", "{0} to {1}", from, ReportWords.clock(r.endedAtMs())));
        String planned = AiReportWords.planned(r.planner());
        if (planned != null) {
            sub.append(" · ").append(planned);
        }

        sub.append(" · ").append(AiWords.jobDetail(r.record().spec()));
        AiKit.textFit(ui, AiLook.ui(), sub.toString(), x + 60.0F, y + 60.0F, 14.0F, AiLook.muted(), 786.0F);

        AiReportWords.Target target = AiReportWords.target(r);
        String what;
        String count;
        if (target != null) {
            what = AiWords.plural(AiWords.lowerName(AiKit.itemName(target.item())));
            what = what.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + what.substring(1);
            count = target.wanted() == 0 || r.end() == JobReport.End.DONE && target.missed() && target.got() == 0 ? AiWords.num(target.got())
                    : AiWords.t("ai.queue.n_of", "{0} of {1}", AiWords.num(target.got()), AiWords.num(target.wanted()));
        } else {
            what = AiWords.t("ai.reports.items", "Items");
            count = AiWords.num(r.gained().values().stream().mapToLong(Integer::longValue).sum());
        }

        int alone = AiReportWords.solvedAlone(r);
        this.fact(ui, x, y, 0, what, count);
        this.fact(ui, x, y, 1, AiWords.t("ai.reports.time", "Time"), ReportWords.time(r.record().durationMs()));
        this.fact(ui, x, y, 2, AiWords.t("ai.reports.walked", "Walked"), AiWords.distance(r.record().walked()));
        this.fact(ui, x, y, 3, AiWords.t("ai.reports.deaths", "Deaths"), AiWords.num(r.deaths().size()));
        this.fact(ui, x, y, 4, AiWords.t("ai.reports.alone", "Solved by itself"), alone == 1 ? AiWords.t("ai.reports.stop", "1 stop")
                : AiWords.t("ai.reports.stops", "{0} stops", alone));
        this.fact(ui, x, y, 5, AiWords.t("ai.reports.worn", "Tools worn out"), AiWords.num(r.toolsWorn().values().stream().mapToLong(Integer::longValue).sum()));

        float at = y + 170.0F;
        if (!r.pictures().isEmpty()) {
            this.pictures(ui, r, target, x, at);
            at += 176.0F;
        }

        AiKit.sect(ui, AiWords.t("ai.reports.happened", "What happened"), x, at);
        float top = at + 24.0F;
        float height = (float) Math.floor((y + H - 88.0F - top) / 42.0F) * 42.0F; // whole lines only
        Ui6Scroll scroll = Ui6Scroll.of(ui, "happened");
        float off = scroll.begin(ui, "happened", x - 4.0F, top, 868.0F, height, this.happened.size() * 42.0F);
        for (int i = 0; i < this.happened.size(); i++) {
            float ry = top + i * 42.0F - off + 20.0F;
            if (ry + 20.0F < top || ry - 20.0F > top + height) {
                continue;
            }

            AiReportWords.Line l = this.happened.get(i);
            ui.textMiddle(AiLook.ui(), ReportWords.clock(l.atMs()), x, ry, 14.0F, AiLook.muted());
            l.icon().draw(ui.canvas(), x + 58.0F, ry - 9.0F, 18.0F, switch (l.tone()) {
                case PLAIN -> AiLook.accent();
                case GOOD -> AiLook.successInk();
                case WARN -> AiLook.warnInk();
                case BAD -> AiLook.danger();
            });
            float rw = l.right().isEmpty() ? 0.0F : ui.textMiddle(AiLook.ui(), l.right(), x + 846.0F, ry, 13.5F, AiLook.muted(), Ui6Canvas.Align.RIGHT) + 14.0F;
            ui.textMiddle(AiLook.ui(), ui.canvas().fit(AiLook.ui(), l.text(), 15.5F, 756.0F - rw), x + 90.0F, ry, 15.5F, AiLook.ink());
        }

        scroll.end(ui);
    }

    private void fact(Ui6Context ui, float x, float y, int i, String label, String value) {
        AiKit.textFit(ui, AiLook.ui(), label, x + i * 142.0F, y + 100.0F, 13.0F, AiLook.muted(), 134.0F);
        AiKit.text(ui, AiLook.medium(), ui.canvas().fit(AiLook.medium(), value, 19.0F, 134.0F), x + i * 142.0F, y + 118.0F, 19.0F, AiLook.ink());
    }

    private void pictures(Ui6Context ui, JobReport r, AiReportWords.@Nullable Target target, float x, float y) {
        int n = r.pictures().size();
        this.firstPicture = Math.max(0, Math.min(this.firstPicture, n - PICTURES));
        Ui6Canvas c = ui.canvas();
        for (int i = 0; i < Math.min(PICTURES, n); i++) {
            JobReport.Picture p = r.pictures().get(this.firstPicture + i);
            float px = x + i * 286.0F;
            Optional<Ui6Texture> texture = this.pictures.get(p.file());
            if (texture != null && texture.isPresent()) {
                c.image(texture.get(), px, y, 274.0F, 156.0F, 14.0F, Ui6Canvas.Fit.COVER, 0xFFFFFFFF);
            } else {
                c.roundRect(px, y, 274.0F, 156.0F, 14.0F, AiLook.field());
                if (texture != null) {
                    ui.textMiddle(AiLook.ui(), AiWords.t("ai.reports.picture_gone", "The picture is gone"), px + 137.0F, y + 78.0F, 13.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
                }
            }

            String label = ReportWords.clock(p.atMs()) + " · " + switch (p.moment()) {
                case START -> AiWords.t("ai.reports.pic_start", "Start");
                case FIRST_ITEM -> target == null ? AiWords.t("ai.reports.first_find", "First find")
                        : AiWords.t("ai.reports.first", "First {0}", AiWords.lowerName(AiKit.itemName(target.item())));
                case DEATH -> AiWords.t("ai.reports.pic_died", "Died");
                case STOP -> AiWords.t("ai.hub.safety_stop", "Safety stop");
                case END -> AiWords.t("ai.reports.pic_end", "The end");
            };
            label = c.fit(AiLook.ui(), label, 12.5F, 236.0F);
            c.roundRect(px + 10.0F, y + 126.0F, ui.textWidth(AiLook.ui(), label, 12.5F) + 18.0F, 21.0F, 8.0F, 0x80000000);
            ui.textMiddle(AiLook.ui(), label, px + 19.0F, y + 136.5F, 12.5F, 0xFFFFFFFF);
        }

        if (this.firstPicture > 0 && arrow(ui, "earlier", x + 14.0F, y + 62.0F, true)) {
            this.firstPicture--;
        }

        if (this.firstPicture < n - PICTURES && arrow(ui, "later", x + 846.0F - 46.0F, y + 62.0F, false)) {
            this.firstPicture++;
        }
    }

    /** More pictures than fit: a round button over the row's edge. */
    private static boolean arrow(Ui6Context ui, String id, float x, float y, boolean left) {
        Ui6Input.State st = ui.input.widget(id, x, y, 32.0F, 32.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        Ui6Canvas c = ui.canvas();
        c.circle(x + 16.0F, y + 16.0F, 16.0F, st.hovered() ? 0xB3000000 : 0x80000000);
        float tip = left ? -3.5F : 3.5F;
        c.polyline(new float[]{x + 16.0F - tip, y + 9.0F, x + 16.0F + tip, y + 16.0F, x + 16.0F - tip, y + 23.0F}, 2.0F, 0.0F, 0.0F, 0xFFFFFFFF);
        return st.clicked();
    }

    // ------------------------------------------------------------------------------------------------ the right side

    private void right(Ui6Context ui, JobReport r, float x, float y) {
        AiKit.sect(ui, AiReportWords.target(r) == null ? AiWords.t("ai.reports.brought", "Brought back") : AiWords.t("ai.reports.also", "Also brought back"), x, y + 34.0F);
        if (this.also.isEmpty()) {
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.reports.nothing", "Nothing"), x, y + 64.0F, 14.0F, AiLook.muted());
        }

        int i = 0;
        for (Map.Entry<String, Integer> e : this.also.entrySet()) {
            float tx = x + i % 3 * 94.0F;
            float ty = y + 60.0F + i / 3 * 96.0F;
            AiKit.tile(ui, tx, ty, 84.0F, 86.0F);
            if (i == ALSO - 1 && this.also.size() > ALSO) {
                ui.textMiddle(AiLook.ui(), "+" + (this.also.size() - ALSO + 1), tx + 42.0F, ty + 35.0F, 18.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
                ui.textMiddle(AiLook.ui(), AiWords.t("ai.reports.more", "more kinds"), tx + 42.0F, ty + 58.0F, 12.5F, AiLook.muted(), Ui6Canvas.Align.CENTER);
                break;
            }

            AiKit.item(ui, e.getKey(), tx + 26.0F, ty + 16.0F, 32.0F);
            ui.textMiddle(AiLook.ui(), AiWords.num(e.getValue()), tx + 42.0F, ty + 62.0F, 14.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
            if (++i == ALSO) {
                break;
            }
        }

        if (this.times.isEmpty()) {
            return;
        }

        AiKit.sect(ui, AiWords.t("ai.reports.times", "Where the time went"), x, y + 268.0F);
        long all = Math.max(1L, this.times.stream().mapToLong(JobReport.StepTime::ms).sum());
        for (int t = 0; t < this.times.size(); t++) {
            JobReport.StepTime s = this.times.get(t);
            float ty = y + 294.0F + t * 48.0F;
            float tw = AiKit.text(ui, AiLook.ui(), ReportWords.time(s.ms()), x + 278.0F, ty, 14.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
            AiKit.textFit(ui, AiLook.ui(), s.label(), x, ty, 14.0F, AiLook.ink(), 266.0F - tw);
            AiKit.bar(ui, x, ty + 23.0F, 278.0F, s.ms() / (float) all);
        }
    }

    private void buttons(Ui6Context ui, JobReport r, float right, float y) {
        String again = AiWords.t("ai.hub.run_again", "Run again");
        float x = right - AiKit.buttonWidth(ui, Btn.PRI, again, AiIcon.PLAY, false);
        if (AiKit.button(ui, "again", x, y, Btn.PRI, again, AiIcon.PLAY, false, !r.running())) {
            boolean queue = shift();
            if (AiActions.run(r.record().spec(), queue) && !queue) {
                this.minecraft.gui.setScreen(null);
            }

            return;
        }

        List<BlockPos> way = r.record().route();
        if (r.record().dimension() != null && way.size() > 1) {
            String show = AiWords.t("ai.reports.way", "Show the way on the Atlas");
            x -= 10.0F + AiKit.buttonWidth(ui, Btn.SEC, show, AiIcon.MAP, false);
            if (AiKit.button(ui, "way", x, y, Btn.SEC, show, AiIcon.MAP, false, true)) {
                AtlasEntry.way(r.record().dimension(), way);
                return;
            }
        }

        String delete = AiWords.t("ai.reports.delete", "Delete");
        x -= 10.0F + AiKit.buttonWidth(ui, Btn.DAN, delete, null, false);
        if (AiKit.button(ui, "delete", x, y, Btn.DAN, delete, null, false, !r.running())) {
            this.showDialog(new Delete(r));
        }
    }

    /** "Delete this report?" */
    private static final class Delete implements AiDialog {
        private static final float DW = 460.0F;
        private final JobReport report;

        private Delete(JobReport report) {
            this.report = report;
        }

        @Override
        public void draw(Ui6Context ui, AiScreen host) {
            Ui6Canvas c = ui.canvas();
            c.rect(0.0F, 0.0F, ui.width(), ui.height(), 0x2E000000);
            ui.input.block(this, 0.0F, 0.0F, ui.width(), ui.height());
            ui.input.escapable(this);
            if (ui.input.escaped(this)) {
                host.closeDialog();
                return;
            }

            String name = AiWords.jobName(this.report.record().spec());
            int n = this.report.pictures().size();
            String body = n == 0 ? AiWords.t("ai.reports.delete_body", "“{0}” is taken off this computer. This can’t be undone.", name)
                    : AiWords.t("ai.reports.delete_pictures", "“{0}” and its pictures ({1}) are taken off this computer. This can’t be undone.", name, n);
            float bodyH = AiKit.paraHeight(ui, body, DW - 52.0F, 15.0F, 22.0F, 4, AiLook.light());
            float h = 26.0F + 30.0F + 10.0F + bodyH + 22.0F + 42.0F + 22.0F;
            float x = Math.round((ui.width() - DW) * 0.5F);
            float y = Math.round((ui.height() - h) * 0.5F);
            c.shadow(x, y, DW, h, AiLook.rCard(), AiLook.dialogShadow());
            c.roundRect(x, y, DW, h, AiLook.rCard(), AiLook.card());
            AiKit.h2(ui, AiWords.t("ai.reports.delete_title", "Delete this report?"), x + 26.0F, y + 26.0F, Ui6Canvas.Align.LEFT);
            AiKit.para(ui, body, x + 26.0F, y + 66.0F, DW - 52.0F, 15.0F, 22.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4);
            String delete = AiWords.t("ai.reports.delete", "Delete");
            String cancel = AiWords.t("ai.rules.cancel", "Cancel");
            float by = y + h - 64.0F;
            float bx = x + DW - 26.0F - AiKit.buttonWidth(ui, Btn.DAN, delete, null, false);
            if (AiKit.button(ui, AiKit.part(this, "yes"), bx, by, Btn.DAN, delete, null, false, true)) {
                AiReports all = AiReports.get();
                if (all != null) {
                    all.delete(this.report.id());
                }

                host.closeDialog();
                return;
            }

            bx -= 10.0F + AiKit.buttonWidth(ui, Btn.SEC, cancel, null, false);
            if (AiKit.button(ui, AiKit.part(this, "no"), bx, by, Btn.SEC, cancel, null, false, true)) {
                host.closeDialog();
            }
        }
    }
}
