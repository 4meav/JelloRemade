package com.mentalfrostbyte.jello.schematic.build;

import com.mentalfrostbyte.jello.pathing.impl.BaritoneProbe;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * "Build with Baritone": hands the active placement to Baritone's builder process and tracks it. Reaches Baritone the
 * way lane W1 does: {@link BaritoneProbe#check()} first, then the {@code schematic.baritone} package is loaded by name,
 * so nothing always-loaded links against {@code baritone.*} (plan D10). Progress comes from Sigma's own scan
 * ({@link BuildProgress}); Baritone does not report one.
 * <p>Temporary home of what CR-SCHEM-1 proposes for {@code PathingService} ({@code buildSchematic}, {@code buildProgress}).
 * Client thread only.
 */
public final class SchematicBuilder {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Schematics");
    private static final String FACTORY = "com.mentalfrostbyte.jello.schematic.baritone.BaritoneBuilderFactory";
    /** Ticks Baritone gets to pick the build up before "not active" means finished. */
    private static final int START_GRACE = 40;

    public enum State { IDLE, BUILDING, PAUSED, DONE, STOPPED }

    private static final SchematicBuilder INSTANCE = new SchematicBuilder();

    private boolean probed;
    private @Nullable BuilderBackend backend;
    private @Nullable String unavailableReason;
    private State state = State.IDLE;
    private @Nullable PlacementView building;
    private int ticks;

    private SchematicBuilder() {
    }

    public static SchematicBuilder get() {
        return INSTANCE;
    }

    private void probe() {
        if (this.probed) {
            return;
        }
        this.probed = true;
        BaritoneProbe.Result result = BaritoneProbe.check();
        if (!result.usable()) {
            this.unavailableReason = result.reason() != null ? result.reason() : "Baritone is not available";
            return;
        }
        try {
            this.backend = (BuilderBackend) Class.forName(FACTORY, true, SchematicBuilder.class.getClassLoader())
                    .getMethod("create", String.class).invoke(null, result.version());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            LOGGER.warn("Baritone's builder could not be set up", e);
            this.unavailableReason = "Baritone's builder could not be set up: " + e;
        }
    }

    public boolean isAvailable() {
        this.probe();
        return this.backend != null;
    }

    /** Why "Build with Baritone" is off; null when available. */
    public @Nullable String unavailableReason() {
        this.probe();
        return this.backend != null ? null : this.unavailableReason;
    }

    public String backendName() {
        this.probe();
        return this.backend != null ? this.backend.name() : "None";
    }

    public State state() {
        return this.state;
    }

    /** The view being built, or null when idle. */
    public @Nullable PlacementView building() {
        return this.state == State.BUILDING || this.state == State.PAUSED ? this.building : null;
    }

    public boolean isRunning() {
        return this.state == State.BUILDING || this.state == State.PAUSED;
    }

    /** Starts (or restarts) building {@code view}; false when Baritone is unavailable. */
    public boolean start(PlacementView view, boolean clearAir) {
        this.probe();
        if (this.backend == null) {
            return false;
        }
        try {
            this.backend.build(view.schematic().name(), view, clearAir);
        } catch (RuntimeException e) {
            LOGGER.warn("Baritone refused to build {}", view.schematic().name(), e);
            return false;
        }
        this.building = view;
        this.state = State.BUILDING;
        this.ticks = 0;
        return true;
    }

    public void pause() {
        if (this.backend != null && this.state == State.BUILDING) {
            this.backend.pause();
            this.state = State.PAUSED;
        }
    }

    public void resume() {
        if (this.backend != null && this.state == State.PAUSED) {
            this.backend.resume();
            this.state = State.BUILDING;
        }
    }

    public void stop() {
        if (this.backend != null && this.isRunning()) {
            this.backend.stop();
            this.state = State.STOPPED;
        }
    }

    /** From {@code SchematicManager}'s client tick: notices when Baritone finished or was stopped elsewhere. */
    public void tick(BuildProgress progress) {
        if (this.backend == null || !this.isRunning()) {
            return;
        }
        this.ticks++;
        if (this.ticks > START_GRACE && !this.backend.isActive()) {
            this.state = progress.done() ? State.DONE : State.STOPPED;
            LOGGER.info("Baritone build of {} ended: {} ({} of {} blocks)", this.building == null ? "?" : this.building.schematic().name(),
                    this.state, progress.correct(), progress.total());
        } else if (this.state == State.PAUSED != this.backend.isPaused()) {
            this.state = this.backend.isPaused() ? State.PAUSED : State.BUILDING;
        }
    }

    /** Forget a finished/stopped build (placement switched). */
    public void clearFinished() {
        if (!this.isRunning()) {
            this.state = State.IDLE;
            this.building = null;
        }
    }
}
