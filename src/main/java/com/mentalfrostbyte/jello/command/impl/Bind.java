package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.KeyboardHolder;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.module.Module;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * {@code .bind} opens the keybind manager; {@code .bind <module>} shows the module's key; {@code .bind <module>
 * <key|none>} sets or clears it. Keys are typed as upstream: the key name with {@code _} for dots ({@code r},
 * {@code right_shift}, {@code f5}); keypad keys also match without the {@code keypad} part ({@code add}).
 */
public class Bind extends Command {
	private static final String KEYBOARD = "key.keyboard.";

	public Bind() {
		super("bind", () -> JelloText.t("command.bind.desc", "Bind a module to a key"));
		this.registerSubCommands("module", "key/none");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0) {
			CommandManager.runRunnable(() -> mc.gui.setScreen(new KeyboardHolder(Component.literal(JelloText.t("command.bind.manager", "Keybind Manager")))));
			return;
		}
		if (args.length > 2) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}

		Module module = findModule(args[0].getArguments());
		if (module == null) {
			throw new CommandException(JelloText.t("command.moduleNotFound", "Module {0} not found", args[0].getArguments()));
		}
		KeyManager keys = Client.getInstance().moduleManager.getKeyManager();

		if (args.length == 1) {
			String key = keys.getKeybindFor(module);
			executor.send(key == null
					? JelloText.t("command.bind.notBound", "{0} is not bound", module.getFormattedName())
					: JelloText.t("command.bind.boundTo", "{0} is bound to: {1}", module.getFormattedName(), displayName(key)));
			return;
		}

		String typed = args[1].getArguments().toLowerCase(Locale.ROOT);
		if (typed.equals("none")) {
			keys.unbind(module);
			executor.send(JelloText.t("command.bind.reset", "Keybind was reset for module {0}", module.getFormattedName()));
			return;
		}
		String keyName = keyName(typed);
		if (keyName == null) {
			throw new CommandException(JelloText.t("command.bind.keyNotFound", "Key {0} not found", args[1].getArguments()));
		}
		keys.bindModule(keyName, module);
		executor.send(JelloText.t("command.bind.keySet", "Key {0} was set for module {1}", args[1].getArguments(), module.getFormattedName()));
	}

	/** {@code right_shift} → {@code key.keyboard.right.shift} (or the keypad key), or null if there is no such key. */
	static String keyName(String typed) {
		String dotted = typed.replace('_', '.');
		for (String candidate : new String[]{KEYBOARD + dotted, KEYBOARD + "keypad." + dotted}) {
			if (KeyManager.toGlfwKey(candidate) != -1) {
				return candidate;
			}
		}
		return null;
	}

	/** {@code key.keyboard.right.shift} → {@code right_shift}; {@code key.mouse.middle} → {@code mouse_middle}. */
	static String displayName(String keyName) {
		String name = keyName.startsWith(KEYBOARD) ? keyName.substring(KEYBOARD.length()) : keyName.replaceFirst("^key\\.", "");
		return name.replace('.', '_');
	}
}
