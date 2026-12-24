package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import org.jspecify.annotations.Nullable;

/** What Jello does with the box on the Area screen: the five tiles at its top, and the mouse wheel's round in the world. */
public enum AiAreaMode {
    CLEAR(null),
    FILL(JobSpec.Fill.Shape.FILL),
    WALLS(JobSpec.Fill.Shape.WALLS),
    SHELL(JobSpec.Fill.Shape.SHELL),
    REPLACE(JobSpec.Fill.Shape.REPLACE);

    /** What it builds; null for clearing. */
    public final JobSpec.Fill.@Nullable Shape shape;

    AiAreaMode(JobSpec.Fill.@Nullable Shape shape) {
        this.shape = shape;
    }

    public static AiAreaMode of(JobSpec.Fill.Shape shape) {
        return values()[shape.ordinal() + 1];
    }

    /** The next one, or the one before for -1, going round. */
    public AiAreaMode turn(int by) {
        return values()[Math.floorMod(this.ordinal() + by, values().length)];
    }

    /** Walls with an inside that can be cleared. */
    public boolean hollow() {
        return this == WALLS || this == SHELL;
    }

    public String title() {
        return switch (this) {
            case CLEAR -> AiWords.t("ai.area.mode.clear", "Clear");
            case FILL -> AiWords.t("ai.area.mode.fill", "Fill");
            case WALLS -> AiWords.t("ai.area.mode.walls", "Walls");
            case SHELL -> AiWords.t("ai.area.mode.shell", "Shell");
            case REPLACE -> AiWords.t("ai.area.mode.replace", "Replace");
        };
    }
}
