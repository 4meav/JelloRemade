package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.waypoint.impl.DimensionMath;
import com.mentalfrostbyte.jello.waypoint.impl.JsonWaypointStore;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Cross-dimension leg planning (MIGRATION_PLAN §8 item 3, research 07 §D.2 (3)). Baritone cannot path across
 * dimensions, so a Nether waypoint seen from the Overworld becomes: walk into a portal, wait for the dimension
 * change, then walk to the waypoint.
 * <p>
 * Portal choice: Sigma's PORTAL waypoints first (both ends are recorded on every dimension change and linked), by
 * the smallest leg1 + leg2; then Baritone's chunk cache. No automatic routing to or from the End.
 */
public final class WaypointRouter {
    /** Search radius for portals in Baritone's cache. */
    private static final int CACHE_RADIUS = 2048;
    /** Highest Nether Y reachable on foot; above it is the bedrock roof. */
    private static final int NETHER_ROOF_Y = 127;

    public enum LegKind { PORTAL, FINAL }

    /** One walk inside one dimension. {@code goal} is in {@code dimension}'s coordinates. */
    public record Leg(LegKind kind, ResourceKey<Level> dimension, GoalSpec goal, String label) {
    }

    /** Either legs or a failure reason. */
    public record Plan(List<Leg> legs, @Nullable String failure) {
        static Plan fail(String reason) {
            return new Plan(List.of(), reason);
        }
    }

    /** Where the goto finally ends. {@code pos} is in {@code dimension}. */
    public record Destination(BlockPos pos, boolean yKnown, ResourceKey<Level> dimension, String label) {
    }

    private WaypointRouter() {
    }

    public static Plan plan(ResourceKey<Level> currentDim, BlockPos playerFeet, Destination destination, GotoOptions options,
                            WaypointStore store, PathingBackend backend) {
        if (destination.dimension().equals(Level.NETHER) && destination.yKnown() && destination.pos().getY() > NETHER_ROOF_Y) {
            return Plan.fail(JelloText.t("pathing.goto.netherRoof", "{0} is on the Nether roof; walking can't reach it", destination.label()));
        }
        GoalSpec finalGoal = finalGoal(destination.pos(), destination.yKnown(), options);
        if (currentDim.equals(destination.dimension())) {
            return new Plan(List.of(new Leg(LegKind.FINAL, currentDim, finalGoal, destination.label())), null);
        }
        if (!DimensionMath.isPortalLinked(currentDim, destination.dimension())) {
            return Plan.fail(JelloText.t("pathing.goto.otherDimension", "{0} is in the {1}. Travel there manually, then press Goto again.", destination.label(), DimensionMath.displayName(destination.dimension())));
        }
        Optional<BlockPos> portal = choosePortal(currentDim, playerFeet, destination, store, backend);
        if (portal.isEmpty()) {
            BlockPos converted = DimensionMath.convert(destination.pos(), destination.dimension(), currentDim).orElseThrow();
            return Plan.fail(JelloText.t("pathing.goto.noPortal", "No known portal to the {0}. Use one once (Jello remembers it), or build one near {1} {2}.", DimensionMath.displayName(destination.dimension()), converted.getX(), converted.getZ()));
        }
        List<Leg> legs = new ArrayList<>(2);
        legs.add(new Leg(LegKind.PORTAL, currentDim, new GoalSpec(portal.get(), GoalSpec.Kind.PORTAL, 0), "portal"));
        legs.add(new Leg(LegKind.FINAL, destination.dimension(), finalGoal, destination.label()));
        return new Plan(legs, null);
    }

    static GoalSpec finalGoal(BlockPos pos, boolean yKnown, GotoOptions options) {
        if (!yKnown || options.precision() == GotoOptions.Precision.XZ_ONLY) {
            return GoalSpec.xz(pos);
        }
        return options.precision() == GotoOptions.Precision.EXACT
                ? new GoalSpec(pos, GoalSpec.Kind.BLOCK, 0)
                : GoalSpec.near(pos, Math.max(1, options.nearRadius()));
    }

    /** The portal minimising (player → portal) + (portal exit → destination). */
    static Optional<BlockPos> choosePortal(ResourceKey<Level> currentDim, BlockPos playerFeet, Destination destination,
                                           WaypointStore store, PathingBackend backend) {
        record Candidate(BlockPos portal, double cost) {
        }
        List<Candidate> candidates = new ArrayList<>();
        for (Waypoint waypoint : store.inDimension(currentDim)) {
            if (waypoint.type() != Waypoint.Type.PORTAL) {
                continue;
            }
            BlockPos exit = linkedExit(store, waypoint)
                    .orElseGet(() -> DimensionMath.convert(waypoint.pos(), currentDim, destination.dimension()).orElse(waypoint.pos()));
            candidates.add(new Candidate(waypoint.pos(), cost(playerFeet, waypoint.pos(), exit, destination.pos())));
        }
        if (candidates.isEmpty()) {
            for (BlockPos cached : backend.knownPortals(playerFeet, CACHE_RADIUS)) {
                BlockPos exit = DimensionMath.convert(cached, currentDim, destination.dimension()).orElse(cached);
                candidates.add(new Candidate(cached, cost(playerFeet, cached, exit, destination.pos())));
            }
        }
        return candidates.stream().min(Comparator.comparingDouble(Candidate::cost)).map(Candidate::portal);
    }

    private static Optional<BlockPos> linkedExit(WaypointStore store, Waypoint portal) {
        if (store instanceof JsonWaypointStore json) {
            return json.linkedPortal(portal.id()).map(Waypoint::pos);
        }
        return Optional.empty();
    }

    private static double cost(BlockPos player, BlockPos portal, BlockPos exit, BlockPos destination) {
        return Math.sqrt(player.distSqr(portal)) + Math.sqrt(exit.distSqr(destination));
    }
}
