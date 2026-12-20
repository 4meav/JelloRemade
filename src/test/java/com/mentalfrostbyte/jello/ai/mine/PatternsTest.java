package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PatternsTest {

    private static long p(int x, int y, int z) {
        return Pos.pack(x, y, z);
    }

    @Test
    void stripDigsOneByTwoAndFillsTheFloor() {
        TunnelPattern strip = TunnelPattern.strip(p(0, 10, 0), 1, 0);
        DigLeg leg = strip.next();
        assertNotNull(leg);
        assertEquals(p(0, 10, 0), leg.stand());
        assertEquals(TunnelPattern.LEG, leg.steps().size());
        PathStep first = leg.steps().get(0);
        assertEquals(p(1, 10, 0), first.to());
        assertArrayEquals(new long[] {p(1, 11, 0), p(1, 10, 0)}, first.breaks());
        assertArrayEquals(new long[] {p(1, 9, 0)}, first.places());
        DigLeg second = strip.next();
        assertNotNull(second);
        assertEquals(leg.steps().get(TunnelPattern.LEG - 1).to(), second.stand());
        assertEquals(16, strip.step());
        assertEquals(second, strip.again());
    }

    @Test
    void tunnelClearsTheWholeCrossSectionMiddleFirstTopDown() {
        TunnelPattern tunnel = new TunnelPattern(p(0, 10, 0), 0, 1, 3, 3, true);
        PathStep step = tunnel.next().steps().get(0);
        // Facing +Z: right is -X. Middle column first, each column top-down.
        assertArrayEquals(new long[] {
                p(0, 12, 1), p(0, 11, 1), p(0, 10, 1),
                p(-1, 12, 1), p(-1, 11, 1), p(-1, 10, 1),
                p(1, 12, 1), p(1, 11, 1), p(1, 10, 1)}, step.breaks());
        assertArrayEquals(new long[] {p(0, 9, 1), p(-1, 9, 1), p(1, 9, 1)}, step.places());
        List<DigPattern.Box> boxes = tunnel.boxes();
        assertEquals(1, boxes.size());
        assertEquals(p(-1, 10, 1), boxes.get(0).min());
        assertEquals(p(1, 12, 8), boxes.get(0).max());
    }

    @Test
    void tunnelWithALengthStopsThere() {
        TunnelPattern tunnel = new TunnelPattern(p(0, 10, 0), 1, 0, 1, 2, true, 11);
        assertEquals(11, tunnel.steps());
        assertEquals(TunnelPattern.LEG, tunnel.next().steps().size());
        List<PathStep> rest = tunnel.next().steps();
        assertEquals(3, rest.size());
        assertEquals(p(11, 10, 0), rest.get(2).to());
        assertNull(tunnel.next());
    }

    @Test
    void blockedTunnelTurnsRightThenGivesUp() {
        TunnelPattern strip = TunnelPattern.strip(p(0, 10, 0), 0, 1);
        strip.next();
        strip.blocked(p(0, 10, 3));
        DigLeg leg = strip.next();
        // It turns where it got to, before the blocked block (left as it is).
        assertEquals(p(0, 10, 2), leg.stand());
        // Facing +Z, right is -X.
        assertEquals(p(-1, 10, 2), leg.steps().get(0).to());
        strip.blocked(p(-2, 10, 3));
        strip.blocked(p(-2, 10, 3));
        strip.blocked(p(-2, 10, 3));
        assertNull(strip.next());
    }

    @Test
    void branchGoesDownTheStairsThenBranchesBothWays() {
        BranchPattern branch = new BranchPattern(p(0, 14, 0), 1, 0, 11, 3, 2);
        DigLeg stairs = branch.next();
        assertEquals(3, stairs.steps().size());
        for (PathStep step : stairs.steps()) {
            assertEquals(MoveKind.DESCEND, step.kind());
            assertEquals(3, step.breaks().length);
        }
        assertEquals(p(3, 11, 0), stairs.steps().get(2).to());
        DigLeg main = branch.next();
        assertEquals(3, main.steps().size());
        assertEquals(p(6, 11, 0), main.steps().get(2).to());
        DigLeg left = branch.next();
        assertEquals(1, branch.step());
        // Facing +X: left is -Z.
        assertEquals(p(6, 11, -2), left.steps().get(1).to());
        DigLeg back = branch.next();
        assertEquals(p(6, 11, 0), back.steps().get(1).to());
        assertEquals(0, back.breakCount());
        DigLeg right = branch.next();
        assertEquals(2, branch.step());
        assertEquals(p(6, 11, 2), right.steps().get(1).to());
        branch.next();
        DigLeg mainAgain = branch.next();
        assertEquals(p(7, 11, 0), mainAgain.steps().get(0).to());
    }

    @Test
    void branchClimbsWhenBelowTheLevel() {
        BranchPattern branch = new BranchPattern(p(0, 10, 0), 0, -1, 12, 4, 3);
        DigLeg stairs = branch.next();
        assertEquals(2, stairs.steps().size());
        PathStep up = stairs.steps().get(0);
        assertEquals(MoveKind.ASCEND, up.kind());
        assertEquals(p(0, 11, -1), up.to());
        // Head room over the start, then the block ahead and the one above it; the floor ahead is filled.
        assertArrayEquals(new long[] {p(0, 12, 0), p(0, 12, -1), p(0, 11, -1)}, up.breaks());
        assertArrayEquals(new long[] {p(0, 10, -1)}, up.places());
    }

    @Test
    void blockedMainTunnelTurnsWhereItGotTo() {
        // Eight between branches: planning the first leg already moved the pattern on to the left branch.
        BranchPattern branch = new BranchPattern(p(0, 11, 0), 1, 0, 11, 8, 2);
        DigLeg main = branch.next();
        assertEquals(p(1, 11, 0), main.steps().get(0).to());
        assertEquals(BranchPattern.Phase.LEFT, branch.phase());
        branch.blocked(p(3, 12, 0));
        assertEquals(BranchPattern.Phase.MAIN, branch.phase());
        DigLeg turned = branch.next();
        assertEquals(p(2, 11, 0), turned.stand());
        // Facing +X, right is +Z.
        assertEquals(p(2, 11, 1), turned.steps().get(0).to());
    }

    @Test
    void blockedBranchGoesBackAndTriesTheOtherSide() {
        BranchPattern branch = new BranchPattern(p(0, 11, 0), 1, 0, 11, 2, 12);
        branch.next();
        branch.next();
        assertEquals(BranchPattern.Phase.LEFT, branch.phase());
        branch.blocked(p(2, 11, -1));
        DigLeg home = branch.next();
        assertEquals(p(2, 11, 0), home.stand());
        assertTrue(home.steps().isEmpty());
        DigLeg right = branch.next();
        assertEquals(p(2, 11, 1), right.steps().get(0).to());
    }

    @Test
    void areaCoversEveryBlockTwoLayersAtATimeFromTheTop() {
        AreaPattern area = new AreaPattern(p(0, 10, 0), p(3, 14, 2), p(-3, 15, -3), false, false);
        assertArrayEquals(new int[] {13, 11, 10}, AreaPattern.levels(10, 14));
        LongOpenHashSet cleared = new LongOpenHashSet();
        int lastLevel = Integer.MAX_VALUE;
        long lastEnd = Long.MIN_VALUE;
        double walks = 0;
        for (DigLeg leg = area.next(); leg != null; leg = area.next()) {
            int level = Pos.y(leg.stand());
            assertTrue(level <= lastLevel, "levels go down");
            lastLevel = level;
            // The stand is reached by the job: its body blocks are cleared on the way.
            cleared.add(leg.stand());
            cleared.add(Pos.offset(leg.stand(), 0, 1, 0));
            for (PathStep step : leg.steps()) {
                assertEquals(1, Pos.dist(step.from(), step.to()), 1e-9);
                for (long b : step.breaks()) {
                    assertTrue(area.inside(b));
                    cleared.add(b);
                }
            }
            if (lastEnd != Long.MIN_VALUE) {
                walks += Pos.distXZ(lastEnd, leg.stand());
            }
            lastEnd = leg.steps().isEmpty() ? leg.stand() : leg.steps().get(leg.steps().size() - 1).to();
        }
        for (int x = 0; x <= 3; x++) {
            for (int y = 10; y <= 14; y++) {
                for (int z = 0; z <= 2; z++) {
                    assertTrue(cleared.contains(p(x, y, z)), "cleared " + x + " " + y + " " + z);
                }
            }
        }
        // Rows go back and forth: between legs it only ever walks to the next row or level.
        assertTrue(walks <= 3 * 1.0 * 3 + 2, "walked between rows " + walks);
        assertEquals(3, area.steps());
    }

    @Test
    void areaStaircaseIsLeftStanding() {
        AreaPattern area = new AreaPattern(p(0, 10, 0), p(4, 14, 4), p(-2, 15, 2), true, false);
        // Nearest side is x = 0, starting at z = 0: blocks below 14 - t stay at (0, z = t).
        assertTrue(area.keep(p(0, 10, 0)));
        assertTrue(area.onStair(p(0, 14, 0)), "on the top stair");
        assertTrue(area.onStair(p(0, 13, 1)), "on the next one");
        assertFalse(area.onStair(p(0, 13, 0)), "the stair itself");
        assertFalse(area.onStair(p(1, 14, 0)), "beside the stairs");
        assertTrue(area.keep(p(0, 13, 0)));
        assertFalse(area.keep(p(0, 14, 0)));
        assertTrue(area.keep(p(0, 12, 1)));
        assertFalse(area.keep(p(0, 13, 1)));
        assertFalse(area.keep(p(1, 10, 0)));
        assertFalse(area.keep(p(0, 10, 5)));
        for (DigLeg leg = area.next(); leg != null; leg = area.next()) {
            assertFalse(area.keep(leg.stand()));
            for (PathStep step : leg.steps()) {
                for (long b : step.breaks()) {
                    assertFalse(area.keep(b), "breaks a stair block " + Pos.str(b));
                }
            }
        }
    }

    @Test
    void areaColumnsOrderDoesOneSliceTopToBottom() {
        AreaPattern area = new AreaPattern(p(0, 10, 0), p(5, 13, 1), p(0, 14, 0), false, true);
        List<Integer> sliceLevels = new ArrayList<>();
        int z = Integer.MIN_VALUE;
        for (DigLeg leg = area.next(); leg != null; leg = area.next()) {
            if (z == Integer.MIN_VALUE) {
                z = Pos.z(leg.stand());
            }
            if (Pos.z(leg.stand()) == z) {
                sliceLevels.add(Pos.y(leg.stand()));
            }
        }
        assertEquals(List.of(12, 10), sliceLevels);
    }

    @Test
    void veinsFollowDiagonalsWithinLimits() {
        Set<Long> ore = Set.of(p(1, 0, 0), p(2, 1, 0), p(3, 2, 1), p(9, 9, 9));
        LongArrayList vein = Veins.around(p(0, 0, 0), ore::contains, 10, 4);
        assertEquals(3, vein.size());
        assertEquals(p(1, 0, 0), vein.getLong(0));
        assertEquals(1, Veins.around(p(0, 0, 0), ore::contains, 1, 4).size());
        assertEquals(1, Veins.around(p(0, 0, 0), ore::contains, 10, 1).size());
        LongArrayList exposed = Veins.exposed(new long[] {p(0, 0, 0)}, ore::contains);
        assertEquals(1, exposed.size());
    }

    @Test
    void targetsGoVeinFirstThenNearest() {
        Targets t = new Targets();
        t.scanned(new long[] {p(10, 0, 0), p(3, 0, 0), p(6, 0, 0)});
        assertArrayEquals(new long[] {p(3, 0, 0), p(6, 0, 0)}, t.next(p(0, 0, 0), 2));
        t.vein(p(9, 0, 0));
        assertEquals(p(9, 0, 0), t.next(p(0, 0, 0), 1)[0]);
        t.drop(p(9, 0, 0));
        t.drop(p(3, 0, 0));
        t.scanned(new long[] {p(3, 0, 0), p(6, 0, 0)});
        assertArrayEquals(new long[] {p(6, 0, 0)}, t.next(p(0, 0, 0), 5));
        assertEquals(1, t.size());
    }

    @Test
    void dropsCountWhatTheBlockGives() {
        assertEquals("minecraft:diamond", Drops.drop("minecraft:deepslate_diamond_ore"));
        assertEquals("minecraft:raw_iron", Drops.drop("minecraft:iron_ore"));
        assertEquals("minecraft:obsidian", Drops.drop("minecraft:obsidian"));
        assertEquals("minecraft:ancient_debris", Drops.drop("minecraft:ancient_debris"));
        assertEquals(Set.of("minecraft:diamond", "minecraft:emerald_ore"),
                Drops.counted(List.of("minecraft:diamond_ore", "minecraft:deepslate_diamond_ore", "minecraft:emerald_ore"),
                        List.of("minecraft:emerald_ore")));
        assertEquals("minecraft:coal", Drops.target(List.of("minecraft:coal_ore"), List.of()));
    }
}
