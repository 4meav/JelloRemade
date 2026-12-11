package com.mentalfrostbyte.jello.util.system.math.counter;

import com.mentalfrostbyte.jello.gui.host.SigmaClock;

/**
 * {@code hasElapsed(ms, reset)} stopwatch. Ported verbatim from upstream, except that time comes from
 * {@link SigmaClock} (the wall clock in play; the virtual clock in capture mode, as the old capture rig's clock).
 */
public class Counter {
	private long lastTimestamp = SigmaClock.millis();

	public long getElapsedTime() {
		return SigmaClock.millis() - this.lastTimestamp;
	}

	public void reset() {
		this.lastTimestamp = SigmaClock.millis();
	}

	public boolean hasElapsed(long duration, boolean reset) {
		long currentTime = SigmaClock.millis();
		if (currentTime - this.lastTimestamp >= duration) {
			if (reset) {
				this.lastTimestamp = currentTime;
			}
			return true;
		}
		return false;
	}

	public boolean hasElapsed(long duration) {
		return this.hasElapsed(duration, false);
	}
}
