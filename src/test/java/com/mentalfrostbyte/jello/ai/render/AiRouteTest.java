package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiRouteTest {
    /** Steps from {@code from}, {@code n} blocks along (dx, dz) each. */
    private static void walk(List<BlockPos> path, int dx, int dz, int n) {
        BlockPos at = path.getLast();
        for (int i = 0; i < n; i++) {
            at = at.offset(dx, 0, dz);
            path.add(at);
        }
    }

    private static List<BlockPos> start() {
        List<BlockPos> path = new ArrayList<>();
        path.add(new BlockPos(0, 64, 0));
        return path;
    }

    @Test
    void cornersAreNotMoves() {
        List<BlockPos> path = start();
        walk(path, 0, -1, 20); // north
        walk(path, 1, 0, 20);  // east: a right turn
        walk(path, 0, 1, 20);  // and back south
        assertTrue(AiRoute.of(path).moves.isEmpty(), () -> AiRoute.of(path).moves.toString());
    }

    @Test
    void blocksToPlaceMakeOneBridgeWithoutEngineDetail() {
        List<BlockPos> path = start();
        walk(path, 0, -1, 40);
        List<BlockPos> place = new ArrayList<>();
        for (int i = 10; i < 17; i++) {
            place.add(path.get(i).below());
        }

        RouteView view = new RouteView(RouteView.State.READY, null, path, List.of(), 0, List.of(path.get(30)), place, null, List.of(),
                List.of(), null, List.of(), -1, -1, 0, 0, false, false, 0, null, null);
        AiRoute route = AiRoute.of(view);
        assertEquals(2, route.moves.size(), route.moves::toString);
        AiRoute.Move bridge = route.moves.getFirst();
        assertEquals(AiRoute.Kind.BRIDGE, bridge.kind());
        assertEquals(7, bridge.size());
        assertEquals(AiRoute.Kind.BREAK, route.moves.get(1).kind());
        assertEquals(2, route.moves.get(1).number());

        // walking: the bridge is next, then the job holds until its end
        assertEquals(bridge, route.next(0));
        assertEquals(bridge, route.jobAt(12));
        assertEquals(bridge, route.next(12));
        assertEquals(AiRoute.Kind.BREAK, route.next(16).kind());
        assertNull(route.next(35));
        assertEquals(10.0, route.distanceTo(0, bridge), 1.0E-6);
    }

    @Test
    void aCrossingByBoatIsAMoveOfItsOwn() {
        List<BlockPos> path = start();
        walk(path, 0, -1, 60);
        RouteDetail.Move[] moves = new RouteDetail.Move[path.size()];
        float[] ticks = new float[path.size()];
        for (int i = 0; i < moves.length; i++) {
            moves[i] = i > 10 && i <= 50 ? RouteDetail.Move.BOAT : RouteDetail.Move.WALK;
            ticks[i] = i * 5.0F;
        }

        RouteView view = new RouteView(RouteView.State.READY, null, path, List.of(), 0, List.of(), List.of(), null, List.of(),
                List.of(), null, List.of(), -1, -1, 0, 0, false, false, 0, null, null, RouteDetail.of(moves, ticks, List.of(), List.of()));
        AiRoute route = AiRoute.of(view);
        assertEquals(1, route.moves.size(), route.moves::toString);
        AiRoute.Move boat = route.moves.getFirst();
        assertEquals(AiRoute.Kind.BOAT, boat.kind());
        assertTrue(boat.kind().work());
        assertEquals(10, boat.node());
        assertEquals(50, boat.end());
        assertEquals(40, boat.size());
        assertEquals("Boat", boat.name());
    }

    /** Whatever the engine adds to its ways to move has to be given a place here: walked past, or a move with a name. */
    @Test
    void everyWayToMoveIsWalkedOrHasAName() {
        for (RouteDetail.Move how : RouteDetail.Move.values()) {
            List<BlockPos> path = start();
            walk(path, 0, -1, 12);
            RouteDetail.Move[] moves = new RouteDetail.Move[path.size()];
            java.util.Arrays.fill(moves, how);
            RouteView view = new RouteView(RouteView.State.READY, null, path, List.of(), 0, List.of(), List.of(), null, List.of(),
                    List.of(), null, List.of(), -1, -1, 0, 0, false, false, 0, null, null,
                    RouteDetail.of(moves, new float[path.size()], List.of(), List.of()));
            boolean onFoot = switch (how) {
                case WALK, JUMP, FALL, DOOR -> true;
                case SWIM, BOAT, CLIMB, DIG, PLACE -> false;
            };
            AiRoute route = AiRoute.of(view);
            assertEquals(onFoot, route.moves.isEmpty(), how::toString);
            route.moves.forEach(m -> assertTrue(!m.words().isEmpty() && !m.name().isEmpty() && m.icon() != null, how::toString));
        }
    }

    @Test
    void theEnginesPartsAreTheJobs() {
        List<BlockPos> path = start();
        walk(path, 0, -1, 30);
        RouteDetail.Move[] moves = new RouteDetail.Move[path.size()];
        float[] ticks = new float[path.size()];
        for (int i = 0; i < moves.length; i++) {
            moves[i] = i > 8 && i <= 14 ? RouteDetail.Move.SWIM : RouteDetail.Move.WALK;
            ticks[i] = i * 5.0F;
        }

        RouteDetail detail = RouteDetail.of(moves, ticks, List.of(), List.of());
        RouteView view = new RouteView(RouteView.State.READY, null, path, List.of(), 0, List.of(), List.of(), null, List.of(),
                List.of(), null, List.of(), -1, -1, 0, 0, false, false, 0, null, null, detail);
        AiRoute route = AiRoute.of(view);
        assertEquals(1, route.moves.size(), route.moves::toString);
        AiRoute.Move swim = route.moves.getFirst();
        assertEquals(AiRoute.Kind.SWIM, swim.kind());
        assertEquals(8, swim.node());
        assertEquals(14, swim.end());
        assertEquals(6, swim.size());
    }

    @Test
    void aLongClimbOnFootIsUpTheHill() {
        List<BlockPos> path = start();
        walk(path, 0, -1, 10);
        for (int i = 0; i < 12; i++) {
            walk(path, 0, -1, 1);
            path.add(path.getLast().above());
        }

        walk(path, 0, -1, 10);
        AiRoute.Move hill = AiRoute.of(path).moves.getFirst();
        assertNotNull(hill);
        assertEquals(AiRoute.Kind.HILL, hill.kind());
        assertEquals(12, hill.size());
    }
}
