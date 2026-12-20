package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.build.BuildRun;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The chat's last words, the cost line under them and the text box never touch, however much is above. */
class BuildRoomTest {
    private static final float NEAR = 0.01F;

    @Test
    void everythingFitsWithEveryBubbleAndEveryNumberOfLines() {
        for (int bubble = 1; bubble <= 3; bubble++) {
            for (int rows = 1; rows <= 2; rows++) {
                for (int seconds = 0; seconds <= BuildRoom.secondLines(bubble, rows); seconds++) {
                    String at = bubble + " bubble lines, " + rows + " rows, " + seconds + " second lines";
                    BuildRoom.Places p = places(bubble, rows, seconds);
                    float words = rows * BuildRoom.ROW_H;
                    float cost = p.costMid(words);
                    assertTrue(p.endTop() >= p.stepEnd() + 10.0F - NEAR, at + ": the words are under the last step");
                    assertTrue(cost - BuildRoom.COST_HALF >= p.endTop() + words + 8.0F - NEAR, at + ": the cost is under the words");
                    assertTrue(cost + BuildRoom.COST_HALF <= BuildRoom.BOX_TOP - 8.0F, at + ": the cost is above the text box");
                }
            }
        }
    }

    @Test
    void aSecondRowMakesItsRoomWithoutAJump() {
        for (int bubble = 1; bubble <= 3; bubble++) {
            float head = BuildRoom.headTop(bubble);
            float steps = BuildRoom.STEP_H * BuildRoom.STEPS + BuildRoom.DETAIL_LINE * BuildRoom.secondLines(bubble, 2);
            float before = BuildRoom.places(head, steps, 1.0F).endTop();
            for (float rows = 1.0F; rows <= 2.0F; rows += 0.05F) {
                float top = BuildRoom.places(head, steps, rows).endTop();
                assertTrue(top <= before + NEAR && before - top < 2.0F, bubble + " bubble lines at " + rows + " rows");
                before = top;
            }
        }
    }

    @Test
    void aShortNameStaysWhereItWas() {
        BuildRoom.Places p = places(2, 1, 0);
        assertEquals(0.0F, p.raise());
        assertEquals(0.0F, p.squeeze());
        assertEquals(636.0F, p.endTop(), NEAR);
        assertEquals(672.8F, p.costMid(BuildRoom.ROW_H), NEAR);
    }

    @Test
    void mostStepsKeepTheirSecondLine() {
        assertEquals(4, BuildRoom.secondLines(1, 1));
        assertEquals(4, BuildRoom.secondLines(2, 1));
        assertEquals(3, BuildRoom.secondLines(3, 1));
        assertEquals(3, BuildRoom.secondLines(2, 2));
        assertEquals(2, BuildRoom.secondLines(3, 2));
        assertEquals(BuildRoom.STEPS, BuildRun.Step.values().length);
    }

    private static BuildRoom.Places places(int bubble, int rows, int seconds) {
        return BuildRoom.places(BuildRoom.headTop(bubble),
                BuildRoom.STEP_H * BuildRoom.STEPS + BuildRoom.DETAIL_LINE * seconds, rows);
    }
}
