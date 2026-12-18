package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;

/** {@code .hud}: opens the HUD editor on the next tick, so closing the chat screen does not close it. New in the port. */
public class Hud extends Command {
	public Hud() {
		super("hud", () -> JelloText.t("command.hud.desc", "Open the HUD editor"));
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 0) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		CommandManager.runRunnable(Ui6HudEditorScreen::open);
	}
}
