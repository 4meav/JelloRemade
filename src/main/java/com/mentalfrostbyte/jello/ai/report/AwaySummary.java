package com.mentalfrostbyte.jello.ai.report;

import com.mentalfrostbyte.jello.ai.api.AiStatus;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * "While you were away": every job that ran since the player last moved.
 *
 * @param fromMs     when they last moved
 * @param toMs       when they moved again, or {@link Long#MAX_VALUE} when they haven't
 * @param jobs       newest first
 * @param workedMs   time the jobs ran, together
 * @param gained     items gained, by item id, most first
 * @param toolsWorn  tools used up, by item id
 * @param modelCalls how often a model was asked
 * @param dollars    what that cost
 * @param costKnown  false when a service gave no prices
 */
public record AwaySummary(long fromMs, long toMs, List<JobReport> jobs, int done, int running, int notDone, long workedMs,
                          double walked, Map<String, Integer> gained, int deaths, int stops, Map<String, Integer> toolsWorn,
                          int modelCalls, double dollars, boolean costKnown) {

    static AwaySummary of(AwayClock.Window window, List<JobReport> all) {
        List<JobReport> jobs = window.of(all);
        int done = 0;
        int running = 0;
        long worked = 0;
        double walked = 0;
        int deaths = 0;
        int stops = 0;
        int calls = 0;
        double dollars = 0;
        boolean known = true;
        Map<String, Integer> gained = new LinkedHashMap<>();
        Map<String, Integer> worn = new LinkedHashMap<>();
        for (JobReport r : jobs) {
            done += r.end() == JobReport.End.DONE ? 1 : 0;
            running += r.running() ? 1 : 0;
            worked += r.record().durationMs();
            walked += r.record().walked();
            deaths += r.deaths().size();
            stops += r.stops().size();
            r.gained().forEach((item, n) -> gained.merge(item, n, Integer::sum));
            r.toolsWorn().forEach((item, n) -> worn.merge(item, n, Integer::sum));
            AiStatus.Planner planner = r.planner();
            if (planner != null) {
                calls += planner.calls();
                dollars += planner.dollars();
                known &= planner.costKnown();
            }
        }
        Map<String, Integer> sorted = new LinkedHashMap<>();
        gained.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()))
                .forEach(e -> sorted.put(e.getKey(), e.getValue()));
        return new AwaySummary(window.fromMs(), window.toMs(), jobs, done, running, jobs.size() - done - running, worked, walked, sorted,
                deaths, stops, worn, calls, dollars, known);
    }
}
