package com.mentalfrostbyte.jello.plugin;

import com.mentalfrostbyte.jello.plugin.api.PluginTasks;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

/** A plugin's background work: one {@link Run} per time it runs, closed with its threads when it stops. */
final class PluginTasksImpl implements PluginTasks {
    private final String id;
    private final Executor clientThread;
    private final BiConsumer<String, Throwable> onError;
    private final AtomicInteger threads = new AtomicInteger();
    private volatile Run run;
    private volatile boolean everOpened;

    /** @param onError gets what was running and what it threw */
    PluginTasksImpl(String id, Executor clientThread, BiConsumer<String, Throwable> onError) {
        this.id = id;
        this.clientThread = clientThread;
        this.onError = onError;
    }

    /** The plugin starts: tasks may run from here on. */
    synchronized void open() {
        this.everOpened = true;
        if (this.run == null) {
            this.run = new Run();
        }
    }

    /** The plugin stopped: nothing more starts, and what runs is interrupted. Does not wait for it. */
    synchronized void close() {
        Run old = this.run;
        this.run = null;
        if (old != null) {
            old.pool.shutdownNow();
            old.timer.shutdownNow();
        }
    }

    @Override
    public void client(Runnable task) {
        Objects.requireNonNull(task, "task");
        Run now = this.now();
        if (now != null) {
            this.clientThread.execute(now.guarded("a task on the client thread", task));
        }
    }

    @Override
    public Future<?> background(Runnable task) {
        Objects.requireNonNull(task, "task");
        return this.submit(now -> now.pool.submit(now.guarded("a background task", task)));
    }

    @Override
    public Future<?> after(Duration delay, Runnable task) {
        Objects.requireNonNull(task, "task");
        return this.submit(now -> now.timer.schedule(now.guarded("a timed task", task), Math.max(0L, delay.toNanos()), TimeUnit.NANOSECONDS));
    }

    @Override
    public Future<?> every(Duration interval, Runnable task) {
        Objects.requireNonNull(task, "task");
        long nanos = interval.toNanos();
        if (nanos <= 0L) {
            throw new IllegalArgumentException("interval must be longer than zero");
        }
        return this.submit(now -> now.timer.scheduleWithFixedDelay(now.guarded("a timed task", task), nanos, nanos, TimeUnit.NANOSECONDS));
    }

    private Future<?> submit(java.util.function.Function<Run, Future<?>> start) {
        Run now = this.now();
        if (now != null) {
            try {
                return start.apply(now);
            } catch (RejectedExecutionException stopped) {
                // closed between the two lines: as below
            }
        }
        CompletableFuture<Void> never = new CompletableFuture<>();
        never.cancel(false);
        return never;
    }

    private Run now() {
        if (!this.everOpened) {
            throw new IllegalStateException("Start tasks in onEnable or later, not in onLoad");
        }
        return this.run;
    }

    private Thread thread(Runnable body, String kind) {
        Thread thread = new Thread(body, "Jello/Plugin/" + this.id + "/" + kind);
        thread.setDaemon(true);
        return thread;
    }

    /** The threads of one run of the plugin. */
    private final class Run {
        private final ExecutorService pool;
        private final ScheduledExecutorService timer;

        Run() {
            ThreadFactory workers = body -> PluginTasksImpl.this.thread(body, "task-" + PluginTasksImpl.this.threads.incrementAndGet());
            this.pool = Executors.newCachedThreadPool(workers);
            this.timer = Executors.newSingleThreadScheduledExecutor(body -> PluginTasksImpl.this.thread(body, "timer"));
        }

        /** {@code task}, skipped once this run is over; what it throws while the run lasts goes to {@code onError}. */
        Runnable guarded(String what, Runnable task) {
            return () -> {
                if (PluginTasksImpl.this.run != this) {
                    return;
                }
                try {
                    task.run();
                } catch (Throwable exception) {
                    if (PluginTasksImpl.this.run == this) { // else it was interrupted by close(), or fell over while stopping
                        PluginTasksImpl.this.onError.accept(what, exception);
                    }
                }
            };
        }
    }
}
