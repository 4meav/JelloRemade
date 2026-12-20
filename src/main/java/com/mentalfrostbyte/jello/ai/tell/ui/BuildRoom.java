package com.mentalfrostbyte.jello.ai.tell.ui;

/**
 * The room in Build a module's chat, from the request's bubble down to the text box: the steps, Jello AI's last words on
 * one or two rows, and the cost line under them never touch each other or the box. When it gets tight the conversation
 * moves up, as far as the bubble can under the heading; past that the steps close up a little; past that the later steps
 * keep to one line. The type keeps its size. Everything is measured from the card's top. Pure.
 */
final class BuildRoom {
    /** A step's height with a one-line detail, and what a detail's second line adds. */
    static final float STEP_H = 48.0F;
    static final float DETAIL_LINE = 18.0F;
    static final int STEPS = 7;
    /** The text box starts here. */
    static final float BOX_TOP = 694.0F;
    /** One row of the last words. */
    static final float ROW_H = 21.0F;
    /** Half the cost line's height, from its middle. */
    static final float COST_HALF = 7.8F;
    private static final float BUBBLE_TOP = 136.0F;
    /** From "Jello AI" down to the first step. */
    private static final float HEAD_H = 66.0F;
    private static final float MAX_LIFT = 24.0F;
    private static final float MAX_SQUEEZE = 8.0F;
    /** From the last step down to the last words, and from those down to the cost line. */
    private static final float GAP = 10.0F;
    private static final float COST_GAP = 8.0F;
    /** Where the last words start at the lowest: on one row, and on two with the cost line 8 px above the text box. */
    private static final float LAST_ONE = 636.0F;
    private static final float LAST_TWO = BOX_TOP - 8.4F - 2.0F * COST_HALF - COST_GAP - 2.0F * ROW_H;

    private BuildRoom() {
    }

    /** Where "Jello AI" goes under a bubble of {@code lines} lines, before anything moves up. */
    static float headTop(int lines) {
        return Math.max(BUBBLE_TOP + bubbleHeight(lines) + 18.0F, 224.0F);
    }

    static float bubbleHeight(int lines) {
        return lines * 23.0F + 24.0F;
    }

    /** How many steps may show a second line so the last words, on {@code rows} rows, still find their place. */
    static int secondLines(int bubbleLines, int rows) {
        float free = MAX_LIFT + MAX_SQUEEZE * STEPS - over(headTop(bubbleLines), STEP_H * STEPS, rows);
        return Math.max(0, (int) (free / DETAIL_LINE));
    }

    private static float over(float headTop, float steps, float rows) {
        return headTop + HEAD_H + steps + GAP - last(rows);
    }

    /** Where the last words start at the lowest; {@code rows} goes from 1 to 2 as a second row makes room for itself. */
    private static float last(float rows) {
        return LAST_ONE + (LAST_TWO - LAST_ONE) * (rows - 1.0F);
    }

    /**
     * One frame's places.
     *
     * @param raise   how far the conversation is up
     * @param squeeze how much shorter every step is
     * @param stepTop where the first step starts
     * @param stepEnd where the last one ends
     * @param endTop  where the last words start
     */
    record Places(float raise, float squeeze, float stepTop, float stepEnd, float endTop) {
        /** The middle of the cost line under last words {@code wordsHeight} high. */
        float costMid(float wordsHeight) {
            return this.endTop + Math.max(wordsHeight, ROW_H) + COST_GAP + COST_HALF;
        }
    }

    /** The places with steps {@code steps} high together and last words on {@code rows} rows. */
    static Places places(float headTop, float steps, float rows) {
        float over = over(headTop, steps, rows);
        float raise = Math.min(Math.max(0.0F, over), MAX_LIFT);
        float squeeze = Math.min(MAX_SQUEEZE, Math.max(0.0F, over - raise) / STEPS);
        float stepTop = headTop - raise + HEAD_H;
        float stepEnd = stepTop + steps - squeeze * STEPS;
        return new Places(raise, squeeze, stepTop, stepEnd, Math.max(stepEnd + GAP, Math.min(stepEnd + 14.0F, last(rows))));
    }
}
