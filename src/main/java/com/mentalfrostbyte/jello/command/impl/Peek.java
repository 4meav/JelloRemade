package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.preview.PeekScreen;
import net.minecraft.world.item.ItemStack;

/**
 * {@code .peek}: previews a container item's contents without placing it, in the preview lane's {@link PeekScreen}.
 * It takes the item from the main hand, else the off hand, else the item frame under the crosshair
 * ({@link PeekScreen#target()}). Upstream read only the main hand's {@code BlockEntityTag} NBT; 26.3 contents are the
 * {@code CONTAINER} component.
 */
public class Peek extends Command {
	public Peek() {
		super("peek", () -> JelloText.t("command.peek.desc", "Preview a shulker content without opening it"), "shulker");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 0) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		ItemStack item = PeekScreen.target();
		if (item.isEmpty()) {
			throw new CommandException(JelloText.t("command.peek.hold", "You must hold the shulker you want to peek into first"));
		}
		peekContainerItem(item);
		executor.send(JelloText.t("command.peek.now", "Now peeking shulker"));
	}

	/** Opens the preview on the next tick, so closing the chat screen does not close it. */
	public static void peekContainerItem(ItemStack stack) {
		CommandManager.runRunnable(() -> PeekScreen.open(stack));
	}
}
