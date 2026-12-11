package com.mentalfrostbyte.jello.managers.util.command;

/**
 * One whitespace-separated command argument with lenient number parsing. Ported from upstream.
 * <p>Fix vs upstream: {@link #getCommandType()} always returned NUMBER (its try block was empty).
 */
public class ChatCommandArguments {
	private final String arguments;

	public ChatCommandArguments(String arguments) {
		this.arguments = arguments;
	}

	public CommandType getCommandType() {
		try {
			Double.parseDouble(this.arguments);
			return CommandType.NUMBER;
		} catch (NullPointerException | NumberFormatException e) {
			return CommandType.TEXT;
		}
	}

	public double getDouble() {
		try {
			return Double.parseDouble(this.arguments);
		} catch (NullPointerException | NumberFormatException e) {
			return 0.0;
		}
	}

	public float getFloat() {
		return (float) this.getDouble();
	}

	public int getInt() {
		return (int) this.getDouble();
	}

	public String getArguments() {
		return this.arguments;
	}
}
