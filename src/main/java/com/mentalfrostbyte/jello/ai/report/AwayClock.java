package com.mentalfrostbyte.jello.ai.report;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * When the player was away: from the last time they moved to when they moved again. A time with no job in it is not
 * remembered, so "while you were away" stays readable after they are back and walking.
 */
final class AwayClock {
    /** On disk: the last move, the last time away (0 and 0 for none), and when the one the player has seen began. */
    record Saved(long lastMoveMs, long fromMs, long toMs, long seenMs) {
        Saved(long lastMoveMs, long fromMs, long toMs) {
            this(lastMoveMs, fromMs, toMs, 0);
        }
    }

    /** @param toMs when they came back; {@link Long#MAX_VALUE} while they are still away */
    record Window(long fromMs, long toMs) {
        /** The job ran in it, at least for a part. */
        boolean covers(JobReport job) {
            return job.startedAtMs() <= this.toMs && (job.running() || job.endedAtMs() > this.fromMs);
        }

        /** A job ended in it: worth telling. */
        private boolean told(List<JobReport> jobs) {
            return jobs.stream().anyMatch(j -> !j.running() && j.endedAtMs() > this.fromMs && j.endedAtMs() <= this.toMs);
        }

        List<JobReport> of(List<JobReport> jobs) {
            return jobs.stream().filter(this::covers).toList();
        }
    }

    private long lastMove;
    private @Nullable Window before;
    private long seen;

    AwayClock(long now) {
        this.lastMove = now;
    }

    AwayClock(Saved saved) {
        this.lastMove = saved.lastMoveMs();
        this.before = saved.toMs() > 0 ? new Window(saved.fromMs(), saved.toMs()) : null;
        this.seen = saved.seenMs();
    }

    /** The player was told of the time away that began at {@code fromMs}. */
    void see(long fromMs) {
        this.seen = fromMs;
    }

    boolean seen(long fromMs) {
        return this.seen == fromMs;
    }

    long lastMove() {
        return this.lastMove;
    }

    /** The player moved: the time away that ends now, when a job ended in it, else null. */
    @Nullable Window moved(long now, List<JobReport> jobs) {
        Window away = new Window(this.lastMove, now);
        this.lastMove = now;
        if (!away.told(jobs)) {
            return null;
        }
        this.before = away;
        return away;
    }

    /** Since the last move when a job ended since, else the last time away, else the job that runs now; or null. */
    @Nullable Window window(List<JobReport> jobs) {
        Window now = new Window(this.lastMove, Long.MAX_VALUE);
        return now.told(jobs) || this.before == null && !now.of(jobs).isEmpty() ? now : this.before;
    }

    Saved saved() {
        return new Saved(this.lastMove, this.before == null ? 0 : this.before.fromMs(), this.before == null ? 0 : this.before.toMs(), this.seen);
    }
}
