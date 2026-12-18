package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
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
		super("macro", () -> JelloText.t("command.macro.desc", "Run lists of chat lines and commands from a key"), "macros");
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
						executor.send(JelloText.t("command.macro.usageLine", "Usage : .macro line <name> <text...>"));
						executor.send(JelloText.t("command.macro.lineHelp", "A line is chat, a .command, a /command or \"wait <ms>\""));
						return;
					}
					MacroStep step = manager.addLine(name, text);
					Macro macro = manager.find(name);
					executor.send(JelloText.t("command.macro.lineAdded", "Added line {0} to {1}: §f{2}", macro.steps().size(), macro.name(), step.text()));
				}
				case "delline" -> {
					if (args.length != 3 || !isInteger(args[2].getArguments())) {
						executor.send(JelloText.t("command.macro.usageDelline", "Usage : .macro delline <name> <line number>"));
						return;
					}
					MacroStep removed = manager.removeLine(name, Integer.parseInt(args[2].getArguments()));
					executor.send(JelloText.t("command.macro.lineRemoved", "Removed line {0} of {1}: §f{2}", args[2].getArguments(), manager.find(name).name(), removed.text()));
				}
				case "remove", "delete" -> {
					if (args.length != 2) {
						executor.send(JelloText.t("command.macro.usageRemove", "Usage : .macro remove <name>"));
					} else if (manager.remove(name)) {
						executor.send(JelloText.t("command.macro.removed", "Removed macro {0}", name));
					} else {
						executor.send(JelloText.t("command.macro.noneNamed", "No macro named \"{0}\"", name));
					}
				}
				case "list" -> this.list(manager, name, executor);
				case "run" -> {
					if (args.length != 2) {
						executor.send(JelloText.t("command.macro.usageRun", "Usage : .macro run <name>"));
					} else if (manager.run(name)) {
						executor.send(JelloText.t("command.macro.running", "Running macro {0}", manager.find(name).name()));
					} else {
						executor.send(JelloText.t("command.macro.alreadyRunning", "{0} is already running (.macro stop {0})", manager.find(name).name()));
					}
				}
				case "stop" -> {
					int stopped = manager.stop(name);
					executor.send(stopped == 0
							? (name == null ? JelloText.t("command.macro.noneRunning", "No macro is running") : JelloText.t("command.macro.notRunning", "{0} is not running", name))
							: stopped == 1 ? JelloText.t("command.macro.stopped.one", "Stopped 1 macro")
							: JelloText.t("command.macro.stopped.many", "Stopped {0} macros", stopped));
				}
				default -> throw new CommandException(JelloText.t("command.macro.unknownOption", "Unknown option \"{0}\"", args[0].getArguments()));
			}
		} catch (IllegalArgumentException exception) {
			throw new CommandException(exception.getMessage());
		}
	}

	private void add(MacroManager manager, ChatCommandArguments[] args, ChatCommandExecutor executor) {
		if (args.length != 3) {
			executor.send(JelloText.t("command.macro.usageAdd", "Usage : .macro add <name> <key|none>"));
			return;
		}
		String name = args[1].getArguments();
		String typedKey = args[2].getArguments().toLowerCase(Locale.ROOT);
		String key = typedKey.equals("none") ? null : macroKey(typedKey);
		if (key == null && !typedKey.equals("none")) {
			executor.send(JelloText.t("command.macro.keyNotFound", "Key \"{0}\" not found (examples: g, f6, right_shift, mouse_middle, none)", args[2].getArguments()));
			return;
		}
		boolean created = manager.put(name, key);
		Macro macro = manager.find(name);
		String bound = key == null ? JelloText.t("command.macro.noKey", "no key") : Bind.displayName(key);
		executor.send(created
				? JelloText.t("command.macro.created", "Created macro {0} to {1}", macro.name(), bound)
				: JelloText.t("command.macro.rebound", "Rebound macro {0} to {1}", macro.name(), bound));
		if (created) {
			executor.send(JelloText.t("command.macro.addLines", "Add lines with .macro line {0} <text...>", macro.name()));
		}
		String others = otherBinds(key);
		if (others != null) {
			executor.send(JelloText.t("command.macro.note", "Note: {0} also {1}", bound, others));
		}
	}

	private void list(MacroManager manager, @Nullable String name, ChatCommandExecutor executor) {
		List<Macro> shown;
		if (name != null) {
			Macro macro = manager.find(name);
			if (macro == null) {
				executor.send(JelloText.t("command.macro.noneNamed", "No macro named \"{0}\"", name));
				return;
			}
			shown = List.of(macro);
		} else {
			shown = manager.macros();
		}
		if (shown.isEmpty()) {
			executor.send(JelloText.t("command.macro.none", "You have no macros. Create one with .macro add <name> <key>"));
			return;
		}
		if (name == null) {
			executor.send(JelloText.t("command.macro.listTitle", "Macros : ({0})", shown.size()));
		}
		for (Macro macro : shown) {
			String keyText = macro.key() == null ? JelloText.t("command.macro.noKey", "no key") : Bind.displayName(macro.key());
			String lines = macro.steps().size() == 1
					? JelloText.t("command.macro.lines.one", "1 line")
					: JelloText.t("command.macro.lines.many", "{0} lines", macro.steps().size());
			executor.send("§f" + macro.name() + "§7 [" + keyText + "] " + lines
					+ (manager.isRunning(macro.name()) ? " " + JelloText.t("command.macro.runningTag", "§a(running)") : ""));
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
				case MODULE -> JelloText.t("command.macro.also.toggles", "toggles {0}", bound.module().getName());
				case SCREEN -> JelloText.t("command.macro.also.opens", "opens {0}", bound.screen());
				case PROFILE -> JelloText.t("command.macro.also.profile", "switches to profile {0}", bound.profile());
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
