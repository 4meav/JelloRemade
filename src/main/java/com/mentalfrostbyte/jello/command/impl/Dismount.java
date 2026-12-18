package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;

/**
 * {@code .dismount}: leaves the vehicle the way the sneak key does in 26.3. The server dismounts a rider whose last
 * {@link ServerboundPlayerInputPacket} has {@code shift} set (checked in {@code Player.rideTick}), so this sends the
 * current input with shift held, then, once the server has let go (or after a second), the real input again so the
 * server does not keep you sneaking. New in the port (lane CMD).
 */
public class Dismount extends Command {
	/** Ticks to hold the sneak input when the server does not answer (lag, or a plugin that cancels dismounting). */
	private static final int HOLD_TICKS = 20;

	private static boolean tickHooked;
	private static int holdTicks;

	public Dismount() {
		super("dismount", () -> JelloText.t("command.dismount.desc", "Leave the vehicle you are riding"), "unmount");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 0) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		LocalPlayer player = mc.player;
		if (player == null || mc.getConnection() == null) {
			throw new CommandException(JelloText.t("command.notInWorld", "You are not in a world"));
		}
		Entity vehicle = player.getVehicle();
		if (vehicle == null) {
			throw new CommandException(JelloText.t("command.dismount.notRiding", "You are not riding anything"));
		}
		Input input = player.input.keyPresses;
		mc.getConnection().send(new ServerboundPlayerInputPacket(new Input(input.forward(), input.backward(), input.left(),
				input.right(), input.jump(), true, input.sprint())));
		holdTicks = HOLD_TICKS;
		if (!tickHooked) {
			tickHooked = true;
			ClientTickEvents.END_CLIENT_TICK.register(Dismount::tick);
		}
		executor.send(JelloText.t("command.dismount.from", "Dismounting from {0}", vehicle.getName().getString()));
	}

	/** Once the server has dismounted us (or the hold ran out), re-sends the real input so the sneak is released. */
	private static void tick(Minecraft client) {
		if (holdTicks <= 0) {
			return;
		}
		LocalPlayer player = client.player;
		if (player == null || client.getConnection() == null) {
			holdTicks = 0;
			return;
		}
		// Two ticks at least, so the shift input is not undone within the server tick that reads it.
		if (--holdTicks <= HOLD_TICKS - 2 && (!player.isPassenger() || holdTicks <= 0)) {
			holdTicks = 0;
			client.getConnection().send(new ServerboundPlayerInputPacket(player.input.keyPresses));
		}
	}
}
