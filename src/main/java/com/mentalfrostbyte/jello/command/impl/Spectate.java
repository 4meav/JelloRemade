package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;
import java.util.UUID;

/**
 * {@code .spectate <player>}: the camera follows another loaded player, client-side only ({@code
 * Minecraft.setCameraEntity}, as vanilla's spectator mode does locally). Your own player stays where it is and, since
 * it is no longer the camera, takes no movement input and sends no movement packets; this command sends nothing.
 * Esc, {@code .spectate} again, or the target leaving view stops it. New in the port (lane CMD).
 */
public class Spectate extends SuggestingCommand {
	private static final int GLFW_KEY_ESCAPE = 256;

	private static @Nullable UUID targetId;
	private static @Nullable String targetName;
	private static boolean tickHooked;

	public Spectate() {
		super("spectate", () -> JelloText.t("command.spectate.desc", "Watch another player through their eyes (client-side)"), "spec");
		this.registerSubCommands("player");
		EventBus.register(this);
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length > 1) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		if (args.length == 0) {
			if (!isSpectating()) {
				throw new CommandException(JelloText.t("command.spectate.nobody", "Not spectating anyone"));
			}
			executor.send(JelloText.t("command.spectate.stopped", "Stopped spectating {0}", targetName));
			stop();
			return;
		}
		if (mc.player == null || mc.level == null) {
			throw new CommandException(JelloText.t("command.notInWorld", "You are not in a world"));
		}
		String name = args[0].getArguments();
		if (name.equalsIgnoreCase(mc.player.getGameProfile().name())) {
			if (isSpectating()) {
				executor.send(JelloText.t("command.spectate.stopped", "Stopped spectating {0}", targetName));
				stop();
				return;
			}
			throw new CommandException(JelloText.t("command.spectate.self", "You are already watching yourself"));
		}
		Player target = findLoadedPlayer(name);
		if (target == null) {
			throw new CommandException(JelloText.t("command.inventory.notLoaded", "Player {0} is not loaded (they must be within render distance)", name));
		}
		start(target);
		executor.send(JelloText.t("command.spectate.now", "Spectating {0}. Press Esc or type .spectate to stop", target.getGameProfile().name()));
	}

	public static boolean isSpectating() {
		return targetId != null;
	}

	static void start(Player target) {
		targetId = target.getUUID();
		targetName = target.getGameProfile().name();
		mc.setCameraEntity(target);
		if (!tickHooked) {
			tickHooked = true;
			ClientTickEvents.END_CLIENT_TICK.register(Spectate::tick);
		}
	}

	/** Gives the camera back to your player (unless something else took it meanwhile). */
	public static void stop() {
		targetId = null;
		targetName = null;
		if (mc.player != null && mc.getCameraEntity() != mc.player) {
			mc.setCameraEntity(mc.player);
		}
	}

	/** Esc with no screen open stops spectating instead of opening the pause menu. */
	@EventTarget
	public void onKeyPress(EventKeyPress event) {
		if (isSpectating() && event.getKey() == GLFW_KEY_ESCAPE && !event.isPressed()) {
			event.cancelled = true;
			String name = targetName;
			stop();
			MinecraftUtil.addChatMessage(CommandManager.CHAT_PREFIX + " " + JelloText.t("command.spectate.stopped", "Stopped spectating {0}", name));
		}
	}

	private static void tick(Minecraft client) {
		if (targetId == null) {
			return;
		}
		if (client.player == null || client.level == null) {
			targetId = null;
			targetName = null;
			return;
		}
		Entity camera = client.getCameraEntity();
		if (camera != null && camera.getUUID().equals(targetId) && camera.isAlive() && !camera.isRemoved()) {
			return;
		}
		// The target respawned or was re-sent (new entity, same UUID): follow the new one.
		Entity again = client.level.getEntity(targetId) instanceof Player player && player.isAlive() ? player : null;
		if (again != null && camera != client.player) {
			client.setCameraEntity(again);
			return;
		}
		String name = targetName;
		boolean ours = camera == null || camera.getUUID().equals(targetId);
		targetId = null;
		targetName = null;
		if (ours) {
			client.setCameraEntity(client.player);
			MinecraftUtil.addChatMessage(CommandManager.CHAT_PREFIX + " " + JelloText.t("command.spectate.unloaded", "Stopped spectating {0} (no longer loaded)", name));
		}
	}

	@Override
	protected List<String> suggestions(List<String> previous) {
		return previous.isEmpty() ? loadedPlayerNames() : List.of();
	}
}
