package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.storage.StorageRoom;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/** The {@link Errand} of a long job that ran out of something on the keep list: to the storage room for more, and back. */
final class RestockErrand extends Errand {
    /** The first thing that ran out, by name. */
    final String what;
    private final RestockJob restock;

    RestockErrand(JelloAiEngine ai, Map<String, Integer> want, StorageRoom room, String what) {
        super(ai, AiStatus.SafetyStop.Reason.NO_MATERIALS, new JobSpec.Place(room.name(), room.min(), java.util.Objects.requireNonNull(ai.dimension())));
        this.what = what;
        this.restock = new RestockJob(ai, want, room);
    }

    @Override
    State tick(LocalPlayer player) {
        if (this.goingBack()) {
            return super.tick(player);
        }
        if (this.restock.tick().kind() != Job.Tick.RUNNING.kind()) {
            this.restock.end();
            this.goBack(); // with what it got, or without: the job goes on where it was
        }
        return State.RUNNING;
    }

    @Override
    void pause() {
        if (this.goingBack()) {
            super.pause();
        } else {
            this.restock.pause();
        }
    }

    @Override
    void resume() {
        if (this.goingBack()) {
            super.resume();
        } else {
            this.restock.resume();
        }
    }

    @Override
    void end() {
        super.end();
        if (!this.goingBack()) {
            this.restock.end();
        }
    }

    @Override
    @Nullable Trip trip() {
        return this.goingBack() ? super.trip() : this.restock.trip();
    }

    @Override
    RouteView route() {
        return this.goingBack() ? super.route() : this.restock.route();
    }
}
