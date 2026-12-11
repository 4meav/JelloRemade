package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedStore;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedWorld;

import java.util.Arrays;
import java.util.OptionalLong;
import java.util.stream.Collectors;

/**
 * {@code .seed [<seed> | clear]}: the world seed the seed tools (OreSim, SlimeChunks, {@code .locate}) use on the
 * current server, saved per server address. Singleplayer always uses the world's own seed. A seed that is not a number
 * is hashed as on the create-world screen. New in the port.
 */
public class Seed extends Command {
	public Seed() {
		super("seed", "Sets the world seed for OreSim, SlimeChunks and .locate");
		this.registerSubCommands("seed/clear");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		String server = SeedStore.serverKey();
		if (args.length == 0) {
			OptionalLong seed = SeedStore.current();
			if (SeedStore.isSingleplayer()) {
				executor.send("Singleplayer seed: " + seed.orElse(0L));
			} else if (server == null) {
				throw new CommandException("Not in a world");
			} else if (seed.isPresent()) {
				executor.send("Seed for " + server + ": " + seed.getAsLong());
			} else {
				executor.send("No seed set for " + server + ". Use .seed <seed>");
			}
			return;
		}

		if (SeedStore.isSingleplayer()) {
			throw new CommandException("Singleplayer uses the world's own seed (" + SeedStore.current().orElse(0L) + ")");
		}
		if (server == null) {
			throw new CommandException("Join a server first");
		}

		String text = Arrays.stream(args).map(ChatCommandArguments::getArguments).collect(Collectors.joining(" "));
		if (text.equalsIgnoreCase("clear")) {
			executor.send(SeedStore.clear() ? "Cleared the seed for " + server : "No seed was set for " + server);
			return;
		}
		OptionalLong seed = SeedStore.parse(text);
		if (seed.isEmpty()) {
			throw new CommandException("Usage : .seed <seed>");
		}
		SeedStore.set(seed.getAsLong());
		SeedWorld.preload();
		executor.send("Seed for " + server + " set to " + seed.getAsLong());
	}
}
