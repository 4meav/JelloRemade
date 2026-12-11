package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;

import java.util.List;

/**
 * {@code .help [page|command]}: seven commands per page, or one command's description and options.
 * <p>Upstream also gave Help the alias {@code vc}, which VClip uses too; it is dropped so {@code .vc} is VClip.
 */
public class Help extends Command {
	private static final int PER_PAGE = 7;

	public Help() {
		super("help", "Show this help dialog");
		this.registerSubCommands("page/command");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length > 1) {
			throw new CommandException("Too many arguments");
		}
		if (args.length == 1 && args[0].getCommandType() == CommandType.TEXT) {
			Command command = Client.getInstance().commandManager.getCommandByName(args[0].getArguments());
			if (command == null) {
				throw new CommandException("Unknown command \"" + args[0].getArguments() + "\"");
			}
			describe(command, executor);
			return;
		}

		List<Command> commands = Client.getInstance().commandManager.getCommands();
		int pages = Math.max(1, (commands.size() + PER_PAGE - 1) / PER_PAGE);
		int page = args.length == 1 ? args[0].getInt() - 1 : 0;
		if (page < 0 || page >= pages) {
			throw new CommandException("Page " + (page + 1) + " does not exist!");
		}
		executor.send("§fHelp:§7 Page " + (page + 1) + "/" + pages);
		for (int i = page * PER_PAGE; i < Math.min(commands.size(), (page + 1) * PER_PAGE); i++) {
			describe(commands.get(i), executor);
		}
	}

	private static void describe(Command command, ChatCommandExecutor executor) {
		executor.send("§f." + command.getName() + "§8 > §7" + command.getDescription());
		if (!command.getOptions().isEmpty()) {
			executor.send("   " + command.getOptions());
		}
	}
}
