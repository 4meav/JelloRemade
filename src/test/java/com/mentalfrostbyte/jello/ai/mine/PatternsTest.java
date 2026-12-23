package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.exec.Probe;
import com.mentalfrostbyte.jello.ai.plan.Goal;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.world.Nav;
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

    /** Clears {@code box} the way the job does, standing anywhere it could; returns the blocks in the order dug. */
    private static List<Long> clear(AreaPattern box, Set<Long> world) {
        List<Long> order = new ArrayList<>();
        Probe live = (x, y, z) -> world.contains(p(x, y, z)) ? Nav.entry(Nav.SHAPE_FULL, 0, 1.5f, 0, false, 0) : Nav.AIR;
        java.util.function.LongPredicate todo = q -> box.inside(q) && world.contains(q) && !box.keep(q);
        long feet = p(-2, 20, 2);
        for (long target = box.pick(feet, todo); target != Long.MIN_VALUE; target = box.pick(feet, todo)) {
            long[] batch = {};
            Goal goal = Goals.reach(Pos.x(target), Pos.y(target), Pos.z(target), 4.0);
            for (int dy = -3; dy <= 4 && batch.length == 0; dy++) {
                for (int dx = -4; dx <= 4 && batch.length == 0; dx++) {
                    for (int dz = -4; dz <= 4 && batch.length == 0; dz++) {
                        int x = Pos.x(target) + dx;
                        int y = Pos.y(target) + dy;
                        int z = Pos.z(target) + dz;
                        if (!goal.isAt(x, y, z) || world.contains(p(x, y, z)) || world.contains(p(x, y + 1, z))
                                || !world.contains(p(x, y - 1, z))) {
                            continue;
                        }
                        long[] from = box.batch(x + 0.5, y, y + 1.62, z + 0.5, target, todo, live);
                        long wanted = target;
                        if (java.util.Arrays.stream(from).anyMatch(q -> q == wanted)) {
                            batch = from;
                            feet = p(x, y, z);
                        }
                    }
                }
            }
            assertTrue(batch.length > 0, "nowhere to dig " + Pos.str(target) + " from");
            int lowest = Math.min(Pos.y(feet) - 1, Pos.y(target));
            for (long b : batch) {
                assertTrue(box.inside(b) && !box.keep(b));
                assertTrue(Pos.y(b) >= lowest, "digs a hole beside itself");
                assertFalse(Pos.x(b) == Pos.x(feet) && Pos.z(b) == Pos.z(feet) && Pos.y(b) < Pos.y(feet), "digs its own floor");
                assertTrue(world.remove(b), "digs a block once");
                order.add(b);
            }
        }
        return order;
    }

    private static Set<Long> filled(int x0, int y0, int z0, int x1, int y1, int z1) {
        Set<Long> out = new java.util.HashSet<>();
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    out.add(p(x, y, z));
                }
            }
        }
        return out;
    }

    @Test
    void areaInTheGroundIsClearedFromTheTop() {
        Set<Long> world = filled(-8, 8, -8, 12, 14, 12);
        int ground = world.size();
        AreaPattern area = new AreaPattern(p(0, 10, 0), p(3, 14, 2), p(-3, 15, -3), false, false);
        assertEquals(60, area.count(world::contains));
        assertEquals(0, area.step());
        List<Long> order = clear(area, world);
        assertEquals(60, order.size());
        assertEquals(ground - 60, world.size(), "nothing outside the box");
        assertEquals(14, Pos.y(order.getFirst()));
        assertEquals(10, Pos.y(order.getLast()));
        assertEquals(5, area.steps());
        assertTrue(area.boxes().isEmpty(), "nothing left to show");
    }

    @Test
    void areaCanBeAWallAHollowHouseOrOneBlock() {
        for (int[] box : new int[][] {{0, 10, 0, 7, 13, 0}, {0, 10, 0, 6, 14, 6}, {2, 10, 2, 2, 10, 2}}) {
            Set<Long> world = filled(box[0], box[1], box[2], box[3], box[4], box[5]);
            if (box[5] > 2) {
                world.removeAll(filled(1, 10, 1, 5, 13, 5));
            }
            int n = world.size();
            world.addAll(filled(-8, 8, -8, 14, 9, 14));
            AreaPattern area = new AreaPattern(p(box[0], box[1], box[2]), p(box[3], box[4], box[5]), p(-3, 10, -3), false, false);
            assertEquals(n, clear(area, world).size());
        }
    }

    @Test
    void areaStaircaseIsLeftStanding() {
        AreaPattern area = new AreaPattern(p(0, 10, 0), p(4, 14, 4), p(-2, 15, 2), true, false);
        // Nearest side is x = 0, starting at z = 0: blocks below 14 - t stay at (0, z = t).
        assertTrue(area.keep(p(0, 10, 0)));
        assertTrue(area.keep(p(0, 13, 0)));
        assertFalse(area.keep(p(0, 14, 0)));
        assertTrue(area.keep(p(0, 12, 1)));
        assertFalse(area.keep(p(0, 13, 1)));
        assertFalse(area.keep(p(1, 10, 0)));
        assertFalse(area.keep(p(0, 10, 5)));
        Set<Long> world = filled(-8, 8, -8, 12, 14, 12);
        assertEquals(125 - 10, clear(area, world).size(), "4 + 3 + 2 + 1 stay");
        assertTrue(world.contains(p(0, 13, 0)));
    }

    @Test
    void areaColumnsOrderDoesOneSliceTopToBottom() {
        AreaPattern area = new AreaPattern(p(0, 10, 0), p(5, 13, 1), p(0, 14, 0), false, true);
        List<Long> order = clear(area, filled(-8, 8, -8, 12, 13, 12));
        assertEquals(48, order.size());
        for (int i = 0; i < 48; i++) {
            assertEquals(i < 24 ? 0 : 1, Pos.z(order.get(i)), "slice of block " + i);
        }
        assertEquals(2, area.steps());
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
