package com.mentalfrostbyte.jello.pathing.hud;

import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * W1's HUD elements (C8): {@code pathing.progress} (goal, state, distance, ETA, progress bar) and {@code pathing.arrow}
 * (guide-mode arrow with distance). M6's HUD editor places and draws them.
 */
public final class PathingHud {
    /** How long the progress panel stays up after a goto ends. */
    static final long LINGER_MS = 4000;

    private static boolean registered;
    private static @Nullable PathStatus finished;
    private static long finishedAtMs;

    private PathingHud() {
    }

    public static void register(PathingService service) {
        if (registered) {
            return;
        }
        registered = true;
        service.addListener((previous, current) -> {
            if (previous.isActive() && !current.isActive()) {
                finished = current.state() == PathStatus.State.IDLE ? previous : current;
                finishedAtMs = Util.getMillis();
            } else if (current.isActive()) {
                finished = null;
            }
        });
        HudRegistry.register(new PathProgressElement());
        HudRegistry.register(new GuideArrowElement());
    }

    /** The active status, or the one that just ended (for {@link #LINGER_MS}); null when there is nothing to show. */
    static @Nullable PathStatus shown() {
        PathStatus status = PathingService.get().status();
        if (status.isActive()) {
            return status;
        }
        if (finished != null && Util.getMillis() - finishedAtMs < LINGER_MS) {
            return finished;
        }
        return null;
    }

    /** Fades the lingering panel out over its last half second. */
    static float lingerAlpha() {
        if (PathingService.get().status().isActive() || finished == null) {
            return 1.0F;
        }
        long left = LINGER_MS - (Util.getMillis() - finishedAtMs);
        return Math.max(0.0F, Math.min(1.0F, left / 500.0F));
    }

    static String distance(double blocks) {
        if (blocks < 0) {
            return "";
        }
        return blocks >= 10000 ? String.format(Locale.ROOT, "%.1fk m", blocks / 1000.0) : String.format(Locale.ROOT, "%,d m", Math.round(blocks));
    }

    static String duration(double ticks) {
        if (!(ticks > 0) || Double.isInfinite(ticks)) {
            return "";
        }
        long seconds = Math.round(ticks / 20.0);
        if (seconds >= 3600) {
            return seconds / 3600 + "h " + seconds % 3600 / 60 + "m";
        }
        return seconds >= 60 ? seconds / 60 + "m " + seconds % 60 + "s" : seconds + "s";
    }
}
