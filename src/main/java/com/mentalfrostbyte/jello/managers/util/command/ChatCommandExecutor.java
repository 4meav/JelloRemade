package com.mentalfrostbyte.jello.managers.util.command;

/**
 * Output sink for a running command: {@link #send} prints one prefixed line to the local chat.
 */
public interface ChatCommandExecutor {
	void send(String message);
}
