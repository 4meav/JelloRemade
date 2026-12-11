package com.mentalfrostbyte.jello.util.system.math.counter;

/**
 * {@code hasElapsed(ms, reset)} stopwatch. Ported verbatim from upstream (pure Java).
 */
public class Counter {
	private long lastTimestamp = System.currentTimeMillis();

	public long getElapsedTime() {
		return System.currentTimeMillis() - this.lastTimestamp;
	}

	public void reset() {
		this.lastTimestamp = System.currentTimeMillis();
	}

	public boolean hasElapsed(long duration, boolean reset) {
		long currentTime = System.currentTimeMillis();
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
