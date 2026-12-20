package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedWorld;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** Compares any seed with the Overworld land explored in this world, whether or not it is the one Jello uses. */
public final class SeedCheck {
    private final long seed;
    private final SeedVersion version;
    private final TerrainStore store;
    private volatile SeedFit.@Nullable Result failed;
    private volatile @Nullable SeedFit fit;
    private volatile boolean stopped;

    private SeedCheck(long seed, SeedVersion version, TerrainStore store) {
        this.seed = seed;
        this.version = version;
        this.store = store;
    }

    /** Starts comparing in the background, or null while no map is open. */
    public static @Nullable SeedCheck start(long seed) {
        TerrainStore store = Atlas.get().store();
        if (store == null) {
            return null;
        }
        SeedCheck check = new SeedCheck(seed, SeedMap.get().version(), store);
        SeedWorld.preload().whenComplete((data, error) -> {
            if (error != null) {
                check.failed = SeedFit.UNKNOWN;
            } else {
                SeedMap.POOL.execute(check::run);
            }
        });
        return check;
    }

    private void run() {
        try {
            LandPredictor land = !this.version.possible() ? null
                    : SeedWorld.dimension(this.seed, Level.OVERWORLD).map(dimension -> LandPredictor.of(dimension, this.version)).orElse(null);
            if (land == null || this.stopped) {
                this.failed = SeedFit.UNKNOWN;
                return;
            }
            String id = RouteSession.dimensionId(Level.OVERWORLD);
            this.fit = SeedFit.start(land, this.store, id, ExploredLand.of(this.store, id), SeedMap.POOL);
        } catch (RuntimeException e) {
            Client.logger.warn("Atlas: comparing a seed with the map failed", e);
            this.failed = SeedFit.UNKNOWN;
        }
    }

    public SeedFit.Result result() {
        SeedFit fit = this.fit;
        SeedFit.Result failed = this.failed;
        return fit != null ? fit.result() : failed != null ? failed : SeedFit.BEGINNING;
    }

    /** True while it speaks for the map that is open now. */
    public boolean current() {
        return Atlas.get().store() == this.store;
    }

    public void stop() {
        this.stopped = true;
        SeedFit fit = this.fit;
        if (fit != null) {
            fit.stop();
        }
    }
}
