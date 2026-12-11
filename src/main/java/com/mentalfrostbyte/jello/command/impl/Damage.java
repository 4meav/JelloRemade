package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

/** {@code .damage <hearts>}: self fall damage from a burst of small up/down position packets, as upstream. */
public class Damage extends Command {
	public Damage() {
		super("damage", "Damages you", "dmg");
		this.registerSubCommands("hearts");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0) {
			throw new CommandException();
		}
		if (args.length > 1) {
			throw new CommandException("Too many arguments");
		}
		if (args[0].getCommandType() != CommandType.NUMBER) {
			throw new CommandException("Invalid heart damage amount \"" + args[0].getArguments() + "\"");
		}

		double x = mc.player.getX();
		double y = mc.player.getY();
		double z = mc.player.getZ();
		for (int i = 0; i < 80.0 + 40.0 * (args[0].getDouble() - 0.5); i++) {
			send(x, y + 0.06, z);
			send(x, y, z);
		}
		send(x, y, z);
		send(x, y + 0.02, z);
		executor.send("Sent damage packets");
	}

	private static void send(double x, double y, double z) {
		mc.player.connection.send(new ServerboundMovePlayerPacket.Pos(x, y, z, false, mc.player.horizontalCollision));
	}
}
