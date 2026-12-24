package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.report.AwaySummary;
import com.mentalfrostbyte.jello.ai.report.JobReport;
import com.mentalfrostbyte.jello.ai.report.ReportWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What the Reports screen and the menu's "While you were away" card say about reports. */
public final class AiReportWords {
    /** A goal's own line and the watcher's are about the same thing when they are this close. */
    private static final long SAME_MS = 5_000;
    private static final long WORTH_SAYING_MS = 60_000;

    private AiReportWords() {
    }

    enum Tone {
        PLAIN, GOOD, BAD, WARN
    }

    /** A line of "What happened"; {@code right}: how long that took, or "". */
    record Line(long atMs, AiIcon icon, Tone tone, String text, String right) {
    }

    /** What the job was to bring. {@code wanted} 0: as much as it finds. */
    record Target(String item, long got, long wanted) {
        boolean missed() {
            return this.wanted > 0 && this.got < this.wanted;
        }
    }

    /** "128 diamonds" for one job that brought what it was for, its name for another one, "3 jobs, 2 done" for more. */
    public static String awayTitle(AwaySummary a) {
        if (a.jobs().size() > 1) {
            return JelloText.t("ai.away.jobs", "{0} jobs, {1} done", a.jobs().size(), a.done());
        }
        JobReport r = a.jobs().getFirst();
        Target t = target(r);
        if (t == null || t.got() == 0) {
            return AiWords.jobName(r.record().spec());
        }
        String name = AiWords.lowerName(AiKit.itemName(t.item()));
        return AiWords.num(t.got()) + " " + (t.got() == 1 ? name : AiWords.plural(name));
    }

    /** "5 h 12 min · 1 death · 7 stops solved"; one job that didn't get done says so first. */
    public static String awaySub(AwaySummary a) {
        List<String> out = new ArrayList<>();
        if (a.jobs().size() == 1 && a.jobs().getFirst().end() != JobReport.End.DONE) {
            out.add(ReportWords.end(a.jobs().getFirst().end()));
        }
        out.add(ReportWords.time(a.workedMs()));
        if (a.deaths() > 0) {
            out.add(a.deaths() == 1 ? JelloText.t("ai.away.death", "1 death") : JelloText.t("ai.away.deaths", "{0} deaths", a.deaths()));
        }
        int solved = a.jobs().stream().mapToInt(AiReportWords::solvedAlone).sum();
        if (solved > 0) {
            out.add(solved == 1 ? JelloText.t("ai.away.solved_one", "1 stop solved") : JelloText.t("ai.away.solved", "{0} stops solved", solved));
        }
        return String.join(" · ", out);
    }

    /** What the card shows: what was brought most of, or the newest job's own picture. */
    public static String awayIcon(AwaySummary a) {
        return a.jobs().size() > 1 && !a.gained().isEmpty() ? a.gained().keySet().iterator().next() : AiWords.jobIcon(a.jobs().getFirst().record().spec());
    }

    static @Nullable Target target(JobReport r) {
        return switch (r.record().spec()) {
            case JobSpec.Goal g when !g.item().isEmpty() -> new Target(g.item(), r.gained().getOrDefault(g.item(), 0), g.count());
            case JobSpec.Mine m -> {
                String item = AiWords.jobIcon(m);
                AiStatus.Mining mined = r.record().mining();
                yield new Target(item, mined != null ? mined.gained() : r.gained().getOrDefault(item, 0), m.quantity());
            }
            case JobSpec.Trade t when t.buy() -> new Target(t.item(), r.gained().getOrDefault(t.item(), 0), t.count());
            default -> null;
        };
    }

    /** Items gained that weren't asked for, most first. */
    static Map<String, Integer> also(JobReport r) {
        Map<String, Integer> out = new LinkedHashMap<>(r.gained());
        Target target = target(r);
        if (target != null) {
            out.remove(target.item());
        }
        return out;
    }

    /** Stops Jello AI got out of without the player. */
    static int solvedAlone(JobReport r) {
        return (int) r.stops().stream().filter(s -> s.solved() == JobReport.Stop.Solved.NEW_PLAN
                || s.solved() == JobReport.Stop.Solved.ANSWERED && !s.byPlayer()).count();
    }

    /** "planned by Haiku 5.5 for 9 cents", or null. */
    static @Nullable String planned(AiStatus.@Nullable Planner p) {
        if (p == null) {
            return null;
        }
        long cents = Math.round(p.dollars() * 100);
        return !p.costKnown() ? JelloText.t("ai.reports.planned", "planned by {0}", p.model())
                : cents < 1 ? JelloText.t("ai.reports.planned_little", "planned by {0} for less than a cent", p.model())
                : cents == 1 ? JelloText.t("ai.reports.planned_cent", "planned by {0} for 1 cent", p.model())
                : cents < 100 ? JelloText.t("ai.reports.planned_cents", "planned by {0} for {1} cents", p.model(), cents)
                : JelloText.t("ai.reports.planned_dollars", "planned by {0} for ${1}", p.model(), JelloNumbers.decimal(p.dollars(), 2));
    }

