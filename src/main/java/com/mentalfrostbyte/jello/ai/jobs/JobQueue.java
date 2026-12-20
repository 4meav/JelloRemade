package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Origin;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Jobs waiting after the running one (board 11). Client thread; {@link #list()} is an immutable snapshot. */
final class JobQueue {
    private final List<QueuedJob> jobs = new ArrayList<>();
    private List<QueuedJob> snapshot = List.of();

    QueuedJob add(long id, JobSpec spec, Origin origin, long nowMs) {
        QueuedJob job = new QueuedJob(id, spec, nowMs, origin);
        this.jobs.add(job);
        this.changed();
        return job;
    }

    @Nullable QueuedJob poll() {
        if (this.jobs.isEmpty()) {
            return null;
        }
        QueuedJob job = this.jobs.remove(0);
        this.changed();
        return job;
    }

    boolean remove(long id) {
        boolean removed = this.jobs.removeIf(job -> job.id() == id);
        if (removed) {
            this.changed();
        }
        return removed;
    }

    boolean move(long id, int index) {
        for (int i = 0; i < this.jobs.size(); i++) {
            if (this.jobs.get(i).id() == id) {
                QueuedJob job = this.jobs.remove(i);
                this.jobs.add(Math.max(0, Math.min(index, this.jobs.size())), job);
                this.changed();
                return true;
            }
        }
        return false;
    }

    boolean clear() {
        if (this.jobs.isEmpty()) {
            return false;
        }
        this.jobs.clear();
        this.changed();
        return true;
    }

    List<QueuedJob> list() {
        return this.snapshot;
    }

    boolean isEmpty() {
        return this.jobs.isEmpty();
    }

    /** Jobs wait behind a Go to: when it doesn't get there they wait for the player, since they may count on that place. */
    boolean waitsFor(JobSpec spec) {
        return !this.isEmpty() && (spec instanceof JobSpec.GoTo || spec instanceof JobSpec.GoToBlock);
    }

    /** Next job in place of Guide me: the card and the toast have room for three. */
    static List<AiChoice> withNextJob(List<AiChoice> choices) {
        List<AiChoice> out = new ArrayList<>(choices);
        out.remove(AiChoice.GUIDE_ME);
        int stop = out.indexOf(AiChoice.STOP);
        out.add(stop < 0 ? out.size() : stop, AiChoice.NEXT_JOB);
        return List.copyOf(out);
    }

    private void changed() {
        this.snapshot = List.copyOf(this.jobs);
    }
}
