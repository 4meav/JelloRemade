package com.mentalfrostbyte.jello.command;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.module.Module;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.client.Minecraft;

import java.util.Locale;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * Base class of every {@code .command} (C9). Old commands port unchanged: implement
 * {@link #run(String, ChatCommandArguments[], ChatCommandExecutor)}.
 * <p>New in the port: {@link #build(LiteralArgumentBuilder)} defines the Brigadier tree registered under the name and
 * each alias. The default tree accepts {@code .name} and {@code .name <anything...>} and forwards to {@code run} with
 * the arguments split on spaces, exactly like upstream. Override it for typed arguments and tab-completion
 * suggestions, and call {@link #execute(CommandContext, String)} (or your own logic) from {@code executes}.
 */
public abstract class Command {
	public static final Minecraft mc = Minecraft.getInstance();

	private final String name;
	private final Supplier<String> descriptor;
	private final String[] alias;
	private final List<String> subCommands = new ArrayList<>();

	public Command(String name, String desc, String... alias) {
		this(name, () -> desc, alias);
	}

	/** The description is read when shown, so it follows the language. */
	public Command(String name, Supplier<String> desc, String... alias) {
		this.name = name;
		this.descriptor = desc;
		this.alias = alias;
	}

	public String getName() {
		return this.name;
	}

	public String getDescription() {
		return this.descriptor.get();
	}

	/** Usage hint, e.g. {@code "[add] [remove] "}, built from {@link #registerSubCommands}. */
	public String getOptions() {
		StringBuilder options = new StringBuilder();
		for (String sub : this.subCommands) {
			options.append('[').append(sub).append("] ");
		}
		return options.toString();
	}

	public String[] getAlias() {
		return this.alias;
	}

	public void registerSubCommands(String... commands) {
		Collections.addAll(this.subCommands, commands);
	}

	/**
	 * A module by name ignoring case, spaces and colour codes ({@code killaura} finds "Kill Aura"); old names of
	 * renamed modules also match. Null if there is none.
	 */
	protected static Module findModule(String name) {
		String wanted = normalize(name);
		Iterable<Module> modules = Client.getInstance().moduleManager.getModuleMap().values();
		for (Module module : modules) {
			if (normalize(module.getName()).equals(wanted)) {
				return module;
			}
		}
		for (Module module : modules) {
			for (String legacy : module.getLegacyNames()) {
				if (normalize(legacy).equals(wanted)) {
					return module;
				}
			}
		}
		return null;
	}

	private static String normalize(String name) {
		return name.replaceAll("§.", "").replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
	}

	/**
	 * Runs the command. {@code message} is the full chat line including the prefix, as upstream.
	 * Throw {@link CommandException} to print the reason and the usage line.
	 */
	public abstract void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException;

	/**
	 * Adds this command's arguments under {@code root} (a literal for the name or an alias) and returns it.
	 * The default accepts no arguments or one greedy string and forwards to {@link #run}.
	 */
	public LiteralArgumentBuilder<SigmaCommandSource> build(LiteralArgumentBuilder<SigmaCommandSource> root) {
		return root
				.executes(ctx -> this.execute(ctx, ""))
				.then(RequiredArgumentBuilder.<SigmaCommandSource, String>argument("args", StringArgumentType.greedyString())
						.executes(ctx -> this.execute(ctx, StringArgumentType.getString(ctx, "args"))));
	}

	/**
	 * Calls {@link #run} with {@code rawArgs} split on spaces; a {@link CommandException} prints its reason and the
	 * usage line. Returns 1 on success and 0 on a usage error.
	 */
	protected int execute(CommandContext<SigmaCommandSource> ctx, String rawArgs) {
		SigmaCommandSource source = ctx.getSource();
		ChatCommandArguments[] args = rawArgs.isBlank()
				? new ChatCommandArguments[0]
				: Arrays.stream(rawArgs.trim().split(" +")).map(ChatCommandArguments::new).toArray(ChatCommandArguments[]::new);
		try {
			this.run(ctx.getInput(), args, source);
			return 1;
		} catch (CommandException exception) {
			if (!exception.reason.isEmpty()) {
				source.error(exception.reason);
			}
			source.send(JelloText.t("command.usage", "Usage: .{0} {1}", this.getName(), this.getOptions()));
			return 0;
		}
	}
}
