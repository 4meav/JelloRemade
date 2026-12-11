package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * {@code .peek}: opens a client-side shulker screen with the held container item's contents (its {@code CONTAINER}
 * component). Upstream read the {@code BlockEntityTag} NBT and rewrote 1.8 {@code ench} tags; 26.3 item contents
 * are typed components, so neither is needed.
 */
public class Peek extends Command {
	private static final int SHULKER_SIZE = 27;

	public Peek() {
		super("peek", "Preview a shulker content without opening it", "shulker");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 0) {
			throw new CommandException("Too many arguments");
		}
		ItemStack item = mc.player.getMainHandItem();
		if (!item.has(DataComponents.CONTAINER)) {
			throw new CommandException("You must hold the shulker you want to peek into first");
		}
		peekContainerItem(item);
		executor.send("Now peeking shulker");
	}

	/** Opens the preview on the next tick, so closing the chat screen does not close it. */
	public static void peekContainerItem(ItemStack stack) {
		NonNullList<ItemStack> items = NonNullList.withSize(SHULKER_SIZE, ItemStack.EMPTY);
		stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(items);
		SimpleContainer container = new SimpleContainer(items.toArray(new ItemStack[0]));
		CommandManager.runRunnable(() -> mc.gui.setScreen(new ShulkerBoxScreen(
				new ShulkerBoxMenu(-1, mc.player.getInventory(), container), mc.player.getInventory(), stack.getHoverName())));
	}
}
