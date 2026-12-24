package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiListener;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.event.impl.game.action.EventMouse;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiFarmWords;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Objects;

/**
 * Jello AI's in-game parts (lane b5-ai-ux, AI-6), installed once with the pathing HUD: the toasts, the guide box, the
 * preview bar, the world overlay, and the keys the toasts and the preview take with no screen open. The card itself is
 * {@code pathing.progress} ({@link AiHudCard}).
 *
 * <p>Each toast comes once: safety stops and stuck jobs when the status first enters them (per job and reason), a finished
 * job once per record, a stash trip per event. The status is read every tick, so states set without an event (and an
 * engine installed late) are seen too; the listener moves to whichever engine {@link JelloAi#get()} returns.
 */
public final class AiHud {
    private static boolean installed;
    private static @Nullable JelloAi attached;
    private static AiStatus last = AiStatus.IDLE;
    private static long lastDoneId;

    private static final AiListener LISTENER = new AiListener() {
        @Override
        public void jobFinished(JobRecord record) {
            if (!(record.spec() instanceof JobSpec.Farm)) {
                done(record, null);
            }
        }

        /** A farm's numbers come with its DONE status, right after the record; the next job may start in the same tick. */
        @Override
        public void statusChanged(AiStatus previous, AiStatus current) {
            if (current.phase() == AiStatus.Phase.DONE && current.finished() != null && current.finished().spec() instanceof JobSpec.Farm) {
                AiFarmWords.follow(current);
                done(current.finished(), current.farming());
            }
        }

        @Override
        public void stashed(int items, JobSpec.Place place) {
            AiToasts.stashed(items, place);
        }

        @Override
        public void autoAnswered(long jobId, AiChoice choice, String why) {
            AiToasts.autoAnswered(jobId, choice, why);
        }
    };

    private AiHud() {
    }

    public static void install() {
        if (installed) {
            return;
        }

        installed = true;
        HudRegistry.register(new AiToasts());
        HudRegistry.register(new AiHudBars.Guide());
        HudRegistry.register(new AiHudBars.Preview());
        HudRegistry.register(new AiAreaPick());
        AiWorld.install();
        AiToasts.hookChat();
        EventBus.register(new Events());
    }

    private static void done(JobRecord record, AiStatus.@Nullable Farming farming) {
        if (record.id() != lastDoneId) {
            lastDoneId = record.id();
            if (record.spec() instanceof JobSpec.Farm) {
                AiToasts.farmed(record, farming);
            } else {
                AiToasts.done(record);
            }
        }
    }

    /** Once a tick: follow the installed engine, toast what changed, age the toasts. */
    static void watch() {
        JelloAi ai = JelloAi.get();
        if (ai != attached) {
            if (attached != null) {
                attached.removeListener(LISTENER);
            }

            ai.addListener(LISTENER);
            attached = ai;
            last = AiStatus.IDLE;
        }

        AiStatus now = ai.status();
        AiFarmWords.follow(now);
        if (now != last) {
            changed(last, now);
            last = now;
        }

        AiToasts.tick(now);
        AiTripStrip.tick();
        AiAreaPick.tick();
    }

    static void changed(AiStatus before, AiStatus now) {
        boolean sameJob = before.jobId() == now.jobId();
        switch (now.phase()) {
            case SAFETY_STOP -> {
                boolean same = sameJob && before.phase() == AiStatus.Phase.SAFETY_STOP && before.safetyStop() != null
                        && now.safetyStop() != null && before.safetyStop().reason() == now.safetyStop().reason();
                if (!same) {
                    AiToasts.safety(now);
                }
            }
            case STUCK -> {
                if (!sameJob || before.phase() != AiStatus.Phase.STUCK) {
                    AiToasts.stuck(now);
                }
            }
            case DONE -> {
                if (now.finished() != null && !Objects.equals(before.finished(), now.finished())) {
                    done(now.finished(), now.farming());
                }
            }
            default -> {
            }
        }
    }

    public static final class Events {
        @EventTarget
        public void onTick(EventUpdate event) {
            if (Minecraft.getInstance().player != null) {
                watch();
            }
        }

        /** The Trip strip with the Compass module off: it draws the compass itself while a trip runs. */
        @EventTarget
        public void onRender(EventRender2DOffset event) {
            AiTripStrip.withoutCompass();
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            // isPressed() is a key repeat; a block position marks a synthetic press
            if (event.isPressed() || event.getBlockPos() != null || Minecraft.getInstance().gui.screen() != null) {
                return;
            }

            if (AiAreaPick.key(event.getKey()) || AiToasts.key(event.getKey()) || AiHudBars.Preview.key(event.getKey())) {
                event.setCancelled(true);
            }
        }

        /** The wheel goes through what to do with a picked box instead of the hotbar. */
        @EventTarget
        public void onScroll(EventMouse event) {
            if (Minecraft.getInstance().gui.screen() == null && AiAreaPick.scroll(event.getScroll())) {
                event.setCancelled(true);
            }
        }

        /** Picking a corner: attack and use on a key of their own don't come through {@link #onKey} as clicks. */
        @EventTarget
        public void onClick(EventClick event) {
            if (event.getButton() != EventClick.Button.MID && AiAreaPick.click(event.getButton() == EventClick.Button.LEFT)) {
                event.setCancelled(true);
            }
        }
    }
}
