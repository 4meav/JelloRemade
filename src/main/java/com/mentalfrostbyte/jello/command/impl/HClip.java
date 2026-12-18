package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;
import net.minecraft.util.Mth;

/** {@code .hclip <offset>}: moves the player along its look direction, as {@link VClip} does vertically. */
public class HClip extends Command {
	public HClip() {
		super("hclip", () -> JelloText.t("command.hclip.desc", "Horizontal clip"), "hc");
		this.registerSubCommands("offset");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0) {
			throw new CommandException();
		}
		if (args.length > 1) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		if (args[0].getCommandType() != CommandType.NUMBER) {
			throw new CommandException(JelloText.t("command.clip.invalidDistance", "Invalid distance \"{0}\"", args[0].getArguments()));
		}
		float yaw = (float) Math.toRadians(mc.player.getYRot() + 90.0F);
		double distance = args[0].getDouble();
		mc.player.setPos(mc.player.getX() + Mth.cos(yaw) * distance, mc.player.getY(), mc.player.getZ() + Mth.sin(yaw) * distance);
		executor.send(JelloText.t("command.hclip.done", "Successfully HClip'd"));
	}
}
