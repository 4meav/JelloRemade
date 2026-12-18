package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.build.BuildView;

/**
 * The mb01 board's tweens, as functions of the paced clock: a value goes from {@code from} to {@code to} over
 * {@code seconds} from {@code start}. A start of {@link BuildView#NEVER} keeps it at {@code from}.
 */
final class BuildAnim {
    @FunctionalInterface
    interface Ease {
        float at(float p);
    }

    static final Ease LIN = p -> p;
    static final Ease OUT = p -> 1.0F - (float) Math.pow(1.0F - p, 3);
    static final Ease OUT5 = p -> 1.0F - (float) Math.pow(1.0F - p, 5);
    static final Ease IN = p -> p * p * p;
    static final Ease INOUT = p -> p < 0.5F ? 4.0F * p * p * p : 1.0F - (float) Math.pow(-2.0F * p + 2.0F, 3) / 2.0F;
    static final Ease SPRING = p -> p >= 1.0F ? 1.0F : 1.0F - (float) (Math.exp(-6.5 * p) * Math.cos(8.5 * p));

    private BuildAnim() {
    }

    /** 0 before {@code start}, 1 after {@code seconds} past it. */
    static float progress(long now, long start, float seconds) {
        if (start == BuildView.NEVER || now < start) {
            return 0.0F;
        }
        if (seconds <= 0.0F) {
            return 1.0F;
        }
        return Math.min(1.0F, (now - start) / 1000.0F / seconds);
    }

    static float tween(long now, long start, float seconds, float from, float to, Ease ease) {
        return from + (to - from) * ease.at(progress(now, start, seconds));
    }

    /** Fades in from {@code in}, out from {@code out} (either may be {@link BuildView#NEVER}). */
    static float fade(long now, long in, float inSeconds, long out, float outSeconds) {
        return progress(now, in, inSeconds) * (1.0F - INOUT.at(progress(now, out, outSeconds)));
    }

    static boolean after(long now, long at) {
        return at != BuildView.NEVER && now >= at;
    }

    /** {@code at} plus {@code seconds}, staying {@link BuildView#NEVER}. */
    static long plus(long at, float seconds) {
        return at == BuildView.NEVER ? BuildView.NEVER : at + Math.round(seconds * 1000.0F);
    }

    static long min(long a, long b) {
        return Math.min(a, b);
    }
}
