package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.util.client.render.theme.WaypointColors;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.core.BlockPos;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * {@code .waypoint add <name> [x y z] | remove <name> | list | goto <name>} on the current server's or world's
 * waypoints (C6). New in the port (research 07 §D, {@code .wp}). Names may contain spaces and match ignoring case;
 * new waypoints get the Maps panel's default look (gray pin).
 */
public class Waypoints extends Command {
	public Waypoints() {
		super("waypoint", () -> JelloText.t("command.waypoint.desc", "Manage waypoints"), "wp", "waypoints");
		this.registerSubCommands("add/remove/list/goto", "name", "x y z");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0) {
			throw new CommandException();
		}
		WaypointStore store = WaypointStore.current();
		ChatCommandArguments[] rest = Arrays.copyOfRange(args, 1, args.length);

		switch (args[0].getArguments().toLowerCase(Locale.ROOT)) {
			case "list" -> {
				List<Waypoint> all = store.all();
				if (all.isEmpty()) {
					executor.send(JelloText.t("command.waypoint.none", "No waypoints in {0}", store.contextName()));
					return;
				}
				executor.send(JelloText.t("command.waypoint.listTitle", "Waypoints : ({0})", all.size()));
				for (Waypoint waypoint : all) {
					BlockPos pos = waypoint.pos();
					executor.send(waypoint.name() + "§8 " + pos.getX() + " " + (waypoint.yKnown() ? pos.getY() : "~") + " " + pos.getZ()
							+ " (" + waypoint.dim().identifier().getPath() + ")");
				}
			}
			case "add" -> {
				if (rest.length == 0) {
					throw new CommandException(JelloText.t("command.waypoint.usageAdd", "Usage : .waypoint add <name> [x y z]"));
				}
				BlockPos pos = mc.player.blockPosition();
				int nameEnd = rest.length;
				if (rest.length >= 4 && isNumber(rest[nameEnd - 3]) && isNumber(rest[nameEnd - 2]) && isNumber(rest[nameEnd - 1])) {
					pos = new BlockPos(rest[nameEnd - 3].getInt(), rest[nameEnd - 2].getInt(), rest[nameEnd - 1].getInt());
					nameEnd -= 3;
				}
				String name = join(rest, nameEnd);
				store.add(Waypoint.create(name, pos, mc.level.dimension(), WaypointColors.GRAY.color, WaypointIcons.PIN, Waypoint.Type.MANUAL));
				executor.send(JelloText.t("command.waypoint.added", "Added waypoint \"{0}\" at {1} {2} {3}", name, pos.getX(), pos.getY(), pos.getZ()));
			}
			case "remove", "delete", "del" -> {
				String name = join(rest, rest.length);
				List<Waypoint> matches = find(store, name);
				matches.forEach(waypoint -> store.remove(waypoint.id()));
				executor.send(matches.size() == 1
						? JelloText.t("command.waypoint.removed.one", "Removed 1 waypoint named \"{0}\"", name)
						: JelloText.t("command.waypoint.removed.many", "Removed {0} waypoints named \"{1}\"", matches.size(), name));
			}
			case "goto" -> {
				String name = join(rest, rest.length);
				List<Waypoint> matches = find(store, name);
				GotoHandle handle = PathingService.get().goTo(matches.getFirst(), GotoOptions.defaults(name));
				executor.send(handle.accepted()
						? JelloText.t("command.waypoint.going", "Going to \"{0}\"", name)
						: JelloText.t("command.waypoint.cannotGo", "Cannot go there: {0}", handle.failureReason()));
			}
			default -> throw new CommandException();
		}
	}

	private static boolean isNumber(ChatCommandArguments argument) {
		return argument.getCommandType() == CommandType.NUMBER;
	}

	private static String join(ChatCommandArguments[] args, int end) throws CommandException {
		String name = Arrays.stream(args, 0, end).map(ChatCommandArguments::getArguments).collect(Collectors.joining(" "));
		if (name.isBlank()) {
			throw new CommandException(JelloText.t("command.waypoint.missingName", "Missing waypoint name"));
		}
		return name;
	}

	/** The waypoints named {@code name} ignoring case; never empty. */
	private static List<Waypoint> find(WaypointStore store, String name) throws CommandException {
		List<Waypoint> matches = store.all().stream().filter(waypoint -> waypoint.name().equalsIgnoreCase(name)).toList();
		if (matches.isEmpty()) {
			throw new CommandException(JelloText.t("command.waypoint.noneNamed", "No waypoint named \"{0}\"", name));
		}
		return matches;
	}
}
