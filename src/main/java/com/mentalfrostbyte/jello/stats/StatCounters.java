package com.mentalfrostbyte.jello.stats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One span's counters (a session, a day on one server, or all time on one server). Plain fields so Gson writes them
 * as they are; {@link #add} sums spans for the Today and All time views across servers.
 */
public final class StatCounters {
    /** Deaths kept per span, newest first. */
    public static final int MAX_DEATHS = 20;

    public long activeMs;
    public long afkMs;
    /** Metres. Walked and sprinted count on the ground plane; flown, boat and elytra in 3D. */
    public double walked;
    public double sprinted;
    public double flown;
    public double boated;
    public double elytra;
    /** Block id ("minecraft:stone") to times mined. */
    public Map<String, Integer> mined = new HashMap<>();
    public int placed;
    public int mobKills;
    public int playerKills;
    public int deaths;
    public int totems;
    /** Health points (2 per heart). */
    public double dealt;
    public double taken;
    public long xp;
    public long pickedUp;
    /** Metres moved while Baritone (or the guide) drove. */
    public double pathed;
    public int jobs;
    public int chains;
    public List<Death> deathList = new ArrayList<>();

    /** A death: the server's message without your name, where, and when. */
    public static final class Death {
        public String cause;
        public int x;
        public int y;
        public int z;
        /** Dimension id, "minecraft:overworld". */
        public String dim;
        public long at;
        /** The server or world it happened on (its stats key). */
        public String server;

        public Death() {
        }

        public Death(String cause, int x, int y, int z, String dim, long at, String server) {
            this.cause = cause;
            this.x = x;
            this.y = y;
            this.z = z;
            this.dim = dim;
            this.at = at;
            this.server = server;
        }
    }

    public long playMs() {
        return this.activeMs + this.afkMs;
    }

    public double distance() {
        return this.walked + this.sprinted + this.flown + this.boated + this.elytra;
    }

    public long minedTotal() {
        long total = 0;
        for (int count : this.mined.values()) {
            total += count;
        }
        return total;
    }

    public int kills() {
        return this.mobKills + this.playerKills;
    }

    /** Nothing worth showing yet (a new world, or just reset). */
    public boolean isEmpty() {
        return this.playMs() < 1000L && this.distance() < 1.0 && this.mined.isEmpty() && this.placed == 0 && this.deaths == 0
                && this.kills() == 0 && this.pickedUp == 0;
    }

    public void addDeath(Death death) {
        this.deathList.add(0, death);
        while (this.deathList.size() > MAX_DEATHS) {
            this.deathList.remove(this.deathList.size() - 1);
        }
    }

    /** Adds {@code other} into this one (deaths merged newest first). */
    public StatCounters add(StatCounters other) {
        this.activeMs += other.activeMs;
        this.afkMs += other.afkMs;
        this.walked += other.walked;
        this.sprinted += other.sprinted;
        this.flown += other.flown;
        this.boated += other.boated;
        this.elytra += other.elytra;
        other.mined.forEach((block, count) -> this.mined.merge(block, count, Integer::sum));
        this.placed += other.placed;
        this.mobKills += other.mobKills;
        this.playerKills += other.playerKills;
        this.deaths += other.deaths;
        this.totems += other.totems;
        this.dealt += other.dealt;
        this.taken += other.taken;
        this.xp += other.xp;
        this.pickedUp += other.pickedUp;
        this.pathed += other.pathed;
        this.jobs += other.jobs;
        this.chains += other.chains;
        this.deathList.addAll(other.deathList);
        this.deathList.sort((a, b) -> Long.compare(b.at, a.at));
        while (this.deathList.size() > MAX_DEATHS) {
            this.deathList.remove(this.deathList.size() - 1);
        }
        return this;
    }

    /** Gson leaves fields missing from an older file null. */
    void repair() {
        if (this.mined == null) {
            this.mined = new HashMap<>();
        }
        if (this.deathList == null) {
            this.deathList = new ArrayList<>();
        }
    }
}
