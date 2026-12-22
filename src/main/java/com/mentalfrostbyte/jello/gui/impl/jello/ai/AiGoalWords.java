package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/** What screens say about a goal (CR-B5-AI-GOAL, boards G1 and G2). */
public final class AiGoalWords {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private AiGoalWords() {
    }

    /** A queue row's second line: "Into “Base chest” · then log off". */
    public static String how(JobSpec.Goal goal) {
        String into = goal.chest() != null ? t("ai.goal.into", "Into “{0}”", goal.chest().name())
                : t("ai.goal.inBag", "Kept in the bag");
        return into + " · " + whenDone(goal.away().whenDone());
    }

    /** "then log off", "then go home", "then stay". */
    public static String whenDone(JobSpec.Away.WhenDone done) {
        return switch (done) {
            case LOG_OFF -> t("ai.goal.then.logOff", "then log off");
            case GO_HOME -> t("ai.goal.then.goHome", "then go home");
            case STAY -> t("ai.goal.then.stay", "then stay");
        };
    }

    /** The "When it's done" value: "Log off". */
    public static String whenDoneValue(JobSpec.Away.WhenDone done) {
        return switch (done) {
            case LOG_OFF -> t("ai.goal.done.logOff", "Log off");
            case GO_HOME -> t("ai.goal.done.goHome", "Go home");
            case STAY -> t("ai.goal.done.stay", "Stay where it is");
        };
    }

    /** "23:40" for a log line. */
    public static String clock(long ms) {
        return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(CLOCK);
    }

    /** "61 of 128 diamonds". */
    public static String progress(AiStatus.GoalRun run) {
        return t("ai.goal.progress", "{0} of {1}", run.have(), run.wanted());
    }

    /** "About 6 to 9 hours", "About 40 to 70 minutes". */
    public static String estimate(int lowMinutes, int highMinutes) {
        if (highMinutes >= 90) {
            long low = Math.max(1, Math.round(lowMinutes / 60.0));
            long high = Math.max(low, Math.round(highMinutes / 60.0));
            return low == high ? t("ai.goal.aboutHours1", "About {0} hours", low)
                    : t("ai.goal.aboutHours", "About {0} to {1} hours", low, high);
        }
        int low = Math.max(1, lowMinutes);
        int high = Math.max(low, highMinutes);
        return low == high ? t("ai.goal.aboutMinutes1", "About {0} minutes", low)
                : t("ai.goal.aboutMinutes", "About {0} to {1} minutes", low, high);
    }
}
