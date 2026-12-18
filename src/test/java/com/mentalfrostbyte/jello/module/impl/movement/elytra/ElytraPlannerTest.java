package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The glide maths, the cruise planner, the landing finder and the trip estimate. */
class ElytraPlannerTest {
    /** A view over a height function; columns outside {@code loaded} of the origin are unknown. */
    private static TerrainView view(java.util.function.IntBinaryOperator ground, int loaded) {
        return new TerrainView() {
            @Override
            public int ground(int x, int z) {
                return Math.hypot(x, z) > loaded ? UNKNOWN : ground.applyAsInt(x, z);
            }

            @Override
            public Surface surface(int x, int z) {
                int g = this.ground(x, z);
                return TerrainView.known(g) ? Surface.SOLID : Surface.NONE;
            }
        };
    }

    // ---- GlideModel ----

    private static GlideModel.Motion steady(double pitch) {
        GlideModel.Motion v = new GlideModel.Motion(0.0, 0.0, 1.0);
        for (int i = 0; i < 3000; i++) {
            v = GlideModel.glide(v, 0.0, pitch);
        }
        return v;
    }

    @Test
    void levelGlideMatchesVanilla() {
        GlideModel.Motion v = steady(0.0);
        assertEquals(1.51, v.horizontal(), 0.02);
        assertEquals(-0.149, v.y(), 0.005);
        assertTrue(v.horizontal() / -v.y() > 10.0, "glide ratio");
    }

    @Test
    void landingPitchSinksSafelyAndSlowly() {
        GlideModel.Motion v = steady(FlightPilot.LAND_PITCH);
        assertTrue(-v.y() < GlideModel.SAFE_SINK - 0.15, "sink " + v.y());
        assertTrue(v.horizontal() < 0.4, "forward " + v.horizontal());
        // the flare from a level glide never sinks fast either
        GlideModel.Motion flare = new GlideModel.Motion(0.0, -0.15, 1.51);
        double worst = 0.0;
        for (int i = 0; i < 400; i++) {
            flare = GlideModel.glide(flare, 0.0, FlightPilot.LAND_PITCH);
            worst = Math.min(worst, flare.y());
        }
        assertTrue(-worst < GlideModel.SAFE_SINK, "flare sink " + worst);
    }

    @Test
    void theDropSinksFastThenSettlesWellAboveTheGround() {
        GlideModel.Motion v = steady(FlightPilot.DROP_PITCH);
        assertTrue(-v.y() > 0.6, "drop sink " + v.y());
        assertTrue(v.horizontal() < 0.4, "drop forward " + v.horizontal());
        // easing off to the landing pitch at the pilot's turn rate gets back under a safe sink within half the drop height
        float pitch = FlightPilot.DROP_PITCH;
        double fallen = 0.0;
        while (-v.y() >= GlideModel.SAFE_SINK - 0.15) {
            pitch = Math.min(FlightPilot.LAND_PITCH, pitch + FlightPilot.PITCH_RATE);
            v = GlideModel.glide(v, 0.0, pitch);
            fallen -= v.y();
            assertTrue(fallen < FlightPilot.DROP_HEIGHT / 2.0, "fell " + fallen + " before settling");
        }
    }

    @Test
    void aRocketClimbsAtTheClimbPitch() {
        GlideModel.Motion v = new GlideModel.Motion(0.0, 0.0, 1.0);
        double y = 0.0;
        for (int i = 0; i < 30; i++) {
            v = GlideModel.glide(GlideModel.rocket(v, 0.0, FlightPilot.CLIMB_PITCH), 0.0, FlightPilot.CLIMB_PITCH);
            y += v.y();
        }
        assertTrue(y > 25.0, "climbed " + y);
    }

    @Test
    void yawTowardsMatchesTheLookVector() {
        for (double[] d : new double[][]{{0, 1}, {1, 0}, {-1, 0}, {0, -1}, {3, 4}}) {
            GlideModel.Motion look = GlideModel.look(GlideModel.yawTowards(d[0], d[1]), 0.0);
            double len = Math.hypot(d[0], d[1]);
            assertEquals(d[0] / len, look.x(), 1.0E-6);
            assertEquals(d[1] / len, look.z(), 1.0E-6);
        }
        assertEquals(-160.0F, GlideModel.angleDiff(175.0F, 15.0F), 1.0E-4);
        assertEquals(170.0F, GlideModel.angleDiff(-175.0F, 355.0F - 360.0F), 1.0E-4);
        assertEquals(20.0F, GlideModel.angleDiff(350.0F, 10.0F), 1.0E-4);
    }

