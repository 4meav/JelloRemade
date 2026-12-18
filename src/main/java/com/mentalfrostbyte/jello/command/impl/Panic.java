package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;

import java.util.ArrayList;

/** {@code .panic}: replaces any "Panic" profile with an empty one and loads it, which disables every module. */
public class Panic extends Command {
	private static final String PANIC = "Panic";

	public Panic() {
		super("panic", () -> JelloText.t("command.panic.desc", "Disable all modules"));
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length > 0) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		ProfileManager profiles = Client.getInstance().moduleManager.getConfigurationManager();
		for (Profile profile : new ArrayList<>(profiles.getAllConfigs())) {
			if (profile.profileName.equals(PANIC)) {
				profiles.checkConfig(profile);
			}
		}
		Profile panic = new Profile(PANIC, new JsonObject());
		profiles.saveConfig(panic);
		profiles.loadConfig(panic);
		executor.send(JelloText.t("command.panic.done", "All modules disabled."));
	}
}
