package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.GameType;

import java.util.Optional;

/**
 * {@code .enchant <id> <level>}, creative mode only: enchants a copy of the held item and asks the server to put it in
 * the selected hotbar slot, the way the creative inventory does. Enchantments are found in the level's registry by
 * path ({@code sharpness}, {@code efficiency}, ...).
 */
public class Enchant extends Command {
	public Enchant() {
		super("enchant", () -> JelloText.t("command.enchant.desc", "Enchants items in creative mode"));
		this.registerSubCommands("enchant", "level");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length < 2) {
			throw new CommandException();
		}
		if (args.length > 2) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		if (args[1].getCommandType() != CommandType.NUMBER) {
			throw new CommandException(JelloText.t("command.enchant.invalid", "Enter a valid enchant value"));
		}
		if (mc.gameMode == null || mc.gameMode.getPlayerMode() != GameType.CREATIVE) {
			throw new CommandException(JelloText.t("command.enchant.creativeOnly", "Creative mode only!"));
		}

		String id = args[0].getArguments();
		Optional<Holder.Reference<Enchantment>> enchantment = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
				.listElements()
				.filter(holder -> holder.key().identifier().getPath().equals(id))
				.findFirst();
		if (enchantment.isEmpty()) {
			throw new CommandException(JelloText.t("command.enchant.unknown", "Unknown enchant '{0}'", id));
		}

		ItemStack item = mc.player.getMainHandItem().copy();
		item.enchant(enchantment.get(), args[1].getInt());
		mc.gameMode.handleCreativeModeItemAdd(item, 36 + mc.player.getInventory().getSelectedSlot());
		executor.send(JelloText.t("command.enchant.requested", "Requested server to apply {0} {1}", id, args[1].getInt()));
	}
}
