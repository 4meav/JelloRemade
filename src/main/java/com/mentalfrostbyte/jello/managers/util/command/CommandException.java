package com.mentalfrostbyte.jello.managers.util.command;

/**
 * Thrown by {@code Command.run} for bad input. The manager prints {@code "Error: " + reason} (when non-empty) and the
 * usage line.
 */
public class CommandException extends Exception {
	public String reason;

	public CommandException() {
		this.reason = "";
	}

	public CommandException(String reason) {
		super(reason);
		this.reason = reason;
	}
}
