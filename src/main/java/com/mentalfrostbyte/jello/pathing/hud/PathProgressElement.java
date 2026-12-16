package com.mentalfrostbyte.jello.pathing.hud;

import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.pathing.PathStatus;


/**
 * {@code pathing.progress}: goal, state line (distance, ETA or the session's message) and a progress bar, in the Jello
 * notification style (dark rounded panel, shadow, Jello Light fonts).
 */
final class PathProgressElement implements SigmaHudElement {
    private static final int WIDTH = 190;
    private static final int HEIGHT = 44;
    private static final int PADDING = 8;

    @Override
    public String id() {
        return "pathing.progress";
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.TOP_CENTER;
    }

    @Override
    public Size size() {
        return new Size(WIDTH, HEIGHT);
    }

    @Override
    public boolean isVisible() {
        return PathingHud.shown() != null && !PathingHud.pillCovers();
    }

    @Override
    public void render(float partialTicks) {
        PathStatus status = PathingHud.shown();
        float alpha = PathingHud.lingerAlpha();
        String title = status == null ? "Goto" : status.goal() == null ? status.process() : status.goal();
        String line = status == null ? "No active goto" : stateLine(status);
        HudUx.frame(() -> {
            HudUx.darkCard(0.0F, 0.0F, WIDTH, HEIGHT, alpha);
            HudUx.textFit(HudUx.LIGHT20, PADDING, PADDING - 2, title, WIDTH - PADDING * 2, HudLook.alpha(0xFFFFFF, alpha));
            HudUx.textFit(HudUx.LIGHT14, PADDING, PADDING + HudUx.height(HudUx.LIGHT20) - 1, line, WIDTH - PADDING * 2,
                    HudLook.alpha(0xFFFFFF, alpha * 0.6F));

            float barY = HEIGHT - 6;
            float barWidth = WIDTH - PADDING * 2;
            float radius = HudLook.six() ? 1.0F : 0.0F;
            HudUx.round(PADDING, barY, barWidth, 2.0F, radius, HudLook.alpha(0xFFFFFF, alpha * 0.1F));
            if (status != null && status.progress() >= 0) {
                int fill = status.state() == PathStatus.State.FAILED ? 0xFFE0524F : 0xFF2E9DFF;
                HudUx.round(PADDING, barY, barWidth * status.progress(), 2.0F, radius, HudLook.alpha(fill, alpha));
            }
        });
    }

    static String stateLine(PathStatus status) {
        String state = switch (status.state()) {
            case PLANNING -> "Planning";
            case PATHING -> status.process() == null || status.process().isBlank() ? "Pathing" : status.process();
            case PAUSED -> "Paused";
            case PORTAL_TRANSIT -> "Through the portal";
            case ARRIVED -> "Arrived";
            case FAILED -> "Failed";
            case CANCELLED -> "Cancelled";
            case GUIDING -> "Guide";
            case IDLE -> "Idle";
        };
        StringBuilder line = new StringBuilder(state);
        if (status.legs() > 1) {
            line.append(" · leg ").append(status.leg()).append('/').append(status.legs());
        }
        if (status.message() != null && !status.message().isBlank()) {
            return line.append(" · ").append(status.message()).toString();
        }
        String distance = PathingHud.distance(status.distance());
        if (!distance.isEmpty() && status.isActive()) {
            line.append(" · ").append(distance);
        }
        String eta = PathingHud.duration(status.etaTicks());
        if (!eta.isEmpty() && status.isActive()) {
            line.append(" · ETA ").append(eta);
        }
        return line.toString();
    }
}
