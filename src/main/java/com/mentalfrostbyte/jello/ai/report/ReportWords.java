package com.mentalfrostbyte.jello.ai.report;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reports in words, for chat, Discord and the report screen. */
public final class ReportWords {
    private static final int CHAT_STEPS = 6;
    private static final int CHAT_STOPS = 5;
    private static final int CHAT_LOG = 5;

    private ReportWords() {
    }

    /** "Done", "Ended with the game". */
    public static String end(JobReport.End end) {
        return switch (end) {
            case RUNNING -> JelloText.t("ai.report.end.running", "Running");
            case DONE -> AiWords.outcome(JobRecord.Outcome.DONE);
            case STOPPED -> AiWords.outcome(JobRecord.Outcome.STOPPED);
            case FAILED -> AiWords.outcome(JobRecord.Outcome.FAILED);
            case DIED -> JelloText.t("ai.report.end.died", "You died");
            case GAME_CLOSED -> JelloText.t("ai.report.end.closed", "Ended with the game");
            case LOST_CONNECTION -> JelloText.t("ai.report.end.lost", "Lost the connection");
        };
    }

    /** "3 h 12 min", "4 min", "38 s". */
    public static String time(long ms) {
        long s = Math.max(0, ms) / 1000;
        if (s < 60) {
            return JelloText.t("ai.report.time.s", "{0} s", s);
        }
        long m = s / 60;
        return m < 60 ? JelloText.t("ai.report.time.min", "{0} min", m)
                : JelloText.t("ai.report.time.hours", "{0} h {1} min", m / 60, m % 60);
    }

    /** "Took 3 h 12 min, went 2.3 km". */
    static String took(JobReport r) {
        long ms = r.record().durationMs();
        return r.record().walked() < 1 ? JelloText.t("ai.report.took", "Took {0}", time(ms))
                : JelloText.t("ai.report.tookWent", "Took {0}, went {1}", time(ms), AiWords.distance(r.record().walked()));
    }

