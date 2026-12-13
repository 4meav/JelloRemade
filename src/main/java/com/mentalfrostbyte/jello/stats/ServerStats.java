package com.mentalfrostbyte.jello.stats;

import java.util.Map;
import java.util.TreeMap;

/**
 * One server's or singleplayer world's stats file ({@code sigma5/stats/<key>.json}): all time, today, and a short
 * per-day history (play time, blocks mined, metres) for the sparklines.
 */
public final class ServerStats {
    /** Days of history kept for the sparklines. */
    public static final int HISTORY_DAYS = 30;

    /** "server/play.example.net" or "local/New World". */
    public String key;
    /** What the dashboard shows: the address, or the world name. */
    public String name;
    public long lastSeen;
    public StatCounters all = new StatCounters();
    /** ISO date ("2026-12-13") of {@link #today}. */
    public String day;
    public StatCounters today = new StatCounters();
    /** ISO date to {play ms, blocks mined, metres}. Includes today. */
    public Map<String, double[]> days = new TreeMap<>();

    public ServerStats() {
    }

    ServerStats(String key, String name) {
        this.key = key;
        this.name = name;
    }

    /** Starts a new day when the date moved on (today's counters restart; history keeps the summary). */
    void roll(String date) {
        if (!date.equals(this.day)) {
            this.day = date;
            this.today = new StatCounters();
        }
    }

    /** Writes today's summary into the history and trims it. */
    void summarize() {
        if (this.day == null) {
            return;
        }
        this.days.put(this.day, new double[]{this.today.playMs(), this.today.minedTotal(), this.today.distance()});
        while (this.days.size() > HISTORY_DAYS && this.days instanceof TreeMap<String, double[]> tree) {
            tree.pollFirstEntry();
        }
    }

    void repair() {
        if (this.all == null) {
            this.all = new StatCounters();
        }
        if (this.today == null) {
            this.today = new StatCounters();
        }
        if (this.days == null) {
            this.days = new TreeMap<>();
        } else if (!(this.days instanceof TreeMap)) {
            this.days = new TreeMap<>(this.days);
        }
        this.all.repair();
        this.today.repair();
    }
}
