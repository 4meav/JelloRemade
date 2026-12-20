package com.mentalfrostbyte.jello.plugin.api;

import java.time.Duration;
import java.util.concurrent.Future;

/**
 * Work that should not hold up the game: network calls, long calculations, saving every minute. Everything started here
 * belongs to the plugin. When the plugin stops, tasks that have not started never do, and running ones are interrupted
 * (so let {@code InterruptedException} end your loop). An exception from a task turns the plugin off and is reported.
 *
 * <p>Start tasks in {@code onEnable} or later, not in {@code onLoad}. After the plugin stopped, starting one does nothing.
 * All methods may be called from any thread. Touch the game, the world and screens only in {@link #client}.
 */
public interface PluginTasks {
    /** Runs {@code task} on the client thread: at once when called from it, else as soon as it is free. */
    void client(Runnable task);

    /** Runs {@code task} now on a thread of its own. It may take as long as it needs. */
    Future<?> background(Runnable task);

    /** Runs {@code task} once on a background thread, {@code delay} from now. */
    Future<?> after(Duration delay, Runnable task);

    /**
     * Runs {@code task} on a background thread every {@code interval}, first one interval from now, until cancelled. Runs
     * never overlap. Timed tasks share one thread: hand long work to {@link #background}.
     */
    Future<?> every(Duration interval, Runnable task);
}
