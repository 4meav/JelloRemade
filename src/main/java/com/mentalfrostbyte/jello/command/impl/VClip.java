package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;

/**
 * {@code .vclip <offset>}: moves the player up or down. Upstream handed itself a fake server teleport packet, which
 * also confirmed a random teleport id to the server; the port sets the position, and the next movement packet
 * reports it as before.
 */
public class VClip extends Command {
	public VClip() {
		super("vclip", () -> JelloText.t("command.vclip.desc", "Vertical clip through blocks"), "vc");
		this.registerSubCommands("offset");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0) {
			throw new CommandException();
		}
		if (args.length > 1) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		if (args[0].getCommandType() != CommandType.NUMBER) {
			throw new CommandException(JelloText.t("command.vclip.invalid", "Invalid vertical distance \"{0}\"", args[0].getArguments()));
		}
		double y = mc.player.getY() + args[0].getDouble();
		mc.player.setPos(mc.player.getX(), y, mc.player.getZ());
		executor.send(JelloText.t("command.vclip.done", "VClip'd to position {0}", y));
	}
}
