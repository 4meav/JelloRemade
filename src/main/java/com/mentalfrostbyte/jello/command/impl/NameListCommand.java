package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.FriendManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** The shared body of {@link Friend} and {@link Enemy}: {@code add|remove|list|clear} on one FriendManager list. */
abstract class NameListCommand extends Command {
	private static final Pattern NAME = Pattern.compile("[a-zA-Z0-9_]{2,16}");

	private final String noun;
	private final String plural;

	NameListCommand(String noun, String plural, String desc, String... alias) {
		super(noun, desc, alias);
		this.noun = noun;
		this.plural = plural;
		this.registerSubCommands("add/remove/list/clear");
	}

	protected abstract boolean add(FriendManager manager, String name);

	protected abstract boolean remove(FriendManager manager, String name);

	protected abstract List<String> list(FriendManager manager);

	protected abstract boolean clear(FriendManager manager);

	/** Printed when the list is empty. */
	protected abstract String emptyMessage();

	/** Printed by {@code remove} for a name that is not on the list. */
	protected abstract String notListedMessage(String name);

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0 || args[0].getCommandType() != CommandType.TEXT) {
			throw new CommandException();
		}
		FriendManager manager = Client.getInstance().friendManager;
		switch (args[0].getArguments().toLowerCase(Locale.ROOT)) {
			case "add" -> {
				if (args.length != 2) {
					executor.send("Usage : ." + this.noun + " add <name>");
				} else if (!NAME.matcher(args[1].getArguments()).matches()) {
					executor.send("Invalid name \"" + args[1].getArguments() + "\"");
				} else if (this.add(manager, args[1].getArguments())) {
					executor.send("\"" + args[1].getArguments() + "\" is now your " + this.noun + ".");
				} else {
					executor.send("\"" + args[1].getArguments() + "\" is already your " + this.noun + ".");
				}
			}
			case "remove" -> {
				if (args.length != 2) {
					executor.send("Usage : ." + this.noun + " remove <name>");
				} else if (this.remove(manager, args[1].getArguments())) {
					executor.send("\"" + args[1].getArguments() + "\" is no longer your " + this.noun + ".");
				} else {
					executor.send(this.notListedMessage(args[1].getArguments()));
				}
			}
			case "list" -> {
				List<String> names = this.list(manager);
				if (names.isEmpty()) {
					executor.send(this.emptyMessage());
				} else {
					executor.send(Character.toUpperCase(this.plural.charAt(0)) + this.plural.substring(1) + " : (" + names.size() + ")");
					executor.send(String.join(", ", names) + ".");
				}
			}
			case "clear" -> executor.send(this.clear(manager) ? "Cleared all your " + this.plural + "." : this.emptyMessage());
			default -> throw new CommandException();
		}
	}
}
