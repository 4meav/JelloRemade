package com.mentalfrostbyte.jello.util.system.math.counter;

import com.mentalfrostbyte.jello.gui.host.SigmaClock;

/**
 * Start/stop millisecond stopwatch. Ported verbatim from upstream, except that time comes from {@link SigmaClock}
 * (the wall clock in play; the virtual clock in capture mode, as the old-client capture rig's {@code CaptureClock}).
 */
public class TimerUtil {
	private long systemCurrentTime = 0L;
	private long currentTime = 0L;
	private boolean enabled = false;

	public void start() {
		this.enabled = true;
		this.systemCurrentTime = SigmaClock.millis();
	}

	public void stop() {
		this.enabled = false;
	}

	public void reset() {
		this.currentTime = 0L;
		this.systemCurrentTime = SigmaClock.millis();
	}

	public long getElapsedTime() {
		if (this.enabled) {
			this.currentTime = this.currentTime + (SigmaClock.millis() - this.systemCurrentTime);
			this.systemCurrentTime = SigmaClock.millis();
		}

		return this.currentTime;
	}

	public void setElapsedTime(long time) {
		this.systemCurrentTime = SigmaClock.millis() - time;
		this.currentTime = time;
	}

	public boolean isEnabled() {
		return this.enabled;
	}
}
