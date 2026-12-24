package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.plan.CoarsePlanner;
import com.mentalfrostbyte.jello.ai.plan.Goal;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Go to, Go to a block, Follow and Explore. */
final class WalkJobs {
    private WalkJobs() {
    }

    /** A job that is one trip after another; the route is the current trip's. */
    abstract static class TripJob extends Job {
        @Nullable Trip trip;

        TripJob(JelloAiEngine ai, JobSpec spec) {
            super(ai, spec);
        }

        @Override
        @Nullable Trip trip() {
            return this.trip;
        }

        @Override
        boolean planning() {
            return this.trip == null || this.trip.steps().isEmpty() && this.trip.state() == Trip.State.PLANNING;
        }

        /** Runs the trip; ARRIVED is the caller's to handle. */
        @Nullable Tick walk() {
            Trip trip = this.trip;
            if (trip == null) {
                return Tick.RUNNING;
            }
            return switch (trip.tick()) {
                case FAILED -> Tick.STUCK;
                case SAFETY -> Tick.SAFETY;
                case ARRIVED -> null;
                default -> Tick.RUNNING;
            };
        }

        @Override
        RouteView route() {
            Trip trip = this.trip;
            if (trip == null) {
                return RouteView.NONE;
            }
            Long goal = this.goal();
            BlockPos goalPos = goal != null ? RouteBuild.pos(goal) : null;
            boolean failed = trip.state() == Trip.State.FAILED;
            RouteView.State state = failed ? RouteView.State.FAILED
                    : trip.steps().isEmpty() ? RouteView.State.PLANNING : RouteView.State.READY;
            return RouteBuild.view(state, this.ai.dimension(), trip.start(), trip.steps(), trip.index(), this.ai::liveEntry,
                    goalPos, trip.finalSegment() ? null : goalPos, trip.hazards(), null, List.of(), List.of(),
                    failed ? this.ai.blockedPos() : null, trip.planMillis(), null, failed ? trip.failure() : null);
        }
    }

    static final class GoTo extends TripJob {
        private final JobSpec.GoTo go;
        private final long target;

        GoTo(JelloAiEngine ai, JobSpec.GoTo go) {
            super(ai, go);
            this.go = go;
            this.target = Pos.pack(go.pos().getX(), go.pos().getY(), go.pos().getZ());
            this.trip = new Trip(ai, this::goalFor, go.walkOnly(), go.avoidWater(), true, !this.column());
        }

        /** Any height was asked for. */
        private boolean column() {
            return !this.go.yKnown() || this.go.precision() == JobSpec.Precision.COLUMN;
        }

        private Goal goalFor(int radius, boolean column) {
            int x = this.go.pos().getX();
            int y = this.go.pos().getY();
            int z = this.go.pos().getZ();
            int r = switch (this.go.precision()) {
                case EXACT -> 0;
                case NEAR -> Math.max(1, this.go.radius());
                case COLUMN -> Math.max(0, this.go.radius());
            };
            r = Math.max(r, radius);
            if (column || this.column()) {
                return r == 0 ? Goals.column(x, z) : Goals.columnNear(x, z, r);
            }
            return r == 0 ? Goals.block(x, y, z) : Goals.near(x, y, z, r);
        }

        @Override
        Tick tick() {
            if (this.ai.dimension() != null && !this.ai.dimension().equals(this.go.dimension())) {
                return Tick.failed(JelloText.t("ai.goto.otherDimension", "That place is in another dimension"));
            }
            Tick walk = this.walk();
            if (walk != null) {
                return walk;
            }
            long feet = this.ai.feet();
            int off = this.column() || this.goalFor(0, false).isAt(Pos.x(feet), Pos.y(feet), Pos.z(feet)) ? 0
                    : off(this.trip.anyHeight(), Pos.y(feet) - this.go.pos().getY(), Pos.distXZ(feet, this.target));
            return off == 0 ? Tick.DONE : Tick.failed(offReason(off));
        }

