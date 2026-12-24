package com.mentalfrostbyte.jello.ai.report;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** {@code .ai report}, {@code list}, {@code away}, {@code delete <n>|all}, {@code discord test|off}. */
public final class ReportCommand {
    private static final long SURE_MS = 30_000;
    private static final int LIST = 15;

    /** What {@code list} showed, by id: {@code delete 3} means that one, also when a job ended since. */
    private static List<String> listed = List.of();
    private static long askedAll;

    private ReportCommand() {
    }

    /** What can follow {@code .ai report <done>}. */
    public static List<String> complete(List<String> done) {
        return switch (String.join(" ", done).toLowerCase(Locale.ROOT)) {
            case "" -> List.of("list", "away", "delete", "discord");
            case "delete" -> List.of("all");
            case "discord" -> List.of("test", "off");
            default -> List.of();
        };
    }

    public static void run(@Nullable String arg, Consumer<String> say) {
        AiReports reports = AiReports.get();
        if (reports != null) {
            run(reports, arg, say, System.currentTimeMillis());
        }
    }

    static void run(AiReports reports, @Nullable String arg, Consumer<String> say, long now) {
        String[] words = arg == null ? new String[]{""} : arg.strip().toLowerCase(Locale.ROOT).split("\\s+");
        boolean sure = now - askedAll < SURE_MS;
        askedAll = 0;
        String second = words.length > 1 ? words[1] : "";
        switch (words.length > 2 ? "?" : words[0]) {
            case "" -> {
                JobReport last = reports.last();
                if (last == null) {
                    say.accept(none());
                } else {
                    ReportWords.report(last).forEach(say);
                }
            }
            case "list" -> list(reports, say);
            case "away" -> {
                AwaySummary away = reports.away();
                if (away == null) {
                    say.accept(JelloText.t("ai.report.away.none", "Jello AI had no job here while you were away."));
                } else {
                    ReportWords.away(away, now).forEach(say);
                }
            }
            case "delete" -> {
                if (second.equals("all")) {
                    if (sure) {
                        reports.deleteAll();
                        listed = List.of();
                        say.accept(JelloText.t("ai.report.deletedAll", "Deleted this world's reports and their pictures."));
                    } else {
                        askedAll = now;
                        say.accept(JelloText.t("ai.report.sure", "This deletes all of this world's reports and pictures for good. Say .ai report delete all once more within 30 seconds to do it."));
                    }
                } else {
                    delete(reports, second, say);
                }
            }
            case "discord" -> discord(reports, second, say);
            default -> say.accept(form());
        }
    }

    private static String none() {
        return JelloText.t("ai.report.none", "No reports in this world yet.");
    }

    private static String form() {
        return JelloText.t("ai.report.form", "Say report, report list, report away, report delete with a number or all, or report discord with test or off");
    }

    private static void list(AiReports reports, Consumer<String> say) {
        List<JobReport> all = reports.reports();
        listed = all.stream().map(JobReport::id).toList();
        if (all.isEmpty()) {
            say.accept(none());
        }
        for (int i = 0; i < Math.min(LIST, all.size()); i++) {
            say.accept(ReportWords.row(i + 1, all.get(i)));
        }
        if (all.size() > LIST) {
            say.accept(JelloText.t("ai.report.more", "and {0} older", all.size() - LIST));
        }
    }

    private static void delete(AiReports reports, String number, Consumer<String> say) {
        List<String> from = listed.isEmpty() ? reports.reports().stream().map(JobReport::id).toList() : listed;
        int n = number.matches("\\d{1,4}") ? Integer.parseInt(number) : 0;
        if (n < 1 || n > from.size()) {
            say.accept(JelloText.t("ai.report.delete.which", "Which one? Say .ai report list, then .ai report delete and its number, or all"));
            return;
        }
        // The list that was shown keeps its numbers, so the next delete means what the player sees.
        say.accept(reports.delete(from.get(n - 1)) ? JelloText.t("ai.report.deleted", "Deleted report {0} and its pictures.", n)
                : JelloText.t("ai.report.delete.no", "Report {0} is gone already, or its job still runs.", n));
    }

    private static void discord(AiReports reports, String what, Consumer<String> say) {
        switch (what) {
            case "test" -> reports.testDiscord(say);
            case "off" -> {
                reports.settings().set(ReportSettings.Switch.DISCORD, false);
                say.accept(JelloText.t("ai.report.discord.offNow", "No more messages to Discord."));
            }
            case "" -> say.accept(reports.settings().on(ReportSettings.Switch.DISCORD)
                    ? JelloText.t("ai.report.discord.on", "Messages to Discord are on.")
                    : JelloText.t("ai.report.discord.off", "Messages to Discord are off."));
            // Maybe the address itself: it isn't said back, and it isn't taken from chat.
            default -> say.accept(JelloText.t("ai.report.discord.form", "Say report discord test or report discord off. The webhook's address goes in Jello AI's settings, never in chat."));
        }
    }
}
