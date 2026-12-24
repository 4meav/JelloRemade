package com.mentalfrostbyte.jello.schematic.build;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Predicate;

/**
 * Build: hands the active placement to {@link PathingService#buildSchematic} (CR-SCHEM-1; Jello AI builds it, or
 * Baritone when that is the engine) and tracks it. Progress comes from Jello's own scan ({@link BuildProgress}).
 * <p>Pause holds a pause owned by this builder ({@link PathingService#pause(Object)}), so other owners (KillAura, the
 * Hub) keep theirs. {@link #state()} is PAUSED only while this builder's own pause holds, as it was with Baritone's
 * builder pause; the Hub's Resume releases every owner, which {@link #tick} notices. Client thread only.
 */
public final class SchematicBuilder {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Schematics");
    /** Ticks the engine gets to pick the build up before "not building" means finished. */
    private static final int START_GRACE = 40;

    public enum State { IDLE, BUILDING, PAUSED, DONE, STOPPED }

    private static final SchematicBuilder INSTANCE = new SchematicBuilder();

    private State state = State.IDLE;
    private @Nullable PlacementView building;
    private int ticks;

    private SchematicBuilder() {
    }

    public static SchematicBuilder get() {
        return INSTANCE;
    }

    private static PathingService pathing() {
        return PathingService.get();
    }

    public boolean isAvailable() {
        return pathing().isAvailable();
    }

    /** Why Build is off; null when available. */
    public @Nullable String unavailableReason() {
        PathingService pathing = pathing();
        return pathing.isAvailable() ? null : pathing.unavailableReason();
    }

    public String backendName() {
        PathingService pathing = pathing();
        return pathing.isAvailable() ? pathing.buildEngineName() : JelloText.t("schematic.build.noBackend", "None");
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

    /** Starts (or restarts) building {@code view}; false when there is no engine for it or it refused. */
    public boolean start(PlacementView view, boolean clearAir) {
        return this.start(view, pathing -> pathing.buildSchematic(view.schematic().name(), view, clearAir));
    }

    /** Gets what {@code view} still needs, then builds it (Jello AI only, not in Jello Legit); false when it can't. */
    public boolean gather(PlacementView view) {
        return this.start(view, pathing -> pathing.gatherAndBuild(view.schematic().name()));
    }

    private boolean start(PlacementView view, Predicate<PathingService> how) {
        PathingService pathing = pathing();
        if (!pathing.isAvailable()) {
            return false;
        }
        try {
            if (!how.test(pathing)) {
                return false;
            }
        } catch (RuntimeException e) {
            LOGGER.warn("Couldn't build {}", view.schematic().name(), e);
            return false;
        }
        // A restart is not paused, as Baritone's builder did on build().
        pathing.resume(this);
        this.building = view;
        this.state = State.BUILDING;
        this.ticks = 0;
        return true;
    }

    public void pause() {
        if (this.state == State.BUILDING) {
            pathing().pause(this);
            this.state = State.PAUSED;
        }
    }

    public void resume() {
        if (this.state == State.PAUSED) {
            pathing().resume(this);
            this.state = State.BUILDING;
        }
    }

    /** Cancels everything the engine runs ({@link PathingService#stop()} also drops every pause). */
    public void stop() {
        if (this.isRunning()) {
            pathing().stop();
            this.state = State.STOPPED;
        }
    }

    /** From {@code SchematicManager}'s client tick: notices when the build finished or was stopped elsewhere. */
    public void tick(BuildProgress progress) {
        if (!this.isRunning()) {
            return;
        }
        PathingService pathing = pathing();
        this.ticks++;
        if (this.ticks > START_GRACE && !pathing.isBuilding()) {
            pathing.resume(this);
            this.state = progress.done() ? State.DONE : State.STOPPED;
            LOGGER.info("Build of {} ended: {} ({} of {} blocks)", this.building == null ? "?" : this.building.schematic().name(),
                    this.state, progress.correct(), progress.total());
        } else if (this.state == State.PAUSED && !pathing.isPaused()) {
            this.state = State.BUILDING;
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
