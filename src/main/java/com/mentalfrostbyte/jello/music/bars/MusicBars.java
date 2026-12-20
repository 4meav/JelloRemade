package com.mentalfrostbyte.jello.music.bars;

import java.util.List;

/** The music bars' arithmetic: what they follow, how fast, and how tall a level stands. Drawn by {@code MusicManager}. */
public final class MusicBars {
    public static final int COUNT = 114;

    /** What the bars follow. */
    public enum Source {
        NONE,
        /** The song Jello Music plays: its own decoded sound. */
        JELLO_MUSIC,
        /** Whatever the computer plays ({@link ComputerSound}). */
        COMPUTER
    }

    private MusicBars() {
    }

    /** Jello Music's own sound while it plays; else the computer's, when that is switched on and the bars show. */
    public static Source source(boolean jelloMusicPlaying, boolean barsShown, boolean computerSound) {
        if (jelloMusicPlaying) {
            return Source.JELLO_MUSIC;
        }
        return barsShown && computerSound ? Source.COMPUTER : Source.NONE;
    }

    /**
     * Moves the levels towards the newest ones, about a third of the way per 1/60 s: bars jump up with the sound and
     * fade out with it.
     *
     * @param sixtieths how many 60ths of a second the last frame took
     */
    public static void follow(List<Double> levels, double[] newest, float sixtieths) {
        if (levels.isEmpty()) {
            for (double v : newest) {
                if (levels.size() < 1024) {
                    levels.add(v);
                }
            }
        }

        for (int i = 0; i < Math.min(newest.length, levels.size()); i++) {
            double difference = levels.get(i) - newest[i];
            boolean broken = !(levels.get(i) < Double.MAX_VALUE);
            levels.set(i, Math.min(2.256E7, Math.max(0.0, levels.get(i) - difference * (double) Math.min(0.335F * sixtieths, 1.0F))));
            if (broken) {
                levels.set(i, 0.0);
            }
        }
    }

    /** A bar's height in pixels on a window {@code ratio} times 1080 high; 0 or less: no bar. */
    public static float height(double level, float ratio) {
        return ((float) (Math.sqrt(level) / 12.0) - 5.0F) * ratio;
    }

    /** True when at least one bar has a height. */
    public static boolean anyShown(List<Double> levels) {
        for (int i = 0; i < Math.min(COUNT, levels.size()); i++) {
            if (height(levels.get(i), 1.0F) > 0.0F) {
                return true;
            }
        }
        return false;
    }
}
