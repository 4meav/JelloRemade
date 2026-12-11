package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.waypoint.InMemoryWaypointStore;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaypointRouterTest {
	@BeforeAll
	static void bootstrap() {
		MinecraftBootstrap.init();
	}

	private static final BlockPos PLAYER = new BlockPos(0, 64, 0);

	@TempDir
	Path dir;

	private PathingBackend guide() {
		return new FallbackPathing("test", new PathingConfig(this.dir.resolve("pathing.json")));
	}

	private static WaypointRouter.Destination dest(BlockPos pos, boolean yKnown, net.minecraft.resources.ResourceKey<Level> dim) {
		return new WaypointRouter.Destination(pos, yKnown, dim, "Target");
	}

	@Test
	void finalGoalFollowsPrecisionAndKnownY() {
		BlockPos pos = new BlockPos(5, 70, 5);
		GotoOptions near = GotoOptions.defaults("x");
		assertEquals(GoalSpec.Kind.XZ, WaypointRouter.finalGoal(pos, false, near).kind());
		assertEquals(GoalSpec.Kind.NEAR, WaypointRouter.finalGoal(pos, true, near).kind());
		GotoOptions exact = new GotoOptions(GotoOptions.Precision.EXACT, 2, false, false, "x");
		assertEquals(GoalSpec.Kind.BLOCK, WaypointRouter.finalGoal(pos, true, exact).kind());
		GotoOptions xzOnly = new GotoOptions(GotoOptions.Precision.XZ_ONLY, 2, false, false, "x");
		assertEquals(GoalSpec.Kind.XZ, WaypointRouter.finalGoal(pos, true, xzOnly).kind());
	}

	@Test
	void sameDimensionIsOneLeg() {
		WaypointRouter.Plan plan = WaypointRouter.plan(Level.OVERWORLD, PLAYER, dest(new BlockPos(2000, 64, 0), false, Level.OVERWORLD),
				GotoOptions.defaults("x"), new InMemoryWaypointStore(), this.guide());
		assertNull(plan.failure());
		assertEquals(1, plan.legs().size());
		assertEquals(WaypointRouter.LegKind.FINAL, plan.legs().get(0).kind());
		assertEquals(GoalSpec.xz(new BlockPos(2000, 64, 0)), plan.legs().get(0).goal());
	}

	@Test
	void endAndNetherRoofAreRefused() {
		WaypointRouter.Plan end = WaypointRouter.plan(Level.OVERWORLD, PLAYER, dest(new BlockPos(0, 64, 0), true, Level.END),
				GotoOptions.defaults("x"), new InMemoryWaypointStore(), this.guide());
		assertTrue(end.failure().contains("End"), end.failure());
		WaypointRouter.Plan roof = WaypointRouter.plan(Level.NETHER, PLAYER, dest(new BlockPos(0, 130, 0), true, Level.NETHER),
				GotoOptions.defaults("x"), new InMemoryWaypointStore(), this.guide());
		assertTrue(roof.failure().contains("roof"), roof.failure());
	}

	@Test
	void netherTargetWithoutPortalSuggestsWhereToBuild() {
		WaypointRouter.Plan plan = WaypointRouter.plan(Level.OVERWORLD, PLAYER, dest(new BlockPos(-10, 70, 50), true, Level.NETHER),
				GotoOptions.defaults("x"), new InMemoryWaypointStore(), this.guide());
		assertTrue(plan.legs().isEmpty());
		assertTrue(plan.failure().contains("-80 400"), plan.failure());
	}

	@Test
	void netherTargetGoesThroughTheCheapestPortal() {
		InMemoryWaypointStore store = new InMemoryWaypointStore();
		BlockPos near = new BlockPos(30, 64, 0);
		BlockPos far = new BlockPos(-900, 64, 0);
		store.add(Waypoint.create("Far", far, Level.OVERWORLD, -1, WaypointIcons.PORTAL, Waypoint.Type.PORTAL));
		store.add(Waypoint.create("Near", near, Level.OVERWORLD, -1, WaypointIcons.PORTAL, Waypoint.Type.PORTAL));
		store.add(Waypoint.create("Wrong dim", new BlockPos(1, 64, 1), Level.NETHER, -1, WaypointIcons.PORTAL, Waypoint.Type.PORTAL));

		WaypointRouter.Plan plan = WaypointRouter.plan(Level.OVERWORLD, PLAYER, dest(new BlockPos(50, 70, 0), true, Level.NETHER),
				GotoOptions.defaults("x"), store, this.guide());
		assertNull(plan.failure());
		assertEquals(2, plan.legs().size());
		WaypointRouter.Leg portal = plan.legs().get(0);
		assertEquals(WaypointRouter.LegKind.PORTAL, portal.kind());
		assertEquals(Level.OVERWORLD, portal.dimension());
		assertEquals(near, portal.goal().pos());
		assertFalse(portal.goal().isReached(near));
		WaypointRouter.Leg last = plan.legs().get(1);
		assertEquals(Level.NETHER, last.dimension());
		assertEquals(new BlockPos(50, 70, 0), last.goal().pos());
	}

	@Test
	void goalSpecMatchesBaritoneRules() {
		BlockPos goal = new BlockPos(10, 64, 10);
		assertTrue(GoalSpec.near(goal, 2).isReached(new BlockPos(11, 65, 10)));
		assertFalse(GoalSpec.near(goal, 2).isReached(new BlockPos(12, 65, 11)));
		assertTrue(GoalSpec.xz(goal).isReached(new BlockPos(10, 200, 10)));
		assertEquals(GoalSpec.Kind.NEAR, new GoalSpec(goal, GoalSpec.Kind.BLOCK, 0).widened(4).kind());
		assertEquals(4, new GoalSpec(goal, GoalSpec.Kind.BLOCK, 0).widened(4).radius());
	}
}
