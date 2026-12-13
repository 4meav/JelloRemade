package com.mentalfrostbyte.jello.module.impl.misc.replay;

import java.util.Locale;

/** Small formatting helpers shared by the recorder, the HUD and the screens. */
public final class ReplayTime {
	private ReplayTime() {
	}

	/** "m:ss", or "h:mm:ss" from an hour on. */
	public static String format(int ms) {
		long seconds = Math.max(0, ms) / 1000L;
		long h = seconds / 3600L;
		long m = seconds / 60L % 60L;
		long s = seconds % 60L;
		return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) : String.format(Locale.ROOT, "%d:%02d", m, s);
	}

	public static String size(long bytes) {
		if (bytes < 1024L) {
			return bytes + " B";
		}
		if (bytes < 1024L * 1024L) {
			return bytes / 1024L + " KB";
		}
		return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
	}
}
