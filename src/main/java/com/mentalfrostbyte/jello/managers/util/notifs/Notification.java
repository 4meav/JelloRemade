package com.mentalfrostbyte.jello.managers.util.notifs;

import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.system.math.counter.TimerUtil;
import org.newdawn.slick.opengl.Texture;

import java.awt.Color;

/**
 * One toast (C7). Two notifications are equal when their titles are equal: sending a second one with the same title
 * refreshes the first instead of stacking. Upstream constructors, with F3's renamed fields.
 */
public class Notification {
    /** Upstream {@code field43601}: screen colour samples taken along the top and bottom edges (unused upstream). */
    public static final int COLOR_SAMPLES = 3;
    public static final int DEFAULT_SHOW_TIME = 4000;

    public String title;
    public String desc;
    public Texture icon;
    public int showTime;
    public TimerUtil time = new TimerUtil();
    /** Upstream {@code field43608}. */
    public Color[] topColors = new Color[COLOR_SAMPLES];
    /** Upstream {@code field43609}. */
    public Color[] bottomColors = new Color[COLOR_SAMPLES];
    /** Upstream {@code field43610}: how many times a same-title notification refreshed this one. */
    public int repeatCount = 0;
    /** What a click opens (chat open), or null. */
    public Runnable onClick;
    /** {@code SigmaClock} millis of the last identical send, for the 1 s collapse into a ×N counter. */
    public long lastSendAt = com.mentalfrostbyte.jello.gui.host.SigmaClock.millis();
    /** Where the toast was drawn last frame (Sigma units), for hover and clicks; width 0 before its first frame. */
    public int drawnX, drawnY, drawnW, drawnH;
    /** Elapsed time the clock is held at while hovered, or -1. */
    public long heldAt = -1L;
    /** A mark drawn at the toast's right (the Spotify icon beside Spotify content), or null. */
    public Badge badge;

    /** Draws a small mark centred on (cx, cy), {@code size} across. */
    @FunctionalInterface
    public interface Badge {
        void paint(com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas c, float cx, float cy, float size, float alpha);
    }

    public Notification(String title, String desc, int showTime, Texture icon) {
        this.title = title;
        this.desc = desc;
        this.icon = icon;
        this.showTime = showTime;
        this.time.start();
    }

    public Notification(String title, String desc, Texture icon) {
        this(title, desc, DEFAULT_SHOW_TIME, icon);
    }

    public Notification(String title, String desc, int showTime) {
        this(title, desc, showTime, Resources.infoIconPNG);
    }

    public Notification(String title, String desc) {
        this(title, desc, DEFAULT_SHOW_TIME);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Notification notification && notification.title.equals(this.title);
    }

    @Override
    public int hashCode() {
        return this.title.hashCode();
    }
}