    // ---- CruisePlanner ----

    @Test
    void cruisesAboveFlatLand() {
        CruisePlanner.Plan plan = CruisePlanner.plan(view((x, z) -> 64, 1000), 0, 80, 0, 0, 500, 40);
        assertEquals(104, plan.targetY());
        assertFalse(plan.slow());
        assertFalse(plan.hold());
    }

    @Test
    void climbsForAMountainAhead() {
        TerrainView terrain = view((x, z) -> z > 180 && z < 220 && Math.abs(x) < 30 ? 160 : 64, 1000);
        CruisePlanner.Plan plan = CruisePlanner.plan(terrain, 0, 100, 0, 0, 800, 40);
        assertEquals(200, plan.targetY());
        // a mountain behind or off the corridor doesn't count
        CruisePlanner.Plan other = CruisePlanner.plan(terrain, 0, 100, 0, 0, -800, 40);
        assertEquals(104, other.targetY());
    }

    @Test
    void climbsAndSlowsWhenChunksAheadAreMissing() {
        CruisePlanner.Plan slow = CruisePlanner.plan(view((x, z) -> 64, 100), 0, 100, 0, 0, 800, 40);
        assertTrue(slow.slow());
        assertFalse(slow.hold());
        assertEquals(104 + CruisePlanner.UNKNOWN_MARGIN, slow.targetY());
        CruisePlanner.Plan hold = CruisePlanner.plan(view((x, z) -> 64, 40), 0, 100, 0, 0, 800, 40);
        assertTrue(hold.hold());
        // missing chunks past the target don't matter
        CruisePlanner.Plan near = CruisePlanner.plan(view((x, z) -> 64, 100), 0, 100, 0, 0, 50, 40);
        assertFalse(near.slow());
    }

    @Test
    void seesHowSteepTheClimbAheadIs() {
        CruisePlanner.Plan flat = CruisePlanner.plan(view((x, z) -> 64, 1000), 0, 100, 0, 0, 800, 40);
        assertTrue(flat.climbNeeded() < 0.0, "flat " + flat.climbNeeded());
        // a wall 40 ahead, 100 over the player: more than a rocket climb manages
        CruisePlanner.Plan wall = CruisePlanner.plan(view((x, z) -> z >= 40 ? 200 : 64, 1000), 0, 100, 0, 0, 800, 40);
        assertTrue(wall.climbNeeded() > FlightPilot.SPIRAL_SLOPE, "wall " + wall.climbNeeded());
        // the same wall 240 ahead is an ordinary climb
        CruisePlanner.Plan far = CruisePlanner.plan(view((x, z) -> z >= 240 ? 200 : 64, 1000), 0, 100, 0, 0, 800, 40);
        assertTrue(far.climbNeeded() < FlightPilot.SPIRAL_SLOPE, "far wall " + far.climbNeeded());
    }

    @Test
    void voidIsNotGround() {
        CruisePlanner.Plan plan = CruisePlanner.plan(view((x, z) -> z > 50 ? TerrainView.VOID : 60, 1000), 0, 100, 0, 0, 500, 40);
        assertEquals(100, plan.targetY());
        CruisePlanner.Plan all = CruisePlanner.plan(view((x, z) -> TerrainView.VOID, 1000), 0, 90, 0, 0, 500, 40);
        assertEquals(90, all.targetY());
    }

    // ---- LandingFinder ----

    @Test
    void landsOnTheTargetWhenItIsFlat() {
        LandingFinder.Spot spot = LandingFinder.find(view((x, z) -> 64, 1000), 10, 10, 32);
        assertNotNull(spot);
        assertEquals(10, spot.x());
        assertEquals(10, spot.z());
        assertEquals(64, spot.y());
        assertEquals(LandingFinder.OPEN, spot.room());
    }

