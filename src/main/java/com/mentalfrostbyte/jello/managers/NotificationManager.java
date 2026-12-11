package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.SigmaHudPass;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
import org.newdawn.slick.opengl.Texture;
import team.sdhq.eventBus.annotations.EventTarget;

import java.awt.Color;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Bottom-right toasts (C7). F3's Phase 0 facade (constants, copy-on-write list, {@code send} overloads) plus the
 * upstream drawing, verbatim.
 * <p>
 * Changes from upstream {@code managers/NotificationManager} (f07acc6b):
 * <ul>
 *   <li>Drawn by {@code SigmaHudPass} after every {@code EventRender2DOffset} listener ({@link #render()}), not as a
 *       listener, so toasts stay on top; still skipped while the HUD is hidden (F1).</li>
 *   <li>Window size in Sigma units ({@code HudState}).</li>
 *   <li>The unused colour sampler {@code method31998} (never called upstream) is dropped.</li>
 *   <li>{@link #getAverageAnimation} returns 0 for no notifications (upstream NaN, cast to 0 by the caller).</li>
 * </ul>
 */
public class NotificationManager extends Manager {
    /** Upstream {@code field39922}: slide in/out time in ms. */
    public static final int ANIMATION_TIME = 200;
    /** Upstream {@code field39923}. */
    public static final int WIDTH = 340;
    /** Upstream {@code field39924}. */
    public static final int HEIGHT = 64;
    /** Upstream {@code field39925}. */
    public static final int BOTTOM_MARGIN = 10;
    /** Upstream {@code field39926}. */
    public static final int RIGHT_MARGIN = 10;
    /** Upstream {@code field39927}. */
    public static final int PADDING = 10;

    private final List<Notification> notifications = new CopyOnWriteArrayList<>();

    /**
     * Registers the tick listener and starts the HUD pass, which draws the notifications ({@link SigmaHudPass#init()}
     * is idempotent, so Client.start may call it too). Never throws.
     */
    @Override
    public void init() {
        super.init();
        try {
            SigmaHudPass.init();
        } catch (RuntimeException e) {
            Client.logger.error("Could not start the Sigma HUD pass", e);
        }
    }

    /**
     * Shows {@code notification}, or refreshes the one already shown with the same title: its timer is rewound to
     * just after the slide-in, and its text and icon are replaced.
     */
    public void send(Notification notification) {
        for (Notification shown : this.notifications) {
            if (shown.equals(notification)) {
                shown.time.setElapsedTime(Math.min(shown.time.getElapsedTime(), ANIMATION_TIME + 1));
                shown.desc = notification.desc;
                shown.repeatCount++;
                shown.icon = notification.icon;
                return;
            }
        }
        this.notifications.add(notification);
    }

    public void send(String title, String message) {
        this.send(new Notification(title, message));
    }

    public void send(String title, String message, int durationMs) {
        this.send(new Notification(title, message, durationMs));
    }

    /** C7: {@code send(title, message, icon, durationMs)}. */
    public void send(String title, String message, Texture icon, int durationMs) {
        this.send(new Notification(title, message, durationMs, icon));
    }

    public List<Notification> getNotifications() {
        return this.notifications;
    }

    /** 0 to 1: ease-out over the first {@code 1.4 * ANIMATION_TIME} ms, 1 while shown, ease-in over the last 200 ms. */
    public float getAnimation(Notification notification) {
        float elapsed = (float) Math.min(notification.time.getElapsedTime(), notification.showTime);
        if (!(elapsed < (float) ANIMATION_TIME * 1.4F)) {
            return !(elapsed > (float) notification.showTime - (float) ANIMATION_TIME)
                    ? 1.0F
                    : QuadraticEasing.easeInQuad(((float) notification.showTime - elapsed) / (float) ANIMATION_TIME, 0.0F, 1.0F, 1.0F);
        } else {
            return QuadraticEasing.easeOutQuad(elapsed / ((float) ANIMATION_TIME * 1.4F), 0.0F, 1.0F, 1.0F);
        }
    }

    /** Upstream {@code method31994}: mean animation of the first {@code count} notifications, used to stack them. */
    public float getAverageAnimation(int count) {
        if (count <= 0) {
            return 0.0F;
        }
        float sum = 0.0F;
        for (int i = 0; i < count && i < this.notifications.size(); i++) {
            sum += this.getAnimation(this.notifications.get(i));
        }
        return sum / (float) count;
    }

    /** Upstream {@code onRender(EventRender2DOffset)}, verbatim; called by {@code SigmaHudPass} inside the HUD frame. */
    public void render() {
        if (!HudState.isHudHidden()) {
            for (int var4 = 0; var4 < this.notifications.size(); var4++) {
                Notification notif = this.notifications.get(var4);
                float var6 = this.getAnimation(notif);
                int var7 = HudState.width() - RIGHT_MARGIN - (int) ((float) WIDTH * var6 * var6);
                int var8 = HudState.height()
                        - HEIGHT
                        - BOTTOM_MARGIN
                        - var4 * (int) ((float) HEIGHT * this.getAverageAnimation(var4) + (float) PADDING * this.getAverageAnimation(var4));
                float var9 = Math.min(1.0F, var6);
                int var10 = new Color(0.14F, 0.14F, 0.14F, var9 * 0.93F).getRGB();
                int var11 = new Color(0.0F, 0.0F, 0.0F, Math.min(var6 * 0.075F, 1.0F)).getRGB();
                int var12 = new Color(1.0F, 1.0F, 1.0F, var9).getRGB();
                RenderUtil.drawRoundedRect((float) var7, (float) var8, (float) WIDTH, (float) HEIGHT, 10.0F, var9);
                RenderUtil.drawRoundedRect((float) var7, (float) var8, (float) (var7 + WIDTH), (float) (var8 + HEIGHT), var10);
                RenderUtil.drawRoundedRect((float) var7, (float) var8, (float) (var7 + WIDTH), (float) (var8 + 1), var11);
                RenderUtil.drawRoundedRect((float) var7, (float) (var8 + HEIGHT - 1), (float) (var7 + WIDTH), (float) (var8 + HEIGHT), var11);
                RenderUtil.drawRoundedRect((float) var7, (float) (var8 + 1), (float) (var7 + 1), (float) (var8 + HEIGHT - 1), var11);
                RenderUtil.drawRoundedRect(
                        (float) (var7 + WIDTH - 1), (float) (var8 + 1), (float) (var7 + WIDTH), (float) (var8 + HEIGHT - 1), var11
                );
                RenderUtil.drawBlurredBackground(var7, var8, var7 + WIDTH - PADDING, var8 + HEIGHT);
                RenderUtil.drawString(
                        ResourceRegistry.JelloLightFont20, (float) (var7 + HEIGHT + PADDING - 2), (float) (var8 + PADDING), notif.title, var12
                );
                RenderUtil.drawString(
                        ResourceRegistry.JelloLightFont14,
                        (float) (var7 + HEIGHT + PADDING - 2),
                        (float) (var8 + PADDING + ResourceRegistry.JelloLightFont20.getHeight(notif.title)),
                        notif.desc,
                        var12
                );
                RenderUtil.restoreScissor();
                RenderUtil.drawImage(
                        (float) (var7 + PADDING / 2),
                        (float) (var8 + PADDING / 2),
                        (float) (HEIGHT - PADDING),
                        (float) (HEIGHT - PADDING),
                        notif.icon
                );
            }
        }
    }

    /** Upstream {@code onTick(EventUpdate)}: drops expired notifications. Registered on the bus by {@code init()}. */
    @EventTarget
    public void onTick(EventUpdate event) {
        this.tick();
    }

    public void tick() {
        this.notifications.removeIf(notification -> notification.time.getElapsedTime() > (long) notification.showTime);
    }

    public boolean isRenderingNotification() {
        for (Notification notification : this.notifications) {
            if (this.getAnimation(notification) > 0) {
                return true;
            }
        }
        return false;
    }
}
