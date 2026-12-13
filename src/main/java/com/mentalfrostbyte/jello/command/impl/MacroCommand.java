package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.impl.dev.CmdDevHarness;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.macro.Macro;
import com.mentalfrostbyte.jello.macro.MacroManager;
import com.mentalfrostbyte.jello.macro.MacroStep;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * {@code .macro}: key-bound lists of chat lines, {@code .} commands, {@code /} commands and {@code wait <ms>} (new in
 * the port, lane CMD). See {@link MacroManager}.
 * <pre>
 * .macro add &lt;name&gt; &lt;key|none&gt;     create, or rebind (lines kept)
 * .macro line &lt;name&gt; &lt;text...&gt;     append a line
 * .macro delline &lt;name&gt; &lt;number&gt;   remove a line
 * .macro remove &lt;name&gt;
 * .macro list [name]
 * .macro run &lt;name&gt;
 * .macro stop [name]
 * </pre>
 */
public class MacroCommand extends SuggestingCommand {
	static final List<String> SUBCOMMANDS = List.of("add", "line", "delline", "remove", "list", "run", "stop");
	/** Keys offered by tab completion (any key name {@link Bind#keyName} knows is accepted). */
	private static final List<String> KEY_SUGGESTIONS = keySuggestions();

	private final Supplier<MacroManager> macros;

	public MacroCommand() {
		this(MacroManager::get);
		// TODO(release-remove): lane CMD's env-gated in-game check (inert unless SIGMA_CMD_TEST is set).
		CmdDevHarness.install();
	}

