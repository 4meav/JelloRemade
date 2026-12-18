package com.mentalfrostbyte.jello.gui.impl.jello.replay;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.ActionButton;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.FilterChips;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloCardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayPlayback;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayTime;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Controls of the running replay: play/pause, a timeline you can click to seek (forward is quick; backward restarts
 * the replay and fast-forwards), +-10 s, speed 0.25x to 4x, and Exit. Esc returns to the free camera.
 */
public class ReplayControlsScreen extends JelloCardScreen {
    public static final int WIDTH = 760;
    public static final int HEIGHT = 340;
    private static final float[] SPEEDS = ReplayPlayback.SPEEDS;

    private final ActionButton playPause;
    private final FilterChips speed;

    public ReplayControlsScreen() {
        super("ReplayControls", JelloText.t("screens.replay.controls.title", "Replay"), WIDTH, HEIGHT, 0);
        ReplayPlayback.Session session = ReplayPlayback.current();
        this.card.subtitle = session == null ? "" : session.name();
        int w = this.card.getWidthA();
        int h = this.card.getHeightA();

        this.card.addToList(new Labels(this.card));
        this.card.addToList(new Timeline(this.card, "timeline", 30, 90, w - 60, 40));

        int y = 170;
        this.card.addToList(this.playPause = new ActionButton(this.card, "playPause", 30, y, 150, 44, ActionButton.BLUE, JelloText.t("screens.replay.pause", "Pause")));
        this.playPause.onClick((screen, button) -> ReplayPlayback.togglePause());
        ActionButton back = new ActionButton(this.card, "back", 192, y, 100, 44, ActionButton.GREY, "-10 s");
        back.onClick((screen, button) -> ReplayPlayback.seekBy(-10_000));
        this.card.addToList(back);
        ActionButton forward = new ActionButton(this.card, "forward", 304, y, 100, 44, ActionButton.GREY, "+10 s");
        forward.onClick((screen, button) -> ReplayPlayback.seekBy(10_000));
        this.card.addToList(forward);
        ActionButton exit = new ActionButton(this.card, "exit", w - 30 - 150, y, 150, 44, ActionButton.RED, JelloText.t("screens.replay.exit", "Exit replay"));
        exit.onClick((screen, button) -> {
            this.close();
            ReplayPlayback.stop();
        });
        this.card.addToList(exit);

        List<String> labels = new ArrayList<>();
        for (float s : SPEEDS) {
            labels.add(speedLabel(s));
        }
        int current = 2;
        if (session != null) {
            for (int i = 0; i < SPEEDS.length; i++) {
                if (SPEEDS[i] == session.speed()) {
                    current = i;
                }
            }
        }
        this.card.addToList(this.speed = FilterChips.small(this.card, "speed", 100, y + 70, labels, current, index -> ReplayPlayback.setSpeed(SPEEDS[index])));
    }

    private static String speedLabel(float speed) {
        return speed == Math.rint(speed) ? String.format(Locale.ROOT, "%dx", (int) speed) : String.format(Locale.ROOT, "%sx", speed);
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        ReplayPlayback.Session session = ReplayPlayback.current();
        if (session == null) {
            // The replay ended (left through the pause menu, or the connection closed).
            this.close();
            return;
        }
        this.playPause.restyle(session.paused() ? JelloText.t("screens.replay.play", "Play") : JelloText.t("screens.replay.pause", "Pause"), session.paused() ? ActionButton.BLUE : ActionButton.GREY);
        for (int i = 0; i < SPEEDS.length; i++) {
            if (SPEEDS[i] == session.speed()) {
                this.speed.select(i);
            }
        }
    }

    private static final class Labels extends Element {
        Labels(CustomGuiScreen parent) {
            super(parent, "labels", 0, 0, parent.getWidthA(), parent.getHeightA(), false);
            this.setListening(false);
        }

        @Override
        public void draw(float partialTicks) {
            ReplayPlayback.Session s = ReplayPlayback.current();
            if (s == null) {
                return;
            }
            String state = s.seeking() ? JelloText.t("screens.replay.seeking", "Seeking...") : s.finished() ? JelloText.t("screens.replay.end", "End of replay") : s.paused() ? JelloText.t("screens.replay.paused", "Paused") : JelloText.t("screens.replay.playing", "Playing");
            RenderUtil.drawString(ResourceRegistry.JelloLightFont25, this.xA + 30, this.yA + 30,
                    ReplayTime.format(s.positionMs()) + " / " + ReplayTime.format(s.durationMs()),
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.8F * partialTicks));
            RenderUtil.drawString(ResourceRegistry.JelloLightFont14, this.xA + 30, this.yA + 62, state,
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.5F * partialTicks));
            JelloDraw.note(this.xA + 30, this.yA + 170 + 70 + 4, JelloText.t("screens.replay.speed", "Speed"), partialTicks);
            JelloDraw.note(this.xA + 30, this.yA + this.heightA - 36,
                    JelloText.t("screens.replay.hint", "Esc: back to the camera. Seeking back restarts the replay and fast-forwards, which takes a moment."), partialTicks);
            super.draw(partialTicks);
        }
    }

    /** Click anywhere on the bar to jump there. */
    private static final class Timeline extends Element {
        Timeline(CustomGuiScreen parent, String name, int x, int y, int width, int height) {
            super(parent, name, x, y, width, height, false);
        }

        @Override
        public boolean onClick(int mouseX, int mouseY, int mouseButton) {
            boolean consumed = super.onClick(mouseX, mouseY, mouseButton);
            ReplayPlayback.Session s = ReplayPlayback.current();
            if (s != null && mouseButton == 0 && s.durationMs() > 0) {
                float fraction = Math.max(0.0F, Math.min(1.0F, (mouseX - this.method13271()) / (float) this.widthA));
                ReplayPlayback.seekTo(Math.round(fraction * s.durationMs()));
            }
            return consumed;
        }

        @Override
        public void draw(float partialTicks) {
            ReplayPlayback.Session s = ReplayPlayback.current();
            if (s == null) {
                return;
            }
            float fraction = s.durationMs() <= 0 ? 0.0F : Math.min(1.0F, s.positionMs() / (float) s.durationMs());
            float barY = this.yA + this.heightA / 2.0F - 1.0F;
            JelloDraw.bar(this.xA, barY, this.widthA, fraction, JelloDraw.BLUE, partialTicks);
            float knobX = this.xA + this.widthA * fraction;
            RenderUtil.drawCircle(knobX, barY + 1.5F, 16.0F, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks));
            RenderUtil.drawCircle(knobX, barY + 1.5F, 11.0F, RenderUtil2.applyAlpha(JelloDraw.BLUE, partialTicks));
            super.draw(partialTicks);
        }
    }
}
