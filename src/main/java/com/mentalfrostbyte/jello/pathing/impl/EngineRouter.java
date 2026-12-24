package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.pathing.ai.JelloAiBackend;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Picks the engine for each pathing call (plan 5): Jello AI, Baritone when installed and chosen, or guide mode.
 * Holds the backends; each is made on first use. Settings › Engine applies to the next call.
 */
final class EngineRouter {
    /** What a call does: walking (goto, follow, explore), digging and building (mine, clearArea, a schematic), or Baritone-only work. */
    enum Work {
        WALK, DIG, BARITONE_ONLY,
        /** Farming: Baritone's farm when Baritone is there, else Jello AI's (CR-B5-AI-FARM). */
        FARM
    }

    /** The engine for a call, or why there is none ({@code backend} null). {@code notice}: tell the user once. */
    record Pick(@Nullable PathingBackend backend, @Nullable String refusal, @Nullable String notice) {
        static Pick of(PathingBackend backend) {
            return new Pick(backend, null, null);
        }

        static Pick refuse(String why) {
            return new Pick(null, why, null);
        }
    }

    static String legitGuide() {
        return JelloText.t("pathing.router.legitGuide", "Jello Legit keeps automation off on this server: follow the arrow.");
    }

    private final PathingConfig config;
    private final BaritoneProbe.Result probe;
    private final Function<PathingBackend, PathingBackend.Events> events;
    private boolean ownRendering;
    private @Nullable PathingBackend baritone;
    private boolean baritoneTried;
    private @Nullable JelloAiBackend jello;
    private @Nullable FallbackPathing guide;
    private @Nullable FallbackPathing legitGuide;
    private boolean warnedMissing;

    EngineRouter(PathingConfig config, BaritoneProbe.Result probe, Function<PathingBackend, PathingBackend.Events> events) {
        this.config = config;
        this.probe = probe;
        this.events = events;
    }

    // ---- the backends ----

    /** Baritone, made on first use; null when it is not installed or failed to start. */
    @Nullable PathingBackend baritone() {
        if (!this.baritoneTried && this.probe.usable()) {
            this.baritoneTried = true;
            try {
                // Reflective, so this always-loaded class never links against baritone.* (plan D10).
                PathingBackend created = (PathingBackend) Class.forName("com.mentalfrostbyte.jello.pathing.baritone.BaritoneFactory")
                        .getMethod("create", String.class, PathingConfig.class)
                        .invoke(null, this.probe.version(), this.config);
                created.setEvents(this.events.apply(created));
                created.setOwnRendering(this.ownRendering);
                this.baritone = created;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                Client.logger.error("Baritone is loaded but Sigma could not start it", e);
            }
        }
        return this.baritone;
    }

    boolean baritoneUsable(boolean legit) {
        return !legit && this.probe.usable() && (!this.baritoneTried || this.baritone != null);
    }

    JelloAiBackend jello() {
        if (this.jello == null) {
            this.jello = new JelloAiBackend();
            this.jello.setEvents(this.events.apply(this.jello));
        }
        return this.jello;
    }

    FallbackPathing guide(boolean legit) {
        if (legit) {
            if (this.legitGuide == null) {
                this.legitGuide = new FallbackPathing(legitGuide(), this.config, false);
                this.legitGuide.setEvents(this.events.apply(this.legitGuide));
                this.legitGuide.setOwnRendering(this.ownRendering);
            }
            return this.legitGuide;
        }
        if (this.guide == null) {
            String reason = this.probe.usable() ? JelloText.t("pathing.router.failedStart", "Baritone failed to start; see the log. Goto uses guide mode.") : this.probe.reason();
            this.guide = new FallbackPathing(reason == null ? JelloText.t("pathing.router.guideMode", "Guide mode") : reason, this.config, true);
            this.guide.setEvents(this.events.apply(this.guide));
            this.guide.setOwnRendering(this.ownRendering);
        }
        return this.guide;
    }

