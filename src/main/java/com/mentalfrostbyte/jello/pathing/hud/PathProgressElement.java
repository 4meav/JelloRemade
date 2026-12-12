package com.mentalfrostbyte.jello.pathing.hud;

import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import org.newdawn.slick.TrueTypeFont;

import java.awt.Color;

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
        TrueTypeFont titleFont = ResourceRegistry.JelloLightFont20;
        TrueTypeFont lineFont = ResourceRegistry.JelloLightFont14;
        RenderUtil.drawRoundedRect(0.0F, 0.0F, WIDTH, HEIGHT, 10.0F, alpha);
        RenderUtil.drawRoundedRect(0.0F, 0.0F, WIDTH, HEIGHT, new Color(0.14F, 0.14F, 0.14F, alpha * 0.93F).getRGB());

        String title = status == null ? "Goto" : status.goal() == null ? status.process() : status.goal();
        RenderUtil.drawString(titleFont, PADDING, PADDING - 2, fit(titleFont, title, WIDTH - PADDING * 2), RenderUtil.applyAlpha(-1, alpha));
        String line = status == null ? "No active goto" : stateLine(status);
        RenderUtil.drawString(lineFont, PADDING, PADDING + titleFont.getHeight(title) - 1, fit(lineFont, line, WIDTH - PADDING * 2),
                RenderUtil.applyAlpha(-1, alpha * 0.6F));

        float barY = HEIGHT - 6;
        float barWidth = WIDTH - PADDING * 2;
        RenderUtil.drawRoundedRect(PADDING, barY, PADDING + barWidth, barY + 2, RenderUtil.applyAlpha(-1, alpha * 0.1F));
        if (status != null && status.progress() >= 0) {
            int fill = status.state() == PathStatus.State.FAILED ? 0xFFE0524F : 0xFF2E9DFF;
            RenderUtil.drawRoundedRect(PADDING, barY, PADDING + barWidth * status.progress(), barY + 2, RenderUtil.applyAlpha(fill, alpha));
        }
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

    /** Cuts {@code text} with an ellipsis to fit {@code width}. */
    static String fit(TrueTypeFont font, String text, float width) {
        if (font.getWidth(text) <= width) {
            return text;
        }
        String cut = text;
        while (cut.length() > 1 && font.getWidth(cut + "...") > width) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "...";
    }
}
