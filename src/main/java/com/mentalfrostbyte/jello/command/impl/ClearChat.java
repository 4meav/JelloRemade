package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.CommandManager;

/**
 * {@code .clearchat}: clears the chat client-side, the sent-message history too, as upstream. Runs on the next tick
 * so the blank lines the command framework prints after the command are cleared as well.
 */
public class ClearChat extends Command {
	public ClearChat() {
		super("clearchat", () -> JelloText.t("command.clearchat.desc", "Clears your chat client side"), "cc", "chatclear");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 0) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		CommandManager.runRunnable(() -> mc.gui.hud.getChat().clearMessages(true));
	}
}