    /** Every backend made so far, for ticking and shutdown. */
    List<PathingBackend> created() {
        List<PathingBackend> out = new ArrayList<>(3);
        for (PathingBackend b : new PathingBackend[]{this.jello, this.baritone, this.guide, this.legitGuide}) {
            if (b != null) {
                out.add(b);
            }
        }
        return out;
    }

    // ---- choosing ----

    /** True when Baritone is the engine for walking and digging (Settings › Engine), and it is there. */
    boolean baritoneChosen(boolean legit) {
        if (!this.baritoneUsable(legit)) {
            return false;
        }
        AiSettings settings = JelloAi.get().settings();
        return settings.engine() == AiSettings.Engine.BARITONE
                || settings.engine() == AiSettings.Engine.AUTO && settings.preferBaritone();
    }

    Pick pick(Work work, boolean legit) {
        if (work == Work.BARITONE_ONLY) {
            PathingBackend b = this.baritoneUsable(legit) ? this.baritone() : null;
            return b != null ? Pick.of(b) : Pick.refuse(JelloText.t("ai.router.needsBaritone", "Needs the Baritone add-on"));
        }
        if (work == Work.FARM) {
            return this.pickFarm(legit);
        }
        if (this.baritoneChosen(legit)) {
            PathingBackend b = this.baritone();
            if (b != null) {
                return Pick.of(b);
            }
        }
        return this.pickJello(work, legit);
    }

    /** For a schematic: the engine picked for those; Baritone only while it is there. */
    Pick pickBuild(boolean legit) {
        if (this.buildsWithBaritone(legit)) {
            PathingBackend b = this.baritone();
            if (b != null) {
                return Pick.of(b);
            }
        }
        return this.pickJello(Work.DIG, legit);
    }

    /** Jello AI, whatever is picked for building: only it gets a build's materials. */
    Pick pickGather(boolean legit) {
        return this.pickJello(Work.DIG, legit);
    }

    private boolean buildsWithBaritone(boolean legit) {
        return switch (this.config.buildEngine()) {
            case AUTO -> this.baritoneChosen(legit);
            case JELLO -> false;
            case BARITONE -> this.baritoneUsable(legit);
        };
    }

    /** The engine a schematic would be built with now, by name. */
    String nameForBuild(boolean legit) {
        return this.buildsWithBaritone(legit) || !JelloAi.get().available() && this.baritoneUsable(legit)
                ? "Baritone " + this.probe.version() : this.jello().name();
    }

    private Pick pickJello(Work work, boolean legit) {
        JelloAi ai = JelloAi.get();
        String notice = null;
        if (!legit && ai.settings().engine() == AiSettings.Engine.BARITONE && !this.warnedMissing) {
            this.warnedMissing = true;
            notice = JelloText.t("ai.router.baritoneMissing", "Baritone is not installed, so Jello AI does this");
        }
        if (!ai.available()) {
            // No Jello AI (it failed to start): what W1 did before.
            PathingBackend b = this.baritoneUsable(legit) ? this.baritone() : null;
            return b != null ? Pick.of(b) : work == Work.WALK ? Pick.of(this.guide(legit))
                    : Pick.refuse(JelloText.t("ai.router.noEngine", "Jello AI is not running"));
        }
        Permission permission = ai.permission(work == Work.DIG ? Permission.Activity.MINE : Permission.Activity.WALK);
        return switch (permission.value()) {
            case ALLOWED, AGAINST_RULES -> new Pick(this.jello(), null, notice);
            case GUIDE_ONLY -> work == Work.WALK ? Pick.of(this.guide(true))
                    : Pick.refuse(JelloText.t("ai.router.digOff", "Mining is off on this server: its rules ban bots"));
            case OFF -> Pick.refuse(JelloText.t("ai.router.digOff", "Mining is off on this server: its rules ban bots"));
            case ASK, WARN -> work == Work.WALK
                    ? new Pick(this.guide(legit), null, JelloText.t("ai.router.answerFirst",
                    "Open Jello AI and answer the question about this server's rules; until then, follow the arrow."))
                    : Pick.refuse(JelloText.t("ai.router.answerFirstDig",
                    "Open Jello AI and answer the question about this server's rules first"));
        };
    }

