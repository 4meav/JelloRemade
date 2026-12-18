package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ai.plan.Goal;
import com.mentalfrostbyte.jello.ai.plan.NavReader;
import com.mentalfrostbyte.jello.ai.plan.PathResult;
import com.mentalfrostbyte.jello.ai.plan.PlanOptions;
import com.mentalfrostbyte.jello.ai.plan.Planner;
import com.mentalfrostbyte.jello.ai.world.NavWorld;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Plans on Jello AI's own thread (plan 3.4): the client thread asks, and reads the answer on a later tick. The
 * planner reads the nav cache, which only ever swaps whole immutable sections, so no world access happens here.
 */
final class PlanService {
    private static final Logger LOGGER = LogManager.getLogger("Jello AI");

    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Jello AI planner");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });

    /** A plan and what the route look needs of it, worked out on the planner thread. */
    record Planned(PathResult path, List<RouteDetail.Hazard> hazards, long millis) {
    }

    /** One request; poll {@link #done()} on the client thread. */
    static final class Ticket {
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private volatile @Nullable Planned result;
        private volatile boolean failed;

        boolean done() {
            return this.result != null || this.failed;
        }

        /** The answer, or null while planning or when the planner failed. */
        @Nullable Planned result() {
            return this.result;
        }

        void cancel() {
            this.cancelled.set(true);
        }

        boolean cancelled() {
            return this.cancelled.get();
        }
    }

    Ticket plan(NavWorld world, long start, Goal goal, PlanOptions options) {
        Ticket ticket = new Ticket();
        this.worker.execute(() -> {
            if (ticket.cancelled()) {
                ticket.failed = true;
                return;
            }
            try {
                long t0 = System.nanoTime();
                PathResult path = new Planner().plan(world, start, goal, options, ticket::cancelled);
                List<RouteDetail.Hazard> hazards = path.usable()
                        ? RouteBuild.hazards(new NavReader(world), start, path.steps())
                        : List.of();
                ticket.result = new Planned(path, hazards, (System.nanoTime() - t0) / 1_000_000L);
            } catch (Throwable t) {
                LOGGER.error("Jello AI planning failed", t);
                ticket.failed = true;
            }
        });
        return ticket;
    }

    void shutdown() {
        this.worker.shutdownNow();
    }
}
