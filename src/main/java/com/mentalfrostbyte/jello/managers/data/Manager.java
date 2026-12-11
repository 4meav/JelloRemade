package com.mentalfrostbyte.jello.managers.data;

/**
 * Base class for managers held by {@code Client}. {@link #init()} is called once from {@code Client.start()} and must
 * never throw: the client bootstrap runs it for every manager.
 */
public class Manager {

	/** Upstream: {@code EventBus.register(this)}. TODO(D): restore once F1's event bus is on main. */
	public void init() {
	}
}