    /** The time each step took, the longest first, at most {@code most}: the rest are one line. */
    static List<JobReport.StepTime> times(JobReport r, int most) {
        Map<String, Long> by = new LinkedHashMap<>();
        r.steps().forEach(s -> by.merge(s.label(), s.ms(), Long::sum));
        List<JobReport.StepTime> all = new ArrayList<>();
        by.forEach((label, ms) -> {
            if (ms >= 1000) {
                all.add(new JobReport.StepTime(label, ms));
            }
        });
        all.sort(Comparator.comparingLong(JobReport.StepTime::ms).reversed());
        if (all.size() <= most) {
            return all;
        }
        List<JobReport.StepTime> out = new ArrayList<>(all.subList(0, most - 1));
        out.add(new JobReport.StepTime(JelloText.t("ai.reports.rest", "Everything else"),
                all.subList(most - 1, all.size()).stream().mapToLong(JobReport.StepTime::ms).sum()));
        return out;
    }

    /** Oldest first: a goal's log, and of every job its start, first find, deaths, stops and end. {@code item}: the first find's name, or null. */
    static List<Line> happened(JobReport r, @Nullable String item) {
        List<Line> out = new ArrayList<>();
        List<AiStatus.GoalLog> log = r.log();
        for (int i = 0; i < log.size(); i++) {
            AiStatus.GoalLog l = log.get(i);
            long took = 0;
            if (l.kind() == AiStatus.GoalLog.Kind.STEP) {
                for (int j = i + 1; j < log.size() && took == 0; j++) {
                    took = log.get(j).kind() == AiStatus.GoalLog.Kind.STEP ? log.get(j).atMs() - l.atMs() : 0;
                }
            }
            out.add(new Line(l.atMs(), switch (l.kind()) {
                case STEP -> AiIcon.SPARK;
                case NOTE -> AiIcon.BOX;
                case PROBLEM, DEATH -> AiIcon.WARN;
            }, switch (l.kind()) {
                case STEP, NOTE -> Tone.PLAIN;
                case PROBLEM -> Tone.WARN;
                case DEATH -> Tone.BAD;
            }, l.text(), took < WORTH_SAYING_MS ? "" : ReportWords.time(took)));
        }
        if (log.isEmpty()) {
            out.add(new Line(r.startedAtMs(), AiIcon.PLAY, Tone.PLAIN, JelloText.t("ai.reports.started", "Started"), ""));
        }
        for (JobReport.Death d : r.deaths()) {
            if (!said(log, d.atMs(), AiStatus.GoalLog.Kind.DEATH)) {
                out.add(new Line(d.atMs(), AiIcon.WARN, Tone.BAD, d.at() == null ? JelloText.t("ai.reports.died", "You died")
                        : JelloText.t("ai.reports.died_at", "You died at {0}", AiWords.coords(d.at())), ""));
            }
        }
        for (JobReport.Stop s : r.stops()) {
            if (!said(log, s.atMs(), AiStatus.GoalLog.Kind.PROBLEM)) {
                out.add(new Line(s.atMs(), AiIcon.WARN, Tone.WARN, s.text() + ", " + ReportWords.solved(s),
                        s.tookMs() < WORTH_SAYING_MS ? "" : JelloText.t("ai.reports.lost", "{0} lost", ReportWords.time(s.tookMs()))));
            }
        }
        for (JobReport.Picture p : r.pictures()) {
            if (p.moment() == JobReport.Picture.Moment.FIRST_ITEM) {
                out.add(new Line(p.atMs(), AiIcon.CHECK, Tone.GOOD, item == null ? JelloText.t("ai.reports.first_find", "First find")
                        : JelloText.t("ai.reports.first", "First {0}", item), ""));
            }
        }
        if (!r.running() && (log.isEmpty() || r.endedAtMs() - log.getLast().atMs() > SAME_MS)) {
            boolean good = r.end() == JobReport.End.DONE;
            String reason = r.record().reason();
            out.add(new Line(r.endedAtMs(), good ? AiIcon.CHECK : AiIcon.STOP, good ? Tone.GOOD : Tone.WARN, ReportWords.end(r.end())
                    + (reason == null || reason.isEmpty() || r.end() == JobReport.End.DIED ? "" : " · " + reason), ""));
        }
        out.sort(Comparator.comparingLong(Line::atMs));
        return out;
    }

    private static boolean said(List<AiStatus.GoalLog> log, long atMs, AiStatus.GoalLog.Kind kind) {
        return log.stream().anyMatch(l -> l.kind() == kind && Math.abs(l.atMs() - atMs) <= SAME_MS);
    }
}
