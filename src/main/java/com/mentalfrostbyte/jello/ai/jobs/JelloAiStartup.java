package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hooks.BreakHold;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.nio.file.Path;

/**
 * Starts Jello AI (AI-4): settings from {@code jello/ai/settings.json}, the engine as {@link JelloAi}'s built-in one,
 * its tick at the head of the player's tick, and a last tick after leaving a world so a running job ends.
 */
public final class JelloAiStartup {
    private static @Nullable JelloAiEngine engine;

    private JelloAiStartup() {
    }

    /** Once, from the client's startup (where the pathing service starts). {@code folder} is Jello's folder ({@link com.mentalfrostbyte.jello.util.JelloFolder#dir()}). */
    public static synchronized void start(Path folder) {
        if (engine != null) {
            return;
        }
        AiSettings settings = AiSettingsFile.load(folder.resolve("ai").resolve("settings.json"));
        JelloAiEngine created = new JelloAiEngine(settings);
        created.setHome(JelloAiEngine::homeIn);
        created.setFolder(folder.resolve("ai"));
        engine = created;
        com.mentalfrostbyte.jello.containersearch.ContainerCache.installForJelloAi();
        JelloAi.installBuiltIn(created);
        EventBus.register(new Ticker(created));
        BreakHold.add(created::breaking);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) {
                created.tickWithoutPlayer();
            }
        });
        com.mentalfrostbyte.jello.ai.report.AiReports reports = com.mentalfrostbyte.jello.ai.report.AiReports.start(folder.resolve("ai"), created);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            reports.closing();
            created.shutdown();
            reports.close();
        });
    }

    /** A job plans or works: no screen and no lost focus pauses the world ({@link JelloAiEngine#keepsWorldRunning}). */
    public static boolean keepsWorldRunning() {
        JelloAiEngine running = engine;
        return running != null && running.keepsWorldRunning();
    }

    /** The running engine; null before {@link #start}. */
    public static @Nullable JelloAiEngine engine() {
        return engine;
    }

    /** Ticks Jello AI at the head of the local player's tick, before the movement keys are read. */
    public static final class Ticker {
        private final JelloAiEngine engine;

        Ticker(JelloAiEngine engine) {
            this.engine = engine;
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.engine.tick();
        }

        /** A goal's log off, outside the tick. */
        @EventTarget
        public void onFrame(com.mentalfrostbyte.jello.event.impl.player.EventRunLoop event) {
            this.engine.frame();
        }
    }
}
