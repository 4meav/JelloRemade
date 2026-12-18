package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Takes what the player carries (tools, food, torches and building blocks stay) to a stash place. */
final class StashJob extends Job {
    private final JobSpec.Stash stash;
    private final ChestTrip chest;

    StashJob(JelloAiEngine ai, JobSpec.Stash stash) {
        super(ai, stash);
        this.stash = stash;
        this.chest = new ChestTrip(ai, stash.place(), Bag::keeps);
    }

    @Override
    Tick tick() {
        if (!this.stash.place().dimension().equals(this.ai.dimension())) {
            return Tick.failed(JelloText.t("ai.goto.otherDimension", "That place is in another dimension"));
        }
        return switch (this.chest.tick()) {
            case DONE -> {
                this.ai.stashed(this.chest.moved(), this.stash.place());
                yield Tick.DONE;
            }
            case FAILED -> Tick.failed(this.chest.failure() != null ? this.chest.failure()
                    : JelloText.t("ai.stash.failed", "Stash failed"));
            default -> Tick.RUNNING;
        };
    }

    @Override
    @Nullable Trip trip() {
        return this.chest.trip();
    }

    @Override
    boolean usesSupplies() {
        return true;
    }

    @Override
    void resume() {
        this.chest.trip().replan();
    }

    @Override
    void end() {
        super.end();
        this.chest.stop();
    }

    @Override
    @Nullable Long goal() {
        BlockPos p = this.stash.place().pos();
        return Pos.pack(p.getX(), p.getY(), p.getZ());
    }

    @Override
    RouteView route() {
        Trip trip = this.chest.trip();
        BlockPos goal = this.stash.place().pos();
        RouteView.State state = trip.steps().isEmpty() ? RouteView.State.PLANNING : RouteView.State.READY;
        return RouteBuild.view(state, this.ai.dimension(), trip.start(), trip.steps(), trip.index(), this.ai::liveEntry,
                goal, trip.finalSegment() ? null : goal, trip.hazards(), null, List.of(), List.of(), null,
                trip.planMillis(), null, null);
    }
}
