package com.mentalfrostbyte.jello.ai.tell.build;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;

/**
 * One Build a module conversation: what the player asked, the run building it, and the module it left. A request
 * after a module is ready changes that module (the same name, its script sent along); any other starts a new one.
 * The screen reads it every frame; the writer runs on {@code worker}.
 */
public final class BuildSession {
    private final ModuleWriter writer;
    private final ModuleEngine engine;
    private final Executor worker;
    private final Executor client;
    private final LongSupplier clock;

    private String request = "";
    private boolean change;
    private long sentAt = BuildView.NEVER;
    private @Nullable BuildRun run;
    private volatile ModuleWriter.@Nullable Result result;
    /** The ready module a change builds on, and its name. */
    private ModuleWriter.@Nullable Previous previous;
    private @Nullable String moduleName;
    private boolean on;
    private long onAt = BuildView.NEVER;
    private @Nullable String refused;
    private boolean dismissed;
    private List<BuildRun.Timed> events = List.of();
    private long[] shown = new long[0];

    public BuildSession(ModuleWriter.Model model, ModuleEngine engine, Executor worker, Executor client, LongSupplier clock) {
        this.writer = new ModuleWriter(model, engine, client);
        this.engine = engine;
        this.worker = worker;
        this.client = client;
        this.clock = clock;
    }

    /**
     * Builds {@code text}: a change to the ready module when there is one, else a new module. Ignored (false) while a
     * build runs or when there are no words.
     */
    public synchronized boolean send(String text) {
        String words = text.strip();
        if (words.isEmpty() || this.building() || this.engine.unavailable() != null) {
            return false;
        }
        ModuleWriter.Result last = this.result;
        BuildRun lastRun = this.run;
        boolean changing = lastRun != null && lastRun.outcome() == BuildRun.Outcome.READY && last != null
                && last.script() != null && last.plan() != null;
        this.previous = changing ? new ModuleWriter.Previous(last.script(), last.plan()) : null;
        if (!changing) {
            this.moduleName = null;
        }
        this.change = changing;
        this.request = words;
        this.sentAt = this.clock.getAsLong();
        this.on = false;
        this.onAt = BuildView.NEVER;
        this.refused = null;
        this.dismissed = false;
        this.result = null;
        this.events = List.of();
        this.shown = new long[0];
        BuildRun next = new BuildRun(this.clock);
        this.run = next;
        ModuleWriter.Previous before = this.previous;
        String oldName = this.moduleName;
        this.worker.execute(() -> {
            ModuleWriter.Result made = this.writer.build(next, words, before);
            synchronized (this) {
                if (this.run != next) {
                    return;
                }
                this.result = made;
                ModuleEngine.Installed installed = next.outcome() == BuildRun.Outcome.READY ? installed(next) : null;
                if (installed != null) {
                    this.moduleName = installed.name();
                    if (oldName != null && !oldName.equals(installed.name())) {
                        this.client.execute(() -> this.engine.remove(oldName)); // a change that renamed it
                    }
                }
            }
        });
        return true;
    }

    private static ModuleEngine.@Nullable Installed installed(BuildRun run) {
        List<BuildRun.Timed> all = run.events();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).event() instanceof BuildRun.Event.Ended ended) {
                return ended.installed();
            }
        }
        return null;
    }

    /** True while the writer is still at it. */
    public synchronized boolean building() {
        return this.run != null && this.run.outcome() == null && !this.run.cancelled();
    }

    /** What the screen shows at {@code now}. */
    public synchronized BuildView view(long now) {
        if (this.run == null) {
            return BuildView.at(List.of(), new long[0], now);
        }
        List<BuildRun.Timed> latest = this.run.events();
        if (latest.size() != this.events.size()) {
            this.events = latest;
            this.shown = StepPacer.schedule(latest);
        }
        return BuildView.at(this.events, this.shown, now);
    }

    /** Switches the ready module on (client thread); false when it can't come on here, with {@link #refused()} saying why. */
    public synchronized boolean switchOn() {
        BuildView view = this.view(this.clock.getAsLong());
        if (view.installed == null || this.on) {
            return false;
        }
        this.refused = this.engine.setOn(view.installed.name(), true);
        if (this.refused != null) {
            return false;
        }
        this.on = true;
        this.onAt = this.clock.getAsLong();
        return true;
    }

    /** "Not now": the module stays saved and off; the next visit starts a new one. */
    public synchronized void dismiss() {
        this.dismissed = true;
    }

    /** Stops a running build: nothing more is shown or installed from it. */
    public synchronized void cancel() {
        if (this.run != null && this.run.outcome() == null) {
            this.run.cancel();
        }
    }

    /** Whether the screen should show this conversation again, or start a new one. */
    public synchronized boolean worthReopening() {
        if (this.run == null) {
            return false;
        }
        if (this.building()) {
            return true;
        }
        return this.run.outcome() == BuildRun.Outcome.READY && !this.on && !this.dismissed;
    }

    public synchronized boolean started() {
        return this.run != null;
    }

    public synchronized String request() {
        return this.request;
    }

    /** True when the current build changes an earlier module. */
    public synchronized boolean change() {
        return this.change;
    }

    public synchronized long sentAt() {
        return this.sentAt;
    }

    public synchronized boolean on() {
        return this.on;
    }

    public synchronized long onAt() {
        return this.onAt;
    }

    /** Why the last Switch on didn't, or null. */
    public synchronized @Nullable String refused() {
        return this.refused;
    }

    /** Why nothing can be built right now, or null. */
    public @Nullable String unavailable() {
        return this.engine.unavailable();
    }

    /** The last script the build left (ready or not), or null. */
    public @Nullable String script() {
        ModuleWriter.Result made = this.result;
        if (made != null && made.script() != null) {
            return made.script();
        }
        synchronized (this) {
            return this.events.isEmpty() ? null : BuildView.at(this.events, this.shown, Long.MAX_VALUE - 1).script;
        }
    }
}
