package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.FriendManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;

import java.util.List;
import java.util.function.Supplier;
import java.util.Locale;
import java.util.regex.Pattern;

/** The shared body of {@link Friend} and {@link Enemy}: {@code add|remove|list|clear} on one FriendManager list. */
abstract class NameListCommand extends Command {
	private static final Pattern NAME = Pattern.compile("[a-zA-Z0-9_]{2,16}");

	private final String noun;

	NameListCommand(String noun, Supplier<String> desc, String... alias) {
		super(noun, desc, alias);
		this.noun = noun;
		this.registerSubCommands("add/remove/list/clear");
	}

	protected abstract boolean add(FriendManager manager, String name);

	protected abstract boolean remove(FriendManager manager, String name);

	protected abstract List<String> list(FriendManager manager);

	protected abstract boolean clear(FriendManager manager);

	/** Printed by {@code add} for a name that was added. */
	protected abstract String addedMessage(String name);

	/** Printed by {@code add} for a name that is on the list already. */
	protected abstract String alreadyMessage(String name);

	/** Printed by {@code remove} for a name that was removed. */
	protected abstract String removedMessage(String name);

	/** The heading of {@code list}. */
	protected abstract String listTitle(int count);

	/** Printed by {@code clear} when it emptied the list. */
	protected abstract String clearedMessage();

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
					executor.send(JelloText.t("command.nameList.usageAdd", "Usage : .{0} add <name>", this.noun));
				} else if (!NAME.matcher(args[1].getArguments()).matches()) {
					executor.send(JelloText.t("command.nameList.invalidName", "Invalid name \"{0}\"", args[1].getArguments()));
				} else if (this.add(manager, args[1].getArguments())) {
					executor.send(this.addedMessage(args[1].getArguments()));
				} else {
					executor.send(this.alreadyMessage(args[1].getArguments()));
				}
			}
			case "remove" -> {
				if (args.length != 2) {
					executor.send(JelloText.t("command.nameList.usageRemove", "Usage : .{0} remove <name>", this.noun));
				} else if (this.remove(manager, args[1].getArguments())) {
					executor.send(this.removedMessage(args[1].getArguments()));
				} else {
					executor.send(this.notListedMessage(args[1].getArguments()));
				}
			}
			case "list" -> {
				List<String> names = this.list(manager);
				if (names.isEmpty()) {
					executor.send(this.emptyMessage());
				} else {
					executor.send(this.listTitle(names.size()));
					executor.send(String.join(", ", names) + ".");
				}
			}
			case "clear" -> executor.send(this.clear(manager) ? this.clearedMessage() : this.emptyMessage());
			default -> throw new CommandException();
		}
	}
}
