package com.mentalfrostbyte.jello.managers.util.notifs;

import com.mentalfrostbyte.jello.util.system.math.counter.TimerUtil;

import java.awt.Color;

/**
 * One toast (C7). Two notifications are equal when their titles are equal: sending a second one with the same title
 * refreshes the first instead of stacking.
 * <p>TODO(merge): the {@code Texture icon} field and the two icon constructors come back once F2's Slick
 * {@code org.newdawn.slick.opengl.Texture} and {@code Resources.infoIconPNG} are on main (upstream default icon).
 */
public class Notification {
	/** Upstream {@code field43601}: screen colour samples taken along the top and bottom edges. */
	public static final int COLOR_SAMPLES = 3;
	public static final int DEFAULT_SHOW_TIME = 4000;

	public String title;
	public String desc;
	public int showTime;
	public TimerUtil time = new TimerUtil();
	/** Upstream {@code field43608}. */
	public Color[] topColors = new Color[COLOR_SAMPLES];
	/** Upstream {@code field43609}. */
	public Color[] bottomColors = new Color[COLOR_SAMPLES];
	/** Upstream {@code field43610}: how many times a same-title notification refreshed this one. */
	public int repeatCount = 0;

	public Notification(String title, String desc, int showTime) {
		this.title = title;
		this.desc = desc;
		this.showTime = showTime;
		this.time.start();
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
