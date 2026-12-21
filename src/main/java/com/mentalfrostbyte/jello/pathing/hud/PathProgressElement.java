package com.mentalfrostbyte.jello.pathing.hud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.render.AiHud;
import com.mentalfrostbyte.jello.ai.render.AiHudCard;
import com.mentalfrostbyte.jello.ai.render.AiHudWords;
import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import org.jspecify.annotations.Nullable;

/**
 * {@code pathing.progress}: goal, state line (distance, ETA or the session's message) and a progress bar, in the Jello
 * notification style (dark rounded panel, shadow, Jello Light fonts). While Jello AI has a job (or just finished one) it
 * is the Jello AI card instead ({@link AiHudCard}, HUD boards 20 to 26), under the TabGUI on the left, and under MiniMap 2
 * when the two would overlap.
 */
final class PathProgressElement implements SigmaHudElement {
    private static final int WIDTH = 190;
    private static final int HEIGHT = 44;
    private static final int PADDING = 8;
    private static final int TOP = 300;

    PathProgressElement() {
        // B5-AI-UX: Jello AI's toasts, guide box, preview bar, keys and world overlay come up with the pathing HUD.
        AiHud.install();
    }

    @Override
    public String id() {
        return "pathing.progress";
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.TOP_LEFT;
    }

    @Override
    public int defaultOffsetX() {
        return this.place()[0];
    }

    @Override
    public int defaultOffsetY() {
        return this.place()[1];
    }

    private int[] place() {
        MiniMap map = Client.getInstance().moduleManager == null ? null : Client.getInstance().moduleManager.getModuleByClass(MiniMap.class);
        int[] area = map != null && map.isEnabled() ? map.hudArea() : null;
        if (area == null) {
            return new int[]{HudColumn.X, TOP};
        }

        Size size = this.size();
        float scale = HudLayoutStore.scaleOf(this.id());
        return place(area, Math.round(size.width() * scale), Math.round(size.height() * scale), HudState.height());
    }

    /**
     * The default place {x, y} of a {@code w} by {@code h} card in a window {@code windowH} high: on the left at
     * {@link #TOP}, or below the map {x, y, width, height} where it would lie on it, or beside the map when there is no
     * room below. Used only until the player puts the card somewhere else.
     */
    static int[] place(int @Nullable [] map, int w, int h, int windowH) {
        int top = Math.max(0, Math.min(TOP, windowH - h));
        if (map == null || HudColumn.X >= map[0] + map[2] || HudColumn.X + w <= map[0] || top >= map[1] + map[3] || top + h <= map[1]) {
            return new int[]{HudColumn.X, TOP};
        }

        int below = map[1] + map[3] + HudColumn.GAP;
        return below + h <= windowH ? new int[]{HudColumn.X, below} : new int[]{map[0] + map[2] + HudColumn.GAP, TOP};
    }

    @Override
    public Size size() {
        AiHudWords.Card card = AiHudCard.current();
        return card != null ? new Size(AiHudCard.W, AiHudCard.height(card)) : new Size(WIDTH, HEIGHT);
    }

    @Override
    public boolean isVisible() {
        return AiHudCard.current() != null || PathingHud.shown() != null && !PathingHud.pillCovers();
    }

    @Override
    public void render(float partialTicks) {
        long probe = com.mentalfrostbyte.jello.ai.dev.PerfProbe.start(); // TODO(release-remove)
        try {
            renderBody(partialTicks);
        } finally {
            com.mentalfrostbyte.jello.ai.dev.PerfProbe.stop("ai.card", probe);
        }
    }

    private void renderBody(float partialTicks) {
        AiHudWords.Card card = AiHudCard.current();
        if (card != null) {
            var status = JelloAi.get().status();
            HudUx.frame(() -> AiHudCard.draw(card, status, AiHudCard.alpha(status)));
            return;
        }

        PathStatus status = PathingHud.shown();
        float alpha = PathingHud.lingerAlpha();
        String title = status == null ? JelloText.t("pathing.hud.goto", "Goto") : status.goal() == null ? status.process() : status.goal();
        String line = status == null ? JelloText.t("pathing.hud.noGoto", "No active goto") : stateLine(status);
        HudUx.frame(() -> {
            HudUx.darkCard(0.0F, 0.0F, WIDTH, HEIGHT, alpha);
            HudUx.textFit(HudUx.LIGHT20, PADDING, PADDING - 2, title, WIDTH - PADDING * 2, HudLook.alpha(0xFFFFFF, alpha));
            HudUx.textFit(HudUx.LIGHT14, PADDING, PADDING + HudUx.height(HudUx.LIGHT20) - 1, line, WIDTH - PADDING * 2,
                    HudLook.alpha(0xFFFFFF, alpha * 0.6F));

            float barY = HEIGHT - 6;
            float barWidth = WIDTH - PADDING * 2;
            float radius = 0.0F;
            HudUx.round(PADDING, barY, barWidth, 2.0F, radius, HudLook.alpha(0xFFFFFF, alpha * 0.1F));
            if (status != null && status.progress() >= 0) {
                int fill = status.state() == PathStatus.State.FAILED ? 0xFFE0524F : 0xFF2E9DFF;
                HudUx.round(PADDING, barY, barWidth * status.progress(), 2.0F, radius, HudLook.alpha(fill, alpha));
            }
        });
    }

    static String stateLine(PathStatus status) {
        String state = switch (status.state()) {
            case PLANNING -> JelloText.t("pathing.hud.planning", "Planning");
            case PATHING -> status.process() == null || status.process().isBlank() ? JelloText.t("pathing.hud.pathing", "Pathing") : status.process();
            case PAUSED -> JelloText.t("pathing.hud.paused", "Paused");
            case PORTAL_TRANSIT -> JelloText.t("pathing.hud.portal", "Through the portal");
            case ARRIVED -> JelloText.t("pathing.hud.arrived", "Arrived");
            case FAILED -> JelloText.t("pathing.hud.failed", "Failed");
            case CANCELLED -> JelloText.t("pathing.hud.cancelled", "Cancelled");
            case GUIDING -> JelloText.t("pathing.hud.guide", "Guide");
            case IDLE -> JelloText.t("pathing.hud.idle", "Idle");
        };
        StringBuilder line = new StringBuilder(state);
        if (status.legs() > 1) {
            line.append(" · ").append(JelloText.t("pathing.hud.leg", "leg {0}/{1}", status.leg(), status.legs()));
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
            line.append(" · ").append(JelloText.t("pathing.hud.eta", "ETA {0}", eta));
        }
        return line.toString();
    }
}