        /**
         * How far above (+) or below (−) the place a trip ended that only came near it, or 0 when that counts as there:
         * beside it, at its height or one block off as the ground goes.
         *
         * @param anyHeight it took any height to find a way
         * @param across    blocks from the place, on the level
         */
        static int off(boolean anyHeight, int up, double across) {
            return anyHeight || Math.abs(up) > 1 || across <= 1 ? up : 0;
        }

        static String offReason(int off) {
            return switch (off) {
                case 1 -> JelloText.t("ai.goto.above_one", "No way down: stopped 1 block above");
                case -1 -> JelloText.t("ai.goto.below_one", "No way up: stopped 1 block below");
                default -> off > 0 ? JelloText.t("ai.goto.above", "No way down: stopped {0} blocks above", off)
                        : JelloText.t("ai.goto.below", "No way up: stopped {0} blocks below", -off);
            };
        }

        @Override
        @Nullable Long goal() {
            return this.target;
        }

        @Override
        AiStatus.StepKind stepKind() {
            return AiStatus.StepKind.SEGMENT;
        }
    }

    /** Walks to the nearest known block of a type (Legit: seen ones). */
    static final class GoToBlock extends TripJob {
        private final JobSpec.GoToBlock go;
        private long target = Long.MIN_VALUE;
        private int waited;

        GoToBlock(JelloAiEngine ai, JobSpec.GoToBlock go) {
            super(ai, go);
            this.go = go;
            ai.known().want(List.of(go.blockId()));
        }

        @Override
        Tick tick() {
            if (this.trip == null) {
                if (!this.ai.known().ready(this.go.blockId())) {
                    return ++this.waited > DigJob.FIRST_SCAN_TICKS
                            ? Tick.failed(JelloText.t("ai.block.none", "None of those are known nearby"))
                            : Tick.RUNNING;
                }
                long[] found = this.ai.known().positions(List.of(this.go.blockId()), this.ai.seenOrNull());
                if (found.length == 0) {
                    return Tick.failed(JelloText.t("ai.block.none", "None of those are known nearby"));
                }
                long feet = this.ai.feet();
                long best = found[0];
                for (long p : found) {
                    if (Pos.dist(feet, p) < Pos.dist(feet, best)) {
                        best = p;
                    }
                }
                long block = best;
                this.target = block;
                this.trip = new Trip(this.ai, (radius, column) -> radius == 0 ? standFor(block)
                        : Goals.near(Pos.x(block), Pos.y(block), Pos.z(block), radius), this.go.walkOnly(), false, true, false);
            }
            Tick walk = this.walk();
            return walk != null ? walk : Tick.DONE;
        }

        @Override
        @Nullable Long goal() {
            return this.target == Long.MIN_VALUE ? null : this.target;
        }

        @Override
        boolean usesKnown() {
            return this.trip == null;
        }
    }

    /** Keeps {@code distance} blocks from a player or the nearest mob of a type. Ends only when stopped or lost. */
    static final class Follow extends TripJob {
        static final int LOST_TICKS = 100;
        private final JobSpec.Follow follow;
        private long planned = Long.MIN_VALUE;
        private int lost;

        Follow(JelloAiEngine ai, JobSpec.Follow follow) {
            super(ai, follow);
            this.follow = follow;
        }

