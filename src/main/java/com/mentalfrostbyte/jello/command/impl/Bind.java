package com.mentalfrostbyte.jello.command.impl;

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
		super("bind", "Bind a module to a key");
		this.registerSubCommands("module", "key/none");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0) {
			CommandManager.runRunnable(() -> mc.gui.setScreen(new KeyboardHolder(Component.literal("Keybind Manager"))));
			return;
		}
		if (args.length > 2) {
			throw new CommandException("Too many arguments");
		}

		Module module = findModule(args[0].getArguments());
		if (module == null) {
			throw new CommandException("Module " + args[0].getArguments() + " not found");
		}
		KeyManager keys = Client.getInstance().moduleManager.getKeyManager();

		if (args.length == 1) {
			String key = keys.getKeybindFor(module);
			executor.send(key == null
					? module.getFormattedName() + " is not bound"
					: module.getFormattedName() + " is bound to: " + displayName(key));
			return;
		}

		String typed = args[1].getArguments().toLowerCase(Locale.ROOT);
		if (typed.equals("none")) {
			keys.unbind(module);
			executor.send("Keybind was reset for module " + module.getFormattedName());
			return;
		}
		String keyName = keyName(typed);
		if (keyName == null) {
			throw new CommandException("Key " + args[1].getArguments() + " not found");
		}
		keys.bindModule(keyName, module);
		executor.send("Key " + args[1].getArguments() + " was set for module " + module.getFormattedName());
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
