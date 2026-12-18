package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;
import net.minecraft.world.entity.Entity;

/**
 * {@code .entitydesync dismount|remount}: dismounts on the client only (the server still has you riding), then
 * remounts the same entity. Upstream also set the entity's {@code addedToChunk} flag so 1.16 kept ticking it; 26.3
 * keeps a dismounted vehicle in the level, so that step is gone.
 */
public class EntityDesync extends Command {
	private Entity entityToRide;

	public EntityDesync() {
		super("entitydesync", () -> JelloText.t("command.entitydesync.desc", "Forces a client side entity dismount"), "vanish", "riderdesync");
		this.registerSubCommands("remount/dismount");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0 || args[0].getCommandType() != CommandType.TEXT) {
			throw new CommandException();
		}
		if (args.length > 1) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}

		String action = args[0].getArguments();
		if (action.startsWith("d")) {
			Entity vehicle = mc.player.getVehicle();
			if (vehicle == null) {
				throw new CommandException(JelloText.t("command.entitydesync.notRiding", "You must be riding an entity to use this command"));
			}
			this.entityToRide = vehicle;
			mc.player.stopRiding();
			executor.send(JelloText.t("command.entitydesync.dismounted", "Dismounted entity {0}", vehicle.getType().getDescription().getString()));
		} else if (action.startsWith("m") || action.startsWith("r")) {
			if (this.entityToRide == null) {
				throw new CommandException(JelloText.t("command.entitydesync.noRemount", "No entity to remount"));
			}
			if (this.entityToRide.isRemoved()) {
				this.entityToRide = null;
				throw new CommandException(JelloText.t("command.entitydesync.gone", "The entity is gone"));
			}
			mc.player.startRiding(this.entityToRide, true, false);
			executor.send(JelloText.t("command.entitydesync.remounted", "Remounted entity {0}", this.entityToRide.getType().getDescription().getString()));
			this.entityToRide = null;
		} else {
			throw new CommandException();
		}
	}
}