    /** "32 Diamond, 14 Redstone Dust and 3 more"; "" for none. */
    public static String items(Map<String, Integer> items, int most) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : items.entrySet()) {
            if (out.size() == most) {
                return JelloText.t("ai.report.andMore", "{0} and {1} more", String.join(", ", out), items.size() - most);
            }
            out.add(AiWords.num(e.getValue()) + " " + item(e.getKey()));
        }
        return String.join(", ", out);
    }

    /** An item's name, also with no world to ask (the connection was just lost). */
    static String item(String id) {
        Identifier key = Identifier.tryParse(id);
        return key == null || !BuiltInRegistries.ITEM.containsKey(key) ? id : I18n.get(BuiltInRegistries.ITEM.getValue(key).getDescriptionId());
    }

    /** "Deaths: 1 · Stops: 2 · Worn out: 1 Iron Pickaxe"; "" when all went well. */
    static String trouble(JobReport r) {
        return trouble(r.deaths().size(), r.stops().size(), r.toolsWorn());
    }

    private static String trouble(int deaths, int stops, Map<String, Integer> worn) {
        List<String> out = new ArrayList<>();
        if (deaths > 0) {
            out.add(JelloText.t("ai.report.deaths", "Deaths: {0}", deaths));
        }
        if (stops > 0) {
            out.add(JelloText.t("ai.report.stops", "Stops: {0}", stops));
        }
        if (!worn.isEmpty()) {
            out.add(JelloText.t("ai.report.worn", "Worn out: {0}", items(worn, 3)));
        }
        return String.join(" · ", out);
    }

    /** "Planned by Haiku 5.5: 41 calls, $0.12"; null when no model did. */
    public static @Nullable String cost(AiStatus.@Nullable Planner p) {
        if (p == null) {
            return null;
        }
        return p.costKnown() ? JelloText.t("ai.report.cost", "Planned by {0}: {1} calls, {2}", p.model(), p.calls(), money(p.dollars()))
                : JelloText.t("ai.report.costUnknown", "Planned by {0}: {1} calls, cost not known", p.model(), p.calls());
    }

    private static String money(double dollars) {
        return "$" + String.format(Locale.ROOT, dollars > 0 && dollars < 0.01 ? "%.4f" : "%.2f", dollars);
    }

    /** What ended a stop: "Sealed it and carried on", "worked its steps out again". */
    public static String solved(JobReport.Stop s) {
        return switch (s.solved()) {
            case OPEN -> JelloText.t("ai.report.solved.open", "still waiting");
            case ANSWERED -> {
                String what = s.answer() == null ? "" : AiWords.choice(s.answer(), AiStatus.IDLE);
                yield s.byPlayer() ? JelloText.t("ai.report.solved.you", "you chose “{0}”", what)
                        : JelloText.t("ai.report.solved.self", "Jello AI chose “{0}”", what);
            }
            case NEW_PLAN -> JelloText.t("ai.report.solved.plan", "Jello AI went on another way");
            case ENDED -> JelloText.t("ai.report.solved.ended", "the job ended there");
            case DIED -> JelloText.t("ai.report.solved.died", "you died");
        };
    }

    /** "23:48". */
    public static String clock(long ms) {
        return DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()));
    }

    // ---- chat --------------------------------------------------------------------------------------------------

    /** One job, several lines. */
    static List<String> report(JobReport r) {
        List<String> out = new ArrayList<>();
        out.add(JelloText.t("ai.report.head", "{0}: {1}", AiWords.jobName(r.record().spec()), end(r.end()))
                + (r.record().reason() == null || r.end() == JobReport.End.DIED ? "" : " · " + r.record().reason()));
        out.add(took(r) + " (" + clock(r.startedAtMs()) + (r.running() ? "" : " – " + clock(r.endedAtMs())) + ")");
        String gained = items(r.gained(), 8);
        if (!gained.isEmpty()) {
            out.add(JelloText.t("ai.report.gained", "Got {0}", gained));
        }
        List<String> steps = r.steps().stream().filter(s -> s.ms() >= 1000)
                .sorted(java.util.Comparator.comparingLong(JobReport.StepTime::ms).reversed())
                .limit(CHAT_STEPS).map(s -> s.label() + " " + time(s.ms())).toList();
        if (steps.size() > 1) {
            out.add(JelloText.t("ai.report.steps", "Time: {0}", String.join(", ", steps)));
        }
        for (JobReport.Death d : r.deaths()) {
            out.add(d.at() == null ? JelloText.t("ai.report.death", "{0}: you died", clock(d.atMs()))
                    : JelloText.t("ai.report.deathAt", "{0}: you died at {1}", clock(d.atMs()), AiWords.coords(d.at())));
        }
        List<JobReport.Stop> stops = r.stops();
        for (JobReport.Stop s : stops.subList(Math.max(0, stops.size() - CHAT_STOPS), stops.size())) {
            BlockPos at = s.at();
            out.add(clock(s.atMs()) + ": " + s.text() + (at == null ? "" : " (" + AiWords.coords(at) + ")") + ", " + solved(s));
        }
        if (!r.toolsWorn().isEmpty()) {
            out.add(JelloText.t("ai.report.worn", "Worn out: {0}", items(r.toolsWorn(), 5)));
        }
        List<AiStatus.GoalLog> log = r.log();
        for (AiStatus.GoalLog l : log.subList(Math.max(0, log.size() - CHAT_LOG), log.size())) {
            out.add(clock(l.atMs()) + ": " + l.text());
        }
        String cost = cost(r.planner());
        if (cost != null) {
            out.add(cost);
        }
        if (!r.pictures().isEmpty()) {
            out.add(JelloText.t("ai.report.pictures", "Pictures: {0}, in {1}", r.pictures().size(), folder(r)));
        }
        return out;
    }

    /** "jello/ai/reports/…/20261224-…": from Jello's folder on, without what is above it. */
    private static String folder(JobReport r) {
        java.nio.file.Path folder = r.pictures().get(0).file().toAbsolutePath().getParent();
        int n = folder.getNameCount();
        return folder.subpath(Math.max(0, n - 5), n).toString().replace('\\', '/');
    }

    /** "2. Mine 32 diamonds: Done, 14 min ago, 1 h 4 min". */
    static String row(int number, JobReport r) {
        return number + ". " + JelloText.t("ai.report.row", "{0}: {1}, {2}", AiWords.jobName(r.record().spec()), end(r.end()),
                r.running() ? time(r.record().durationMs()) : AiWords.ago(r.endedAtMs()));
    }

    /** "While you were away (7 h 40 min): 5 jobs, 4 done". */
    static String awayHead(AwaySummary a, long now) {
        String head = JelloText.t("ai.report.away.head", "While you were away ({0}): jobs {1}, done {2}",
                time(Math.min(now, a.toMs()) - a.fromMs()), a.jobs().size(), a.done());
        return a.running() > 0 ? head + ", " + JelloText.t("ai.report.away.running", "running {0}", a.running()) : head;
    }

    static List<String> away(AwaySummary a, long now) {
        List<String> out = new ArrayList<>();
        out.add(awayHead(a, now));
        for (int i = 0; i < Math.min(10, a.jobs().size()); i++) {
            JobReport r = a.jobs().get(i);
            out.add("  " + JelloText.t("ai.report.row", "{0}: {1}, {2}", AiWords.jobName(r.record().spec()), end(r.end()), time(r.record().durationMs())));
        }
        String gained = items(a.gained(), 8);
        if (!gained.isEmpty()) {
            out.add(JelloText.t("ai.report.gained", "Got {0}", gained));
        }
        String trouble = trouble(a.deaths(), a.stops(), a.toolsWorn());
        if (!trouble.isEmpty()) {
            out.add(trouble);
        }
        out.add(JelloText.t("ai.report.away.worked", "Worked {0}, went {1}", time(a.workedMs()), AiWords.distance(a.walked())));
        if (a.modelCalls() > 0) {
            out.add(a.costKnown() ? JelloText.t("ai.report.away.cost", "Model: {0} calls, {1}", a.modelCalls(), money(a.dollars()))
                    : JelloText.t("ai.report.away.costUnknown", "Model: {0} calls, cost not known", a.modelCalls()));
        }
        return out;
    }
}
