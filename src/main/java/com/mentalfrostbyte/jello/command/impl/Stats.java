package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsScreen;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.stats.StatsTracker.Span;

import java.util.Locale;

/** {@code .stats [session|today|all]}: opens the Stats dashboard, on the given span. Kept in Jello Legit. */
public class Stats extends Command {
	public Stats() {
		super("stats", () -> JelloText.t("command.stats.desc", "Open your session, today and all-time stats"), "statistics");
		this.registerSubCommands("session/today/all");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length > 1) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		Span span = Span.SESSION;
		if (args.length == 1) {
			span = switch (args[0].getArguments().toLowerCase(Locale.ROOT)) {
				case "session" -> Span.SESSION;
				case "today" -> Span.TODAY;
				case "all", "alltime", "all-time" -> Span.ALL;
				default -> throw new CommandException(JelloText.t("command.stats.use", "Use session, today or all"));
			};
		}
		Span open = span;
		CommandManager.runRunnable(() -> StatsScreen.openOn(open));
	}
}