	MacroCommand(Supplier<MacroManager> macros) {
		super("macro", "Run lists of chat lines and commands from a key", "macros");
		this.macros = macros;
		this.registerSubCommands("add/line/delline/remove/list/run/stop", "name", "key/text");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0) {
			throw new CommandException();
		}
		MacroManager manager = this.macros.get();
		String sub = args[0].getArguments().toLowerCase(Locale.ROOT);
		String name = args.length > 1 ? args[1].getArguments() : null;
		try {
			switch (sub) {
				case "add" -> this.add(manager, args, executor);
				case "line" -> {
					String text = rawAfter(message, 3);
					if (name == null || text.isEmpty()) {
						executor.send("Usage : .macro line <name> <text...>");
						executor.send("A line is chat, a .command, a /command or \"wait <ms>\"");
						return;
					}
					MacroStep step = manager.addLine(name, text);
					Macro macro = manager.find(name);
					executor.send("Added line " + macro.steps().size() + " to " + macro.name() + ": §f" + step.text());
				}
				case "delline" -> {
					if (args.length != 3 || !isInteger(args[2].getArguments())) {
						executor.send("Usage : .macro delline <name> <line number>");
						return;
					}
					MacroStep removed = manager.removeLine(name, Integer.parseInt(args[2].getArguments()));
					executor.send("Removed line " + args[2].getArguments() + " of " + manager.find(name).name() + ": §f" + removed.text());
				}
				case "remove", "delete" -> {
					if (args.length != 2) {
						executor.send("Usage : .macro remove <name>");
					} else if (manager.remove(name)) {
						executor.send("Removed macro " + name);
					} else {
						executor.send("No macro named \"" + name + "\"");
					}
				}
				case "list" -> this.list(manager, name, executor);
				case "run" -> {
					if (args.length != 2) {
						executor.send("Usage : .macro run <name>");
					} else if (manager.run(name)) {
						executor.send("Running macro " + manager.find(name).name());
					} else {
						executor.send(manager.find(name).name() + " is already running (.macro stop " + manager.find(name).name() + ")");
					}
				}
				case "stop" -> {
					int stopped = manager.stop(name);
					executor.send(stopped == 0 ? (name == null ? "No macro is running" : name + " is not running")
							: "Stopped " + stopped + " macro" + (stopped == 1 ? "" : "s"));
				}
				default -> throw new CommandException("Unknown option \"" + args[0].getArguments() + "\"");
			}
		} catch (IllegalArgumentException exception) {
			throw new CommandException(exception.getMessage());
		}
	}

	private void add(MacroManager manager, ChatCommandArguments[] args, ChatCommandExecutor executor) {
		if (args.length != 3) {
			executor.send("Usage : .macro add <name> <key|none>");
			return;
		}
		String name = args[1].getArguments();
		String typedKey = args[2].getArguments().toLowerCase(Locale.ROOT);
		String key = typedKey.equals("none") ? null : macroKey(typedKey);
		if (key == null && !typedKey.equals("none")) {
			executor.send("Key \"" + args[2].getArguments() + "\" not found (examples: g, f6, right_shift, mouse_middle, none)");
			return;
		}
		boolean created = manager.put(name, key);
		Macro macro = manager.find(name);
		String bound = key == null ? "no key" : Bind.displayName(key);
		executor.send((created ? "Created macro " : "Rebound macro ") + macro.name() + " to " + bound);
		if (created) {
			executor.send("Add lines with .macro line " + macro.name() + " <text...>");
		}
		String others = otherBinds(key);
		if (others != null) {
			executor.send("Note: " + bound + " also " + others);
		}
	}

	private void list(MacroManager manager, @Nullable String name, ChatCommandExecutor executor) {
		List<Macro> shown;
		if (name != null) {
			Macro macro = manager.find(name);
			if (macro == null) {
				executor.send("No macro named \"" + name + "\"");
				return;
			}
			shown = List.of(macro);
		} else {
			shown = manager.macros();
		}
		if (shown.isEmpty()) {
			executor.send("You have no macros. Create one with .macro add <name> <key>");
			return;
		}
		if (name == null) {
			executor.send("Macros : (" + shown.size() + ")");
		}
		for (Macro macro : shown) {
			executor.send("§f" + macro.name() + "§7 [" + (macro.key() == null ? "no key" : Bind.displayName(macro.key())) + "] "
					+ macro.steps().size() + " line" + (macro.steps().size() == 1 ? "" : "s")
					+ (manager.isRunning(macro.name()) ? " §a(running)" : ""));
			for (int i = 0; i < macro.steps().size(); i++) {
				executor.send("  §8" + (i + 1) + ".§7 " + macro.steps().get(i).text());
			}
		}
	}

	@Override
	protected List<String> suggestions(List<String> previous) {
		if (previous.isEmpty()) {
			return SUBCOMMANDS;
		}
		String sub = previous.get(0).toLowerCase(Locale.ROOT);
		if (previous.size() == 1) {
			return switch (sub) {
				case "line", "delline", "remove", "delete", "list", "run", "stop" -> this.names();
				default -> List.of();
			};
		}
		if (previous.size() == 2) {
			if (sub.equals("add")) {
				return KEY_SUGGESTIONS;
			}
			if (sub.equals("delline")) {
				Macro macro = this.macros.get().find(previous.get(1));
				List<String> numbers = new ArrayList<>();
				for (int i = 1; macro != null && i <= macro.steps().size(); i++) {
					numbers.add(String.valueOf(i));
				}
				return numbers;
			}
			if (sub.equals("line")) {
				return List.of("wait", "/", ".");
			}
		}
		return List.of();
	}

	private List<String> names() {
		return this.macros.get().macros().stream().map(Macro::name).collect(Collectors.toList());
	}

	/** A typed key ({@code g}, {@code f6}, {@code right_shift}, {@code mouse_middle}) as a key name, or null. */
	static @Nullable String macroKey(String typed) {
		String keyboard = Bind.keyName(typed);
		if (keyboard != null) {
			return keyboard;
		}
		if (typed.startsWith("mouse_")) {
			String mouse = "key.mouse." + typed.substring("mouse_".length()).replace('_', '.');
			return KeyManager.toGlfwKey(mouse) != -1 ? mouse : null;
		}
		return null;
	}

	/** What else {@code key} does ("toggles Fly, opens Click GUI"), or null if nothing. */
	private static @Nullable String otherBinds(@Nullable String key) {
		Client client = Client.getInstance();
		if (key == null || client.moduleManager == null) {
			return null;
		}
		List<String> uses = new ArrayList<>();
		for (KeyManager.Bound bound : client.moduleManager.getKeyManager().getBindedObjects(key)) {
			uses.add(switch (bound.getKeybindType()) {
				case MODULE -> "toggles " + bound.module().getName();
				case SCREEN -> "opens " + bound.screen();
				case PROFILE -> "switches to profile " + bound.profile();
			});
		}
		return uses.isEmpty() ? null : String.join(", ", uses);
	}

	private static boolean isInteger(String text) {
		return text.matches("\\d{1,6}");
	}

	private static List<String> keySuggestions() {
		List<String> keys = new ArrayList<>();
		keys.add("none");
		for (char letter = 'a'; letter <= 'z'; letter++) {
			keys.add(String.valueOf(letter));
		}
		for (int digit = 0; digit <= 9; digit++) {
			keys.add(String.valueOf(digit));
		}
		for (int f = 1; f <= 12; f++) {
			keys.add("f" + f);
		}
		keys.addAll(List.of("grave_accent", "left_alt", "right_alt", "left_control", "right_control", "right_shift", "tab",
				"caps_lock", "insert", "delete", "home", "end", "page_up", "page_down", "up", "down", "left", "right",
				"mouse_middle", "mouse_4", "mouse_5"));
		return List.copyOf(keys);
	}
}