        private @Nullable Entity target() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) {
                return null;
            }
            if (!this.follow.mob()) {
                for (Player p : mc.level.players()) {
                    if (p != mc.player && p.getGameProfile().name().equalsIgnoreCase(this.follow.target())) {
                        return p;
                    }
                }
                return null;
            }
            Entity best = null;
            double bestD = 64 * 64;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e == mc.player || !e.isAlive()) {
                    continue;
                }
                String id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
                double d = e.distanceToSqr(mc.player);
                if (id.equals(this.follow.target()) && d < bestD) {
                    bestD = d;
                    best = e;
                }
            }
            return best;
        }

        @Override
        Tick tick() {
            Entity target = this.target();
            if (target == null) {
                if (++this.lost > LOST_TICKS) {
                    return Tick.failed(JelloText.t("ai.follow.lost", "Lost sight of {0}", this.follow.label()));
                }
                this.ai.executor().stop();
                return Tick.RUNNING;
            }
            this.lost = 0;
            BlockPos at = target.blockPosition();
            long pos = Pos.pack(at.getX(), at.getY(), at.getZ());
            int keep = Math.max(1, this.follow.distance());
            if (Pos.dist(this.ai.feet(), pos) <= keep + 0.5) {
                // Close enough: wait here until the target moves away.
                if (this.trip != null) {
                    this.trip.stop();
                    this.trip = null;
                    this.planned = Long.MIN_VALUE;
                }
                return Tick.RUNNING;
            }
            if (this.trip == null || this.planned == Long.MIN_VALUE || Pos.dist(this.planned, pos) > 3) {
                if (this.trip != null) {
                    this.trip.stop();
                }
                this.planned = pos;
                this.trip = new Trip(this.ai, (radius, column) -> Goals.near(at.getX(), at.getY(), at.getZ(), keep + radius),
                        false, false, true, false);
            }
            Tick walk = this.walk();
            if (walk == null) {
                this.trip = null;
                this.planned = Long.MIN_VALUE;
                return Tick.RUNNING;
            }
            return walk;
        }

        @Override
        @Nullable Long goal() {
            return this.planned == Long.MIN_VALUE ? null : this.planned;
        }

        @Override
        double remaining() {
            return -1;
        }
    }

    /** Walks into chunks not seen yet, outward or in a direction, until {@code limit} blocks are walked. */
    static final class Explore extends TripJob {
        private final JobSpec.Explore explore;
        private final double dirX;
        private final double dirZ;
        private long last = Long.MIN_VALUE;
        private double walked;
        private long frontier = Long.MIN_VALUE;
        private int legs;

        Explore(JelloAiEngine ai, JobSpec.Explore explore) {
            super(ai, explore);
            this.explore = explore;
            this.dirX = explore.direction() != null ? explore.direction().getStepX() : 0;
            this.dirZ = explore.direction() != null ? explore.direction().getStepZ() : 0;
        }

        @Override
        Tick tick() {
            long feet = this.ai.feet();
            if (this.last != Long.MIN_VALUE) {
                this.walked += Pos.distXZ(this.last, feet);
            }
            this.last = feet;
            if (this.explore.limit() > 0 && this.walked >= this.explore.limit()) {
                return Tick.DONE;
            }
            if (this.trip == null) {
                long chunk = Long.MIN_VALUE;
                // Further out when all of it is known near by: a long render distance loads more than 16 chunks around.
                for (int radius = 16; radius <= 64 && chunk == Long.MIN_VALUE; radius *= 2) {
                    chunk = CoarsePlanner.frontier(this.ai.columns(), Pos.x(feet) >> 4, Pos.z(feet) >> 4, radius, this.dirX, this.dirZ);
                }
                if (chunk == Long.MIN_VALUE) {
                    return Tick.done(JelloText.t("ai.explore.nothing", "Nothing new nearby"));
                }
                int bx = ((int) (chunk >> 32) << 4) + 8;
                int bz = ((int) chunk << 4) + 8;
                this.frontier = Pos.pack(bx, Pos.y(feet), bz);
                this.legs++;
                this.trip = new Trip(this.ai, (radius, column) -> Goals.columnNear(bx, bz, 8 + radius), false, false, true, false);
            }
            Tick walk = this.walk();
            if (walk == null) {
                this.trip = null;
                return Tick.RUNNING;
            }
            return walk;
        }

        @Override
        @Nullable Long goal() {
            return this.frontier == Long.MIN_VALUE ? null : this.frontier;
        }

        @Override
        AiStatus.StepKind stepKind() {
            return AiStatus.StepKind.SEGMENT;
        }

        @Override
        int step() {
            return this.legs;
        }
    }
}
