package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.command.SigmaCommandSource;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * {@code .b <baritone command>}: runs a Baritone console command, without Baritone's own prefix, through
 * {@link PathingService#executeCommand}; Baritone prints its output to chat. Brigadier suggestions come from
 * {@link PathingService#tabComplete}. New in the port (plan §6, CR-W1-3).
 */
public class Baritone extends Command {
	public Baritone() {
		super("b", () -> JelloText.t("command.b.desc", "Run a Baritone command"), "baritone");
		this.registerSubCommands("command");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0) {
			throw new CommandException();
		}
		PathingService pathing = PathingService.get();
		if (!pathing.isAvailable()) {
			String reason = pathing.unavailableReason();
			throw new CommandException(reason != null
					? JelloText.t("command.b.unavailableReason", "Baritone is not available: {0}", reason)
					: JelloText.t("command.b.unavailable", "Baritone is not available"));
		}
		String command = Arrays.stream(args).map(ChatCommandArguments::getArguments).collect(Collectors.joining(" "));
		if (!pathing.executeCommand(command)) {
			throw new CommandException(JelloText.t("command.b.didNotRun", "Baritone did not run \"{0}\"", command));
		}
	}

	@Override
	public LiteralArgumentBuilder<SigmaCommandSource> build(LiteralArgumentBuilder<SigmaCommandSource> root) {
		return root
				.executes(ctx -> this.execute(ctx, ""))
				.then(RequiredArgumentBuilder.<SigmaCommandSource, String>argument("command", StringArgumentType.greedyString())
						.suggests((ctx, builder) -> {
							String partial = builder.getRemaining();
							SuggestionsBuilder lastWord = builder.createOffset(builder.getStart() + partial.lastIndexOf(' ') + 1);
							PathingService.get().tabComplete(partial).forEach(lastWord::suggest);
							return lastWord.buildFuture();
						})
						.executes(ctx -> this.execute(ctx, StringArgumentType.getString(ctx, "command"))));
	}
}
