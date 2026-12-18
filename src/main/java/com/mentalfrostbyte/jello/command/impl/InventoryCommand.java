package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * {@code .inventory <player>}: a read-only {@link EquipmentScreen} with the armour and held items of a loaded player
 * (all the client knows about another player's inventory). New in the port (lane CMD).
 */
public class InventoryCommand extends SuggestingCommand {
	public InventoryCommand() {
		super("inventory", () -> JelloText.t("command.inventory.desc", "Show the armour and held items of a nearby player"), "inv", "invsee");
		this.registerSubCommands("player");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 1) {
			throw new CommandException(args.length == 0
					? JelloText.t("command.inventory.missingName", "Missing player name")
					: JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		if (mc.level == null || mc.player == null) {
			throw new CommandException(JelloText.t("command.notInWorld", "You are not in a world"));
		}
		String name = args[0].getArguments();
		Player target = findLoadedPlayer(name);
		if (target == null) {
			throw new CommandException(JelloText.t("command.inventory.notLoaded", "Player {0} is not loaded (they must be within render distance)", name));
		}
		// Next tick, so the closing chat screen does not close it.
		CommandManager.runRunnable(() -> mc.gui.setScreen(new EquipmentScreen(target)));
		executor.send(JelloText.t("command.inventory.showing", "Showing the equipment of {0}", target.getGameProfile().name()));
	}

	@Override
	protected List<String> suggestions(List<String> previous) {
		return previous.isEmpty() ? loadedPlayerNames() : List.of();
	}
}
