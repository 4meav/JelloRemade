package com.mentalfrostbyte.jello.managers;

/**
 * Placeholder so {@code Client.notificationManager} and the GUI code compile before the real manager exists.
 * <p>
 * F3 / M6 replaces this file (contract C7): keep the class name, the package, {@link #init()} and
 * {@link #isRenderingNotification()}, and add {@code send(Notification)} from the old client.
 */
public class NotificationManager {

    /** Old client: registers on the event bus for the HUD render and tick. Nothing to do in the placeholder. */
    public void init() {
    }

    /** True while a notification is on screen (the main menu hides its options button meanwhile). */
    public boolean isRenderingNotification() {
        return false;
    }
}
