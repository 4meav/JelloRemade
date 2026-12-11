package com.mentalfrostbyte.jello.managers.data;

import team.sdhq.eventBus.EventBus;

/**
 * Base class for managers held by {@code Client}. {@link #init()} is called once from {@code Client.start()} and must
 * never throw: the client bootstrap runs it for every manager.
 */
public class Manager {

	/** Registers the manager's {@code @EventTarget} methods. */
	public void init() {
		EventBus.register(this);
	}
}
