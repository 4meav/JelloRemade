package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
import org.newdawn.slick.opengl.Texture;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Bottom-right toasts (C7). {@link #send} keeps the old API; drawing is lane M6's (upstream {@code onRender} on
 * {@code EventRender2DOffset}).
 * <p>The list is copy-on-write because notifications are also sent from worker threads (alt login, config import).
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
	 * Shows {@code notification}, or refreshes the one already shown with the same title: its timer is rewound to
	 * just after the slide-in, and its text (and icon) are replaced.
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
		if (elapsed < ANIMATION_TIME * 1.4F) {
			return QuadraticEasing.easeOutQuad(elapsed / (ANIMATION_TIME * 1.4F), 0.0F, 1.0F, 1.0F);
		}
		if (elapsed > notification.showTime - ANIMATION_TIME) {
			return QuadraticEasing.easeInQuad((notification.showTime - elapsed) / ANIMATION_TIME, 0.0F, 1.0F, 1.0F);
		}
		return 1.0F;
	}

	/**
	 * Upstream {@code method31994}: mean animation of the first {@code count} notifications, used to stack them.
	 * Returns 0 for {@code count <= 0} (upstream returned NaN, which the int cast in the renderer turned into 0).
	 */
	public float getAverageAnimation(int count) {
		if (count <= 0) {
			return 0.0F;
		}
		float sum = 0.0F;
		for (int i = 0; i < count && i < this.notifications.size(); i++) {
			sum += this.getAnimation(this.notifications.get(i));
		}
		return sum / count;
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		this.tick();
	}

	/** Drops expired notifications. */
	public void tick() {
		this.notifications.removeIf(notification -> notification.time.getElapsedTime() > notification.showTime);
	}

	public boolean isRenderingNotification() {
		for (Notification notification : this.notifications) {
			if (this.getAnimation(notification) > 0) {
				return true;
			}
		}
		return false;
	}

	// TODO(M6): onRender(EventRender2DOffset) with RenderUtil (F2) and the screen colour sampling (upstream
	//  method31998, which was never called).
}
