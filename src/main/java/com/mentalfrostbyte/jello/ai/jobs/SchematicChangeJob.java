package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.schematic.SchematicHelper;

/** A change of the placed schematic that waited in the queue ({@link JobSpec.Build#change}): done in its first tick. */
final class SchematicChangeJob extends Job {
    private final JobSpec.Build build;

    SchematicChangeJob(JelloAiEngine ai, JobSpec.Build build) {
        super(ai, build);
        this.build = build;
    }

    @Override
    Tick tick() {
        SchematicHelper.Result did = java.util.Objects.requireNonNull(this.build.change()).apply();
        return did.ok() ? Tick.done(did.text()) : Tick.failed(did.text());
    }

    @Override
    RouteView route() {
        return RouteView.NONE;
    }
}
