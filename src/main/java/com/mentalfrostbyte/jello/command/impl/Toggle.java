package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.module.Module;

import java.util.Arrays;
import java.util.stream.Collectors;

/** {@code .toggle <module>}: the name ignores case and spaces ({@code .t kill aura} and {@code .t killaura} both work). */
public class Toggle extends Command {
	public Toggle() {
		super("toggle", () -> JelloText.t("command.toggle.desc", "Toggle a module"), "t");
		this.registerSubCommands("module");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0) {
			throw new CommandException();
		}
		String name = Arrays.stream(args).map(ChatCommandArguments::getArguments).collect(Collectors.joining(" "));
		Module module = findModule(name);
		if (module == null) {
			throw new CommandException(JelloText.t("command.toggle.notFound", "Module \"{0}\" not found", name));
		}
		if (module.isInDevelopment()) {
			throw new CommandException(JelloText.t("command.toggle.unavailable", "{0} is not available yet", module.getName()));
		}
		module.toggle();
		executor.send(module.isEnabled()
				? JelloText.t("command.toggle.enabled", "{0} was enabled", module.getName())
				: JelloText.t("command.toggle.disabled", "{0} was disabled", module.getName()));
	}
}
