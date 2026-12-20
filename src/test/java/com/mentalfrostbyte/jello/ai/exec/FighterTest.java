package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the fighter swings and when it goes back to the job (CR-B5-AI-MOBS). */
class FighterTest {
    @Test
    void swingsOnlyChargedInReachAndOnThatMob() {
        assertTrue(Fighter.strikes(true, 2.5, 1));
        assertFalse(Fighter.strikes(false, 2.5, 1), "somebody else is under the crosshair");
        assertFalse(Fighter.strikes(true, 3.2, 1), "out of vanilla's reach");
        assertFalse(Fighter.strikes(true, 2.5, 0.6f), "not charged");
    }

    @Test
    void goesBackToTheJob() {
        assertFalse(Fighter.over(100, 0));
        assertTrue(Fighter.over(100, Fighter.AWAY_TICKS + 1), "the mob is gone from reach");
        assertTrue(Fighter.over(Fighter.MAX_TICKS + 1, 0), "a mob nothing hurts");
    }

    @Test
    void takesTheWeaponThatKillsSoonest() {
        // iron sword 6 at 1.6 a second, stone axe 9 at 0.8, fist 1 at 4
        assertTrue(Fighter.killTicks(6, 1.6, 20) < Fighter.killTicks(9, 0.8, 20), "a husk: four quick hits beat three slow ones");
        assertTrue(Fighter.killTicks(9, 0.8, 8) < Fighter.killTicks(6, 1.6, 8), "one hit beats two");
        assertTrue(Fighter.killTicks(6, 1.6, 20) < Fighter.killTicks(1, 4, 20));
        assertTrue(Fighter.killTicks(7, 1.6, 6) < Fighter.killTicks(6, 1.6, 6), "both one hit: the harder one");
    }

    private static Probe floor(java.util.function.IntPredicate solidFrom) {
        int stone = Nav.entry(Nav.SHAPE_FULL, 0, 1.5f, Nav.TOOL_PICKAXE, true, 0);
        return (x, y, z) -> y < 64 && solidFrom.test(x) ? stone : Nav.AIR;
    }

    @Test
    void stepsBackOntoSafeGroundOnly() {
        long feet = Pos.pack(0, 64, 0);
        // the mob is to the east, so straight back is west (yaw 90)
        assertEquals(90, Fighter.step(feet, 90, 0.5, 0.5, floor(x -> true)), 0.01);
        // an edge one block west: along it instead of off it
        float along = Fighter.step(feet, 90, 0.5, 0.5, floor(x -> x >= 0));
        assertTrue(Float.isFinite(along) && Math.abs(Math.sin(Math.toRadians(along))) < 0.01, "got " + along);
        // a wall all around: stands
        int stone = Nav.entry(Nav.SHAPE_FULL, 0, 1.5f, Nav.TOOL_PICKAXE, true, 0);
        assertTrue(Float.isNaN(Fighter.step(feet, 90, 0.5, 0.5, (x, y, z) -> x == 0 && z == 0 && y >= 64 ? Nav.AIR : stone)));
    }
}
