package com.mentalfrostbyte.jello.ai.report;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * What one Jello AI job did (CR-B5-AI-REPORT): kept on disk by {@link ReportStore}, read by {@code .ai report} and the
 * report screen. Immutable.
 *
 * @param id        the report's own id, also its folder's name; it stays the same between starts of the game
 * @param record    what was asked, how it ended, when, the distance ({@link JobRecord#walked()}). While {@code end} is
 *                  {@link End#RUNNING} its end is the last time the report was written
 * @param end       how it ended, finer than the record's outcome
 * @param steps     time spent per step, in the order they first began: a goal's steps, a farm's or a build's stages,
 *                  else working, planning, paused and waiting for an answer
 * @param gained    items gained, by item id, most first
 * @param deaths    each death
 * @param stops     safety stops and times it was stuck, and what solved each
 * @param toolsWorn tools used up, by item id: broken, or down to the uses Jello AI keeps
 * @param log       a goal's log, oldest first; empty for other jobs
 * @param planner   the model that planned it and what that cost, or null
 * @param pictures  oldest first
 */
public record JobReport(String id, JobRecord record, End end, List<StepTime> steps, Map<String, Integer> gained,
                        List<Death> deaths, List<Stop> stops, Map<String, Integer> toolsWorn, List<AiStatus.GoalLog> log,
                        AiStatus.@Nullable Planner planner, List<Picture> pictures) {

    public JobReport {
        java.util.Objects.requireNonNull(id);
        java.util.Objects.requireNonNull(record);
        java.util.Objects.requireNonNull(end);
        steps = List.copyOf(steps);
        gained = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(gained));
        deaths = List.copyOf(deaths);
        stops = List.copyOf(stops);
        toolsWorn = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(toolsWorn));
        log = List.copyOf(log);
        pictures = List.copyOf(pictures);
    }

    public enum End {
        RUNNING,
        /** Did what was asked. */
        DONE,
        /** The player, or another job, ended it. */
        STOPPED,
        /** Gave up; the record's reason says why. */
        FAILED,
        /** The player died and the job doesn't go on after that. */
        DIED,
        /** The game was closed, or crashed, while it ran. */
        GAME_CLOSED,
        /** The connection to the server was lost. */
        LOST_CONNECTION
    }

    /** {@code label} is in the language Jello had then. */
    public record StepTime(String label, long ms) {
    }

    /** @param at where, or null when unknown */
    public record Death(long atMs, @Nullable String dimension, @Nullable BlockPos at) {
    }

    /**
     * @param reason   why it stopped, or null when it was stuck ({@code text} says on what)
     * @param text     one line
     * @param solved   what ended the stop
     * @param answer   the choice that ended it, for {@link Solved#ANSWERED}
     * @param byPlayer the player gave the answer, not Jello AI itself
     * @param tookMs   how long it waited
     */
    public record Stop(long atMs, AiStatus.SafetyStop.@Nullable Reason reason, @Nullable BlockPos at, String text,
                       Solved solved, @Nullable AiChoice answer, boolean byPlayer, long tookMs) {
        public enum Solved {
            /** Still waiting. */
            OPEN,
            ANSWERED,
            /** A goal worked its steps out again. */
            NEW_PLAN,
            /** The job ended there. */
            ENDED,
            DIED
        }
    }

    /** @param people another player was near, so the picture may show them or their name */
    public record Picture(long atMs, Moment moment, boolean people, Path file) {
        public enum Moment {
            START, FIRST_ITEM, DEATH, STOP, END
        }
    }

    public boolean running() {
        return this.end == End.RUNNING;
    }

    public long startedAtMs() {
        return this.record.startedAtMs();
    }

    public long endedAtMs() {
        return this.record.endedAtMs();
    }

    JobReport with(JobRecord record, End end) {
        return new JobReport(this.id, record, end, this.steps, this.gained, this.deaths, this.stops, this.toolsWorn, this.log,
                this.planner, this.pictures);
    }

    JobReport withPictures(List<Picture> pictures) {
        return new JobReport(this.id, this.record, this.end, this.steps, this.gained, this.deaths, this.stops, this.toolsWorn,
                this.log, this.planner, pictures);
    }
}
