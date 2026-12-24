package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobRecord;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** This world's finished jobs, most recent first, at most {@link #MAX}; kept on disk with their reports (CR-B5-AI-REPORT). */
final class JobHistory {
    static final int MAX = 100;

    private final List<JobRecord> records = new ArrayList<>();
    private List<JobRecord> snapshot = List.of();

    void add(JobRecord record) {
        this.records.add(0, record);
        while (this.records.size() > MAX) {
            this.records.remove(this.records.size() - 1);
        }
        this.snapshot = List.copyOf(this.records);
    }

    /** Puts jobs from before this start behind the ones already here, {@code older} most recent first. */
    void addOlder(List<JobRecord> older) {
        this.records.addAll(older.subList(0, Math.clamp(MAX - this.records.size(), 0, older.size())));
        this.snapshot = List.copyOf(this.records);
    }

    @Nullable JobRecord find(long id) {
        for (JobRecord record : this.records) {
            if (record.id() == id) {
                return record;
            }
        }
        return null;
    }

    void clear() {
        this.records.clear();
        this.snapshot = List.of();
    }

    List<JobRecord> list() {
        return this.snapshot;
    }
}
