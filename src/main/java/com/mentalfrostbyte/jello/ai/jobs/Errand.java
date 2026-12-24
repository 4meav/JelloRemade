package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * A detour any job makes before it stops for the player: to a chest it knows for a tool or food, and back to where it
 * was. The job is paused meanwhile and never sees it.
 */
class Errand {
    enum State {
        RUNNING, DONE, FAILED
    }

    /** Food it takes along: enough for a long job, not the whole larder. */
    static final int FOOD = 16;

    final AiStatus.SafetyStop.Reason reason;
    final JobSpec.Place place;
    final Predicate<ItemStack> want;
    private final JelloAiEngine ai;
    private final int most;
    private final long from;
    private @Nullable ChestTrip chest;
    private @Nullable Trip trip;
    private boolean back;

    /** For one that does its fetching its own way ({@link RestockErrand}): only the way back is this one's. */
    Errand(JelloAiEngine ai, AiStatus.SafetyStop.Reason reason, JobSpec.Place place) {
        this.ai = ai;
        this.reason = reason;
        this.place = place;
        this.want = s -> false;
        this.most = 0;
        this.from = ai.feet();
    }

    /** @param want what to fetch: fitting and with uses left */
    Errand(JelloAiEngine ai, AiStatus.SafetyStop.Reason reason, JobSpec.Place place, Predicate<ItemStack> want) {
        this.ai = ai;
        this.reason = reason;
        this.place = place;
        this.want = want;
        this.most = reason == AiStatus.SafetyStop.Reason.NO_FOOD ? FOOD : 1;
        this.from = ai.feet();
        this.chest = ChestTrip.take(ai, place, want, this.most);
        this.trip = this.chest.trip();
    }

    State tick(LocalPlayer player) {
        if (this.back) {
            Trip.State s = java.util.Objects.requireNonNull(this.trip).tick();
            // No way back is the job's to sort out: it plans from where it is anyway.
            return s == Trip.State.PLANNING || s == Trip.State.WALKING ? State.RUNNING : State.DONE;
        }
        ChestTrip.State s = java.util.Objects.requireNonNull(this.chest).tick();
        if (s != ChestTrip.State.DONE && s != ChestTrip.State.FAILED) {
            return State.RUNNING;
        }
        if (!this.has(player.getInventory())) {
            return State.FAILED;
        }
        this.goBack();
        return State.RUNNING;
    }

    private boolean has(Inventory inventory) {
        for (int i = 0; i < ToolPicker.slots(this.ai.legit()); i++) {
            if (this.want.test(inventory.getItem(i))) {
                return true;
            }
        }
        return false;
    }

    final boolean goingBack() {
        return this.back;
    }

    final void goBack() {
        this.back = true;
        int x = Pos.x(this.from);
        int y = Pos.y(this.from);
        int z = Pos.z(this.from);
        this.trip = new Trip(this.ai, (radius, column) -> radius == 0 ? Goals.block(x, y, z) : Goals.near(x, y, z, radius),
                false, false, true, false);
    }

    void pause() {
        if (this.trip != null) {
            this.trip.stop();
        }
        if (this.chest != null) {
            this.chest.stop();
        }
    }

    /** It is over, done or not. */
    void end() {
        this.pause();
    }

    void resume() {
        if (this.back) {
            this.goBack();
        } else {
            this.chest = ChestTrip.take(this.ai, this.place, this.want, this.most);
            this.trip = this.chest.trip();
        }
    }

    @Nullable Trip trip() {
        return this.trip;
    }

    RouteView route() {
        return StashJob.route(this.ai, java.util.Objects.requireNonNull(this.trip), this.back ? RouteBuild.pos(this.from) : this.place.pos());
    }

    BlockPos chestAt() {
        return this.place.pos();
    }
}
