package com.mentalfrostbyte.jello.command;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;

/**
 * Brigadier source type for Sigma's client-side dispatcher (C9). Commands print through {@link #send}; errors go
 * through {@link #error}. There is exactly one source per dispatched message (the local player).
 */
public interface SigmaCommandSource extends ChatCommandExecutor {

	/** Prints {@code "Error: " + message} with the Sigma prefix. */
	default void error(String message) {
		this.send(JelloText.t("command.error", "Error: {0}", message));
	}
}