    /** Baritone's farm when it is there; without it Jello AI's, as this server's rules for farming allow. */
    private Pick pickFarm(boolean legit) {
        PathingBackend b = this.baritoneUsable(legit) ? this.baritone() : null;
        if (b != null) {
            return Pick.of(b);
        }
        JelloAi ai = JelloAi.get();
        if (!ai.available()) {
            return Pick.refuse(JelloText.t("ai.router.noEngine", "Jello AI is not running"));
        }
        return switch (ai.permission(Permission.Activity.FARM).value()) {
            case ALLOWED, AGAINST_RULES -> Pick.of(this.jello());
            case GUIDE_ONLY, OFF -> Pick.refuse(JelloText.t("ai.router.farmOff", "Farming is off on this server: its rules ban bots"));
            case ASK, WARN -> Pick.refuse(JelloText.t("ai.router.answerFirstDig",
                    "Open Jello AI and answer the question about this server's rules first"));
        };
    }

    /** Whether the router can move the player at all (plan 5: true with Jello AI, with no Baritone). */
    boolean canMove(boolean legit) {
        if (this.baritoneChosen(legit)) {
            return true;
        }
        JelloAi ai = JelloAi.get();
        if (!ai.available()) {
            return this.baritoneUsable(legit);
        }
        Permission.Value walk = ai.permission(Permission.Activity.WALK).value();
        return walk == Permission.Value.ALLOWED || walk == Permission.Value.AGAINST_RULES;
    }

    /** The engine a walk would use now, by name: "Jello AI 1.0", "Baritone 1.20.0" or "Guide". */
    String nameForWalk(boolean legit) {
        if (this.baritoneChosen(legit)) {
            return "Baritone " + this.probe.version();
        }
        if (this.canMove(legit)) {
            return JelloAi.get().available() ? this.jello().name() : "Baritone " + this.probe.version();
        }
        return JelloText.t("pathing.router.guide", "Guide");
    }

    /** Why the router cannot move the player; null when it can. */
    @Nullable String whyNot(boolean legit) {
        if (this.canMove(legit)) {
            return null;
        }
        JelloAi ai = JelloAi.get();
        if (!ai.available()) {
            return legit ? legitGuide() : this.probe.reason();
        }
        return switch (ai.permission(Permission.Activity.WALK).value()) {
            case GUIDE_ONLY, OFF -> legitGuide();
            default -> JelloText.t("ai.router.answerFirst",
                    "Open Jello AI and answer the question about this server's rules; until then, follow the arrow.");
        };
    }

    /** The {@code .b} line: Jello AI's grammar words go to Jello AI unless Baritone is chosen; the rest to Baritone. */
    @Nullable PathingBackend forCommand(String command, boolean legit) {
        boolean jelloWord = JelloAiBackend.understands(command);
        if (this.baritoneChosen(legit) || !jelloWord) {
            PathingBackend b = this.baritoneUsable(legit) ? this.baritone() : null;
            if (b != null) {
                return b;
            }
        }
        return jelloWord && JelloAi.get().available() ? this.jello() : null;
    }

    /** Ticks every backend made so far; Baritone not while Jello Legit keeps it off. */
    void tick(boolean legit) {
        for (PathingBackend b : this.created()) {
            if (b != this.baritone || !legit) {
                b.tick();
            }
        }
    }

    void setOwnRendering(boolean ownRendering) {
        this.ownRendering = ownRendering;
        for (PathingBackend b : this.created()) {
            b.setOwnRendering(ownRendering);
        }
    }

    void shutdown() {
        for (PathingBackend b : this.created()) {
            b.shutdown();
        }
    }
}
