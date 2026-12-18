package com.mentalfrostbyte.jello.ai.api;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link JelloAi#IDLE} and the installed-engine slot: idle, empty, every job refused. Settings are kept in memory so
 * settings pages work before the engine is installed.
 */
final class IdleJelloAi implements JelloAi {
    /** Null means {@link JelloAi#IDLE} (not referenced here, to avoid a class-init cycle). */
    static volatile @Nullable JelloAi installed;
    /** The built-in engine, which {@link JelloAi#install install(null)} goes back to; null until it starts. */
    static volatile @Nullable JelloAi builtIn;

    private final AiSettings settings = new AiSettings();

    private static String reason() {
        return JelloText.t("ai.engine.notRunning", "Jello AI is not running");
    }

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public @Nullable String unavailableReason() {
        return reason();
    }

    @Override
    public boolean legit() {
        return false;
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
    public StartResult start(JobSpec spec, Origin origin) {
        return StartResult.refused(reason());
    }

    @Override
    public StartResult enqueue(JobSpec spec, Origin origin) {
        return StartResult.refused(reason());
    }

    @Override
    public StartResult start(JobSpec spec) {
        return StartResult.refused(reason());
    }

    @Override
    public StartResult enqueue(JobSpec spec) {
        return StartResult.refused(reason());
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
    }

    @Override
    public RouteView previewRoute() {
        return RouteView.NONE;
    }

    @Override
    public @Nullable JobSpec previewSpec() {
        return null;
    }

    @Override
    public StartResult goPreview() {
        return StartResult.refused(reason());
    }

    @Override
    public StartResult queuePreview() {
        return StartResult.refused(reason());
    }

    @Override
    public void cancelPreview() {
    }

    @Override
    public Estimate estimate(JobSpec spec) {
        return Estimate.UNKNOWN;
    }

    @Override
    public List<QueuedJob> queue() {
        return List.of();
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
    }

    @Override
    public List<JobRecord> history() {
        return List.of();
    }

    @Override
    public StartResult runAgain(long recordId) {
        return StartResult.refused(reason());
    }

    @Override
    public Known known(String blockId) {
        return Known.NONE;
    }

    @Override
    public Map<String, Known> known(List<String> blockIds) {
        Map<String, Known> out = new LinkedHashMap<>();
        for (String id : blockIds) {
            out.put(id, Known.NONE);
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
        return List.of(
                new EngineCard(AiSettings.Engine.JELLO_AI, "Jello AI", null, true, EngineCard.State.STANDBY, 0, 0, -1, 0),
                new EngineCard(AiSettings.Engine.BARITONE, "Baritone", null, false, EngineCard.State.NOT_INSTALLED, 0, 0, -1, 0));
    }

    @Override
    public EngineCard.Assignment assignment(EngineCard.Capability capability) {
        EngineCard.Doer without = switch (capability) {
            case GOTO, MINE, AREA -> EngineCard.Doer.JELLO_AI;
            case BUILD -> EngineCard.Doer.PRINTER;
            case FARM, ELYTRA, CONSOLE -> EngineCard.Doer.NOBODY;
        };
        return new EngineCard.Assignment(without, without);
    }

    @Override
    public Permission permission(Permission.Activity activity) {
        return Permission.ALLOWED;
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