    @Test
    void pillarsAndStepsAreNoSpot() {
        // a 3x3 pillar 6 high on the target, and a 1-high step running past it at x = 6
        TerrainView terrain = view((x, z) -> Math.abs(x) <= 1 && Math.abs(z) <= 1 ? 70 : x >= 6 ? 65 : 64, 1000);
        LandingFinder.Spot spot = LandingFinder.find(terrain, 0, 0, 32);
        assertNotNull(spot);
        assertEquals(64, spot.y(), "landed on the pillar");
        // no higher column right around the touchdown
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                assertTrue(terrain.ground(spot.x() + dx, spot.z() + dz) <= spot.y(), "a step beside the spot");
            }
        }
    }

    @Test
    void avoidsHazardsCliffsAndVoid() {
        TerrainView terrain = new TerrainView() {
            @Override
            public int ground(int x, int z) {
                if (x < -20) {
                    return VOID;
                }
                return x < 5 ? 80 : 64;
            }

            @Override
            public Surface surface(int x, int z) {
                if (x < -20) {
                    return Surface.NONE;
                }
                return Math.abs(x) < 3 && Math.abs(z) < 3 ? Surface.HAZARD : Surface.SOLID;
            }
        };
        LandingFinder.Spot spot = LandingFinder.find(terrain, 0, 0, 32);
        assertNotNull(spot);
        assertEquals(TerrainView.Surface.SOLID, spot.surface());
        // not on the lava, not at the cliff edge (x 4/5 step of 16), not near the void
        assertTrue(Math.abs(spot.x()) >= 3 || Math.abs(spot.z()) >= 3);
        // never on the 3x3-uneven edge, and below the cliff only away from its wall
        assertTrue(spot.x() != 4 && (spot.y() == 80 || spot.x() >= 5 + LandingFinder.CLEAR), "cliff at x " + spot.x());
        assertTrue(spot.x() > -20 + LandingFinder.CLEAR);
    }

    @Test
    void waterIsFineUnknownIsNot() {
        TerrainView water = new TerrainView() {
            @Override
            public int ground(int x, int z) {
                return 62;
            }

            @Override
            public Surface surface(int x, int z) {
                return Surface.WATER;
            }
        };
        assertNotNull(LandingFinder.find(water, 0, 0, 4));
        assertNull(LandingFinder.find(view((x, z) -> 64, -1), 0, 0, 8));
    }

    @Test
    void theShoreBeatsTheLake() {
        // the target is in a lake (x < 20, water at 62); the shore is a block higher
        TerrainView lake = new TerrainView() {
            @Override
            public int ground(int x, int z) {
                return x < 20 ? 62 : 63;
            }

            @Override
            public Surface surface(int x, int z) {
                return x < 20 ? Surface.WATER : Surface.SOLID;
            }
        };
        LandingFinder.Spot spot = LandingFinder.find(lake, 0, 0, 32);
        assertNotNull(spot);
        assertEquals(TerrainView.Surface.SOLID, spot.surface());
        // up the shore, DRY blocks from the water, so the run-out can't carry you back in
        assertEquals(20 + LandingFinder.DRY, spot.x(), "shore at x " + spot.x());
        assertEquals(0, spot.z());
        assertTrue(spot.dry());
        // with no shore in reach it lands in the water
        assertEquals(TerrainView.Surface.WATER, LandingFinder.find(lake, 0, 0, 16).surface());
    }

    @Test
    void iceIsNeverDry() {
        // a frozen sea: ice at 63 for x < 40 (open water beyond x 60 is far from it), snow-covered land from x 40 on
        TerrainView frozen = new TerrainView() {
            @Override
            public int ground(int x, int z) {
                return 63;
            }

            @Override
            public Surface surface(int x, int z) {
                return Surface.SOLID;
            }

            @Override
            public boolean slippery(int x, int z) {
                return x < 40;
            }
        };
        LandingFinder.Spot near = LandingFinder.find(frozen, 0, 0, 32);
        assertNotNull(near);
        assertEquals(0, near.x(), "the ice right below is the nearest land");
        assertFalse(near.dry());
        LandingFinder.Spot dry = LandingFinder.findDry(frozen, 0, 0, 64);
        assertNotNull(dry);
        assertEquals(40, dry.x(), "the first land off the ice");
        assertTrue(dry.dry());
        assertNull(LandingFinder.findDry(frozen, 0, 0, 32));
    }

    /** Flat land at 63 for x >= 0 (z anywhere), with {@code wet} below x 0 at 62 (63 for a hazard, level with the land). */
    private static TerrainView shore(TerrainView.Surface wet) {
        return new TerrainView() {
            @Override
            public int ground(int x, int z) {
                return x >= 0 || wet == Surface.HAZARD ? 63 : 62;
            }

            @Override
            public Surface surface(int x, int z) {
                return x >= 0 ? Surface.SOLID : wet;
            }
        };
    }

    @Test
    void aSpotAwayFromTheWaterBeatsOneOnTheBeach() {
        // the target is on the beach, a block from the sea: the spot moves DRY blocks inland
        LandingFinder.Spot spot = LandingFinder.find(shore(TerrainView.Surface.WATER), 1, 0, 32);
        assertNotNull(spot);
        assertEquals(LandingFinder.DRY, spot.x());
        assertEquals(0, spot.z());
        assertTrue(spot.dry());
        assertEquals(LandingFinder.OPEN, spot.room());
        // a lava lake is kept as far off as the sea
        LandingFinder.Spot lava = LandingFinder.find(shore(TerrainView.Surface.HAZARD), 1, 0, 32);
        assertNotNull(lava);
        assertEquals(LandingFinder.DRY, lava.x());
        // already far enough inland: the target itself
        LandingFinder.Spot inland = LandingFinder.find(shore(TerrainView.Surface.WATER), 20, 0, 32);
        assertNotNull(inland);
        assertEquals(20, inland.x());
        assertTrue(inland.dry());
    }

    @Test
    void aDrySpotWithLessRoomBeatsAnOpenOneByTheWater() {
        // a beach 13 wide (x 0..12) with a spruce forest behind it from x 13, a tree every 4 columns: on the beach only
        // x <= 3 has full room, and all of that is within DRY of the sea; x 6..9 has CLEAR room and is dry
        TerrainView forestBeach = new TerrainView() {
            private boolean tree(int x, int z) {
                return x >= 13 && Math.floorMod(x + z, 4) == 0;
            }

            @Override
            public int ground(int x, int z) {
                return x < 0 ? 62 : this.tree(x, z) ? 70 : 63;
            }

            @Override
            public Surface surface(int x, int z) {
                return x < 0 ? Surface.WATER : this.tree(x, z) ? Surface.LEAVES : Surface.SOLID;
            }
        };
        LandingFinder.Spot spot = LandingFinder.find(forestBeach, 3, 0, 32);
        assertNotNull(spot);
        assertEquals(LandingFinder.DRY, spot.x());
        assertEquals(0, spot.z());
        assertEquals(LandingFinder.CLEAR, spot.room());
        assertTrue(spot.dry());
    }

    @Test
    void aSmallIslandStillLandsOnTheIsland() {
        // an island 9 wide in the sea, the mainland 40 blocks off: the dry mainland is past the detour
        TerrainView sea = new TerrainView() {
            private boolean land(int x, int z) {
                return x >= 40 || x >= 0 && x <= 8 && Math.abs(z) <= 4;
            }

            @Override
            public int ground(int x, int z) {
                return this.land(x, z) ? 63 : 62;
            }

            @Override
            public Surface surface(int x, int z) {
                return this.land(x, z) ? Surface.SOLID : Surface.WATER;
            }
        };
        LandingFinder.Spot spot = LandingFinder.find(sea, 4, 0, 64);
        assertNotNull(spot);
        assertEquals(TerrainView.Surface.SOLID, spot.surface());
        assertTrue(spot.x() >= 0 && spot.x() <= 8, "island at x " + spot.x());
        assertFalse(spot.dry());
        // with the mainland within the detour it goes there instead
        LandingFinder.Spot near = LandingFinder.find(sea, 20, 0, 64);
        assertNotNull(near);
        assertTrue(near.dry());
        assertEquals(40 + LandingFinder.DRY, near.x());
    }

    @Test
    void treesAreAvoided() {
        // a 4x4 tree clump 6 high at the target: leaves on top
        TerrainView terrain = new TerrainView() {
            private boolean tree(int x, int z) {
                return x >= 0 && x < 4 && z >= 0 && z < 4;
            }

            @Override
            public int ground(int x, int z) {
                return this.tree(x, z) ? 70 : 64;
            }

            @Override
            public Surface surface(int x, int z) {
                return this.tree(x, z) ? Surface.LEAVES : Surface.SOLID;
            }
        };
        LandingFinder.Spot spot = LandingFinder.find(terrain, 1, 1, 32);
        assertNotNull(spot);
        assertEquals(64, spot.y());
        assertTrue(Math.max(Math.max(-spot.x(), spot.x() - 3), Math.max(-spot.z(), spot.z() - 3)) > LandingFinder.CLEAR);
    }

    // ---- TripEstimate ----

    @Test
    void tripNumbers() {
        TripEstimate trip = TripEstimate.of(1200, 64, 104, 64);
        // 40 s cruising, 2 s climbing, (40 + 20) / 6 = 10 s landing
        assertEquals(52, trip.seconds());
        assertEquals(trip.seconds() + 5, trip.usesNeeded());
        // climb 40 + glide loss 120 = 160 / 30
        assertEquals(6, trip.rockets());
        assertEquals(900.0, TripEstimate.glideReach(100), 1.0E-9);
        // 20 blocks of drop at 12 a second, then (20 + 20) / 6 for the slow part
        assertEquals(9, TripEstimate.secondsToLand(40));
        assertEquals(5, TripEstimate.secondsToLand(10));
    }
}
