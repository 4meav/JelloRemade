package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Puts what the player carries into a place's chest (all but tools, food, torches and building blocks, or just the items
 * asked for), or takes items out of it.
 */
final class StashJob extends Job {
    private final JobSpec.Stash stash;
    private final ChestTrip chest;
    /** A goal looks here first: finding nothing is no failure, and a worn tool is not worth taking. */
    private final boolean goal;
    /** Also has to fit this: how many of each a build still takes. */
    private final java.util.function.@Nullable Predicate<ItemStack> only;

    StashJob(JelloAiEngine ai, JobSpec.Stash stash) {
        this(ai, stash, false);
    }

    StashJob(JelloAiEngine ai, JobSpec.Stash stash, boolean goal) {
        this(ai, stash, goal, null);
    }

    /** Takes what {@code only} matches, asked again before every stack; finding none is no failure. */
    StashJob(JelloAiEngine ai, JobSpec.Stash stash, java.util.function.Predicate<ItemStack> only) {
        this(ai, stash, true, only);
    }

    private StashJob(JelloAiEngine ai, JobSpec.Stash stash, boolean goal, java.util.function.@Nullable Predicate<ItemStack> only) {
        super(ai, stash);
        this.only = only;
        this.stash = stash;
        this.goal = goal;
        int most = stash.count() > 0 ? stash.count() : Integer.MAX_VALUE;
        this.chest = stash.take() ? ChestTrip.take(ai, stash.place(), this::wanted, most)
                : stash.items().isEmpty() ? new ChestTrip(ai, stash.place(), Bag::keeps)
                : ChestTrip.put(ai, stash.place(), this::wanted, most);
    }

    private boolean wanted(ItemStack stack) {
        return (this.stash.items().isEmpty() || this.stash.items().contains(Bag.id(stack)))
                && (!this.goal || ToolPicker.usable(stack, this.ai.settings().toolFloor())) && (this.only == null || this.only.test(stack));
    }

    private Tick done() {
        int moved = this.chest.moved();
        if (!this.stash.take()) {
            this.ai.stashed(moved, this.stash.place());
        }
        if (this.goal || this.stash.items().isEmpty() && !this.stash.take()) {
            return Tick.DONE;
        }
        if (moved == 0) {
            return Tick.failed(!this.stash.take() ? this.chest.full() ? JelloText.t("ai.farm.chestFull", "The chest is full")
                    : JelloText.t("ai.stash.noneCarried", "None of that is in your bag")
                    : this.chest.full() ? JelloText.t("ai.stash.bagFull", "Your bag is full") : JelloText.t("ai.stash.noneThere", "None of that is in the chest"));
        }
        return moved < this.stash.count() ? Tick.done(JelloText.t("ai.stash.some", "Only {0} of {1}", moved, this.stash.count())) : Tick.DONE;
    }

    @Override
    Tick tick() {
        if (!this.stash.place().dimension().equals(this.ai.dimension())) {
            return Tick.failed(JelloText.t("ai.goto.otherDimension", "That place is in another dimension"));
        }
        return switch (this.chest.tick()) {
            case DONE -> this.done();
            case FAILED -> this.goal ? Tick.done(this.chest.failure()) : Tick.failed(this.chest.failure() != null ? this.chest.failure()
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
        return route(this.ai, this.chest.trip(), this.stash.place().pos());
    }

    /** The way to a chest at {@code goal}. */
    static RouteView route(JelloAiEngine ai, Trip trip, BlockPos goal) {
        RouteView.State state = trip.steps().isEmpty() ? RouteView.State.PLANNING : RouteView.State.READY;
        return RouteBuild.view(state, ai.dimension(), trip.start(), trip.steps(), trip.index(), ai::liveEntry,
                goal, trip.finalSegment() ? null : goal, trip.hazards(), null, List.of(), List.of(), null,
                trip.planMillis(), null, null);
    }
}
