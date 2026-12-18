package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiListener;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.EngineCard;
import com.mentalfrostbyte.jello.ai.api.Estimate;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Known;
import com.mentalfrostbyte.jello.ai.api.LookTarget;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** A Jello AI that records starts, queues and previews, with rules, Legit and known counts set by the test. */
final class FakeJelloAi implements JelloAi {
    boolean available = true;
    @Nullable String unavailableReason = "Not in a world";
    boolean legit;
    final Map<Permission.Activity, Permission> permissions = new EnumMap<>(Permission.Activity.class);
    final Map<String, Integer> known = new HashMap<>();
    Estimate estimate = new Estimate(120, 2400, 130, 0, 0, true);
    /** Answers start and enqueue; null = accept. */
    @Nullable Function<JobSpec, StartResult> answer;

    final List<JobSpec> started = new ArrayList<>();
    final List<JobSpec> queued = new ArrayList<>();
    final List<JobSpec> previews = new ArrayList<>();
    @Nullable JobSpec previewing;
    int previewCancels;
    long nextId = 1;

    private final AiSettings settings = new AiSettings();

    @Override
    public boolean available() {
        return this.available;
    }

    @Override
    public @Nullable String unavailableReason() {
        return this.available ? null : this.unavailableReason;
    }

    @Override
    public boolean legit() {
        return this.legit;
    }

    @Override
    public AiStatus status() {
        return AiStatus.IDLE;
    }

    @Override
    public RouteView route() {
        return RouteView.NONE;
    }

    @Override
    public void addListener(AiListener listener) {
    }

    @Override
    public void removeListener(AiListener listener) {
    }

    @Override
    public StartResult start(JobSpec spec) {
        StartResult answer = this.answer != null ? this.answer.apply(spec) : null;
        if (answer != null) {
            return answer;
        }
        this.started.add(spec);
        return new StartResult(StartResult.Outcome.STARTED, this.nextId++, null, null);
    }

    @Override
    public StartResult enqueue(JobSpec spec) {
        StartResult answer = this.answer != null ? this.answer.apply(spec) : null;
        if (answer != null) {
            return answer;
        }
        this.queued.add(spec);
        return new StartResult(StartResult.Outcome.QUEUED, this.nextId++, null, null);
    }

    @Override
    public void pause() {
    }

    @Override
    public void resume() {
    }

    @Override
    public void togglePause() {
    }

    @Override
    public boolean isPaused() {
        return false;
    }

    @Override
    public void stop() {
    }

    @Override
    public void skipToNext() {
    }

    @Override
    public boolean choose(AiChoice choice) {
        return false;
    }

    @Override
    public boolean stashNow() {
        return false;
    }

    @Override
    public void dismiss() {
    }

    @Override
    public void preview(JobSpec spec) {
        this.previews.add(spec);
        this.previewing = spec;
    }

    @Override
    public RouteView previewRoute() {
        return RouteView.NONE;
    }

    @Override
    public @Nullable JobSpec previewSpec() {
        return this.previewing;
    }

    @Override
    public StartResult goPreview() {
        return StartResult.refused("not here");
    }

    @Override
    public StartResult queuePreview() {
        return StartResult.refused("not here");
    }

    @Override
    public void cancelPreview() {
        this.previewing = null;
        this.previewCancels++;
    }

    @Override
    public Estimate estimate(JobSpec spec) {
        return this.estimate;
    }

    @Override
    public List<QueuedJob> queue() {
        List<QueuedJob> jobs = new ArrayList<>();
        for (int i = 0; i < this.queued.size(); i++) {
            jobs.add(new QueuedJob(i + 1, this.queued.get(i), 0));
        }
        return jobs;
    }

    @Override
    public boolean removeQueued(long id) {
        return false;
    }

    @Override
    public boolean moveQueued(long id, int index) {
        return false;
    }

    @Override
    public void clearQueue() {
        this.queued.clear();
    }

    @Override
    public List<JobRecord> history() {
        return List.of();
    }

    @Override
    public StartResult runAgain(long recordId) {
        return StartResult.refused("not here");
    }

    @Override
    public Known known(String blockId) {
        int count = this.known.getOrDefault(blockId, 0);
        return count == 0 ? Known.NONE : new Known(count, null, 10, this.legit);
    }

    @Override
    public Map<String, Known> known(List<String> blockIds) {
        Map<String, Known> out = new LinkedHashMap<>();
        for (String id : blockIds) {
            out.put(id, this.known(id));
        }
        return out;
    }

    @Override
    public @Nullable LookTarget lookTarget(int maxDistance) {
        return null;
    }

    @Override
    public AiSettings settings() {
        return this.settings;
    }

    @Override
    public List<EngineCard> engines() {
        return List.of();
    }

    @Override
    public EngineCard.Assignment assignment(EngineCard.Capability capability) {
        return new EngineCard.Assignment(EngineCard.Doer.JELLO_AI, EngineCard.Doer.JELLO_AI);
    }

    @Override
    public Permission permission(Permission.Activity activity) {
        return this.permissions.getOrDefault(activity, Permission.ALLOWED);
    }

    @Override
    public void answerServer(boolean allow) {
    }

    @Override
    public void acknowledgeRules(boolean dontAskAgain) {
    }

    @Override
    public boolean execute(String line) {
        return false;
    }

    @Override
    public List<String> complete(String partial) {
        return List.of();
    }
}
