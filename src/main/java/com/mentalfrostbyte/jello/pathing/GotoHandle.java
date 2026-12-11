package com.mentalfrostbyte.jello.pathing;

import org.jspecify.annotations.Nullable;

/**
 * One requested goto (C5). Progress is read from {@link PathingService#status()} and {@link PathListener}; callers
 * keep the handle to cancel. A later request or {@link PathingService#stop()} also ends it.
 */
public interface GotoHandle {

	/** False when the request was refused at once (no Baritone for a block goto, an End waypoint, no world). */
	boolean accepted();

	/** Why it was refused or failed, for an error line; null otherwise. */
	@Nullable String failureReason();

	/** Cancels this goto if it is still the active one; does nothing otherwise. */
	void cancel();

	/** A refused request. */
	static GotoHandle refused(String reason) {
		return new GotoHandle() {
			@Override
			public boolean accepted() {
				return false;
			}

			@Override
			public String failureReason() {
				return reason;
			}

			@Override
			public void cancel() {
			}
		};
	}
}
